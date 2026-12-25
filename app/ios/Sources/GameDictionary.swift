import Foundation

/// Game-aware localization database and exact/fuzzy matcher (pure Foundation so CLI checks can run it).
/// Resolves user-imported packs, bundled game_datasets, auto-learned AI cache, and common gaming terms
/// before calling AI so tokens are saved.
final class GameDictionary {
    static let shared = GameDictionary()

    static let prefEnabled = "hgh.gameDbEnabled"
    static let prefAutoLearn = "hgh.gameDbAutoLearn"
    private static let maxLearnedPerGame = 4000
    private static let maxImportBytes = 16 * 1024 * 1024

    struct LookupResult {
        let fullHit: Bool
        let partialHit: Bool
        let text: String
        let sourceLayer: String
        let originalLines: [String]
        let resolvedLines: [String]
        let missingIndices: [Int]

        static let miss = LookupResult(fullHit: false, partialHit: false, text: "", sourceLayer: "",
                                       originalLines: [], resolvedLines: [], missingIndices: [])

        static func full(_ text: String, layer: String) -> LookupResult {
            LookupResult(fullHit: true, partialHit: false, text: text, sourceLayer: layer,
                         originalLines: [], resolvedLines: [], missingIndices: [])
        }

        static func partial(originals: [String], resolved: [String], missing: [Int]) -> LookupResult {
            LookupResult(fullHit: false, partialHit: true, text: "", sourceLayer: "partial",
                         originalLines: originals, resolvedLines: resolved, missingIndices: missing)
        }

        var missingTextForAI: String {
            guard partialHit else { return "" }
            return missingIndices.map { originalLines[$0] }.joined(separator: "\n")
        }

        func mergeAILines(_ aiTranslated: String) -> String? {
            guard partialHit else { return aiTranslated }
            let parts = aiTranslated.components(separatedBy: .newlines)
            guard parts.count == missingIndices.count else { return nil }
            var merged = resolvedLines
            for (i, idx) in missingIndices.enumerated() {
                let t = parts[i].trimmingCharacters(in: .whitespacesAndNewlines)
                merged[idx] = t.isEmpty ? originalLines[idx] : t
            }
            return merged.joined(separator: "\n")
        }
    }

    struct ParseResult {
        let entries: [String: String]
        let skippedNoSource: Int
        let format: String
    }

    struct Stats {
        let gameId: String
        let gameTitle: String
        let datasetTitle: String
        let bundledCount: Int
        let commonCount: Int
        let importedCount: Int
        let learnedCount: Int
        let sessionDbHits: Int
        let sessionPartialHits: Int
        let sessionAiCalls: Int

        var savedPercent: Int {
            let total = sessionDbHits + sessionAiCalls
            return total > 0 ? Int((Double(sessionDbHits) * 100.0 / Double(total)).rounded()) : 0
        }
    }

    final class Matcher {
        final class Entry {
            let normWords: String
            let compact: String
            let digits: String
            let translation: String
            let layer: Int // 0=imported, 1=bundled, 2=learned, 3=common

            init(normWords: String, compact: String, digits: String, translation: String, layer: Int) {
                self.normWords = normWords
                self.compact = compact
                self.digits = digits
                self.translation = translation
                self.layer = layer
            }
        }

        private var exactWords = [String: Entry]()
        private var exactCompact = [String: Entry]()
        private var tokenIndex = [String: [Entry]]()
        private var singleWordByLen = [Int: [Entry]]()

        func addAll(_ map: [String: String], layer: Int) {
            for (k, v) in map {
                add(source: k, translation: v, layer: layer)
            }
        }

        func add(source: String, translation: String, layer: Int) {
            let vi = translation.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !vi.isEmpty else { return }
            let norm = GameDictionary.normalizeWords(source)
            let comp = GameDictionary.compactKey(source)
            guard !norm.isEmpty, !comp.isEmpty else { return }
            if let existing = exactWords[norm], existing.layer < layer { return }
            let entry = Entry(normWords: norm, compact: comp, digits: GameDictionary.digitsOnly(comp),
                              translation: vi, layer: layer)
            exactWords[norm] = entry
            if let exComp = exactCompact[comp] {
                if layer <= exComp.layer { exactCompact[comp] = entry }
            } else {
                exactCompact[comp] = entry
            }
            if comp.count >= 5 {
                let tokens = norm.split(separator: " ").map(String.init)
                if tokens.count >= 2 {
                    var seen = Set<String>()
                    for tok in tokens where tok.count >= 2 && seen.insert(tok).inserted {
                        var list = tokenIndex[tok] ?? []
                        if list.count < 256 {
                            list.append(entry)
                            tokenIndex[tok] = list
                        }
                    }
                } else {
                    let len = comp.count
                    var bucket = singleWordByLen[len] ?? []
                    if bucket.count < 512 {
                        bucket.append(entry)
                        singleWordByLen[len] = bucket
                    }
                }
            }
        }

        private func findExactOrFuzzy(_ query: String) -> Entry? {
            let norm = GameDictionary.normalizeWords(query)
            let comp = GameDictionary.compactKey(query)
            guard !norm.isEmpty, !comp.isEmpty else { return nil }
            if let hit = exactWords[norm] { return hit }
            if let hit = exactCompact[comp] { return hit }

            let qLen = comp.count
            guard qLen >= 5 else { return nil }
            let qDigits = GameDictionary.digitsOnly(comp)
            let qTokens = norm.split(separator: " ").map(String.init)
            let qChars = Array(comp)

            var best: Entry?
            var bestScore = 0.0

            if qTokens.count >= 2 {
                var counts = [ObjectIdentifier: (Entry, Int)]()
                for tok in qTokens where tok.count >= 2 {
                    guard let list = tokenIndex[tok] else { continue }
                    for entry in list {
                        let oid = ObjectIdentifier(entry)
                        if let prev = counts[oid] {
                            counts[oid] = (prev.0, prev.1 + 1)
                        } else {
                            counts[oid] = (entry, 1)
                        }
                    }
                }
                guard !counts.isEmpty else { return nil }
                let ranked = counts.values.sorted { $0.1 > $1.1 }.prefix(48)
                for (cand, _) in ranked {
                    let score = Self.fuzzyScore(qChars: qChars, qDigits: qDigits, cand: cand)
                    if score > bestScore || (score == bestScore && score > 0 && best != nil && cand.layer < best!.layer) {
                        bestScore = score
                        best = cand
                    }
                }
            } else if let first = qChars.first, let last = qChars.last {
                let lo = max(5, qLen - 2)
                let hi = qLen + 2
                for len in lo...hi {
                    guard let bucket = singleWordByLen[len] else { continue }
                    for cand in bucket {
                        let cChars = Array(cand.compact)
                        if cChars.first != first && cChars.last != last { continue }
                        let score = Self.fuzzyScore(qChars: qChars, qDigits: qDigits, cand: cand)
                        if score > bestScore || (score == bestScore && score > 0 && best != nil && cand.layer < best!.layer) {
                            bestScore = score
                            best = cand
                        }
                    }
                }
            }
            return best
        }

        private static func fuzzyScore(qChars: [Character], qDigits: String, cand: Entry) -> Double {
            guard qDigits == cand.digits else { return 0.0 }
            let cChars = Array(cand.compact)
            let a = qChars.count
            let b = cChars.count
            let maxLen = max(a, b)
            if maxLen == 5 && (qChars.first != cChars.first || qChars.last != cChars.last) {
                return 0.0
            }
            var threshold = maxLen >= 18 ? 0.84 : (maxLen >= 9 ? 0.80 : 0.80)
            if cand.layer == 3 { threshold = max(threshold, 0.84) }
            let maxAllowed = max(1, Int(floor((1.0 - threshold) * Double(maxLen) + 1e-9)))
            if abs(a - b) > maxAllowed { return 0.0 }
            let dist = GameDictionary.editDistanceBounded(qChars, cChars, limit: maxAllowed)
            if dist > maxAllowed { return 0.0 }
            let sim = 1.0 - (Double(dist) / Double(maxLen))
            return sim >= threshold - 1e-9 ? sim : 0.0
        }

        private func matchSingleLine(_ rawLine: String) -> (String, String)? {
            let trimmed = rawLine.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else { return nil }

            if let direct = findExactOrFuzzy(trimmed) {
                return (direct.translation, Self.layerName(direct.layer))
            }

            if let numRange = trimmed.range(of: #"^\s*\d{1,2}[.)]\s+"#, options: .regularExpression) {
                let prefix = String(trimmed[numRange])
                let body = String(trimmed[numRange.upperBound...])
                if let inner = matchSingleLine(body) {
                    return (prefix + inner.0, inner.1)
                }
            }

            if let sep = trimmed.range(of: #"^[^:\n]{1,40}?(?:\s*[:：]\s*|\s+[-–—]\s+)"#, options: .regularExpression) {
                let head = String(trimmed[sep])
                let body = String(trimmed[sep.upperBound...]).trimmingCharacters(in: .whitespacesAndNewlines)
                let speaker = head.trimmingCharacters(in: CharacterSet(charactersIn: " :：-–—\t\n"))
                let isNumeric = speaker.allSatisfy { $0.isNumber }
                if !speaker.isEmpty, !body.isEmpty, !isNumeric,
                   speaker.lowercased() != "http", speaker.lowercased() != "https",
                   let bodyHit = findExactOrFuzzy(body) {
                    let cleanSep = (head.contains("-") || head.contains("–") || head.contains("—")) ? " — " : ": "
                    return (speaker + cleanSep + bodyHit.translation, Self.layerName(bodyHit.layer))
                }
            }
            return nil
        }

        func resolve(_ rawText: String) -> LookupResult {
            let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else { return .miss }

            if let whole = matchSingleLine(trimmed) {
                return .full(whole.0, layer: whole.1)
            }

            guard trimmed.contains("\n") else { return .miss }
            let nonEmpty = trimmed.components(separatedBy: .newlines)
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
            guard nonEmpty.count >= 2 else { return .miss }

            let joined = nonEmpty.joined(separator: " ")
            if let joinedHit = matchSingleLine(joined) {
                return .full(joinedHit.0, layer: joinedHit.1)
            }

            var resolved = Array(repeating: "", count: nonEmpty.count)
            var missing = [Int]()
            var matchedCount = 0
            for (idx, line) in nonEmpty.enumerated() {
                if let hit = matchSingleLine(line) {
                    resolved[idx] = hit.0
                    matchedCount += 1
                } else {
                    missing.append(idx)
                }
            }

            if missing.isEmpty {
                return .full(resolved.joined(separator: "\n"), layer: "multi")
            }

            if matchedCount > 0 && GameDictionary.isIndependentMenuBlock(nonEmpty) {
                return .partial(originals: nonEmpty, resolved: resolved, missing: missing)
            }
            return .miss
        }

        private static func layerName(_ layer: Int) -> String {
            switch layer {
            case 0: return "imported"
            case 1: return "bundled"
            case 2: return "learned"
            default: return "common"
            }
        }
    }

    private final class LoadedGame {
        let gameId: String
        let gameTitle: String
        let datasetTitle: String
        let bundledCount: Int
        let commonCount: Int
        var imported: [String: String]
        var learned: [String: String]
        let matcher: Matcher

        init(gameId: String, gameTitle: String, datasetTitle: String, bundledCount: Int, commonCount: Int,
             imported: [String: String], learned: [String: String], matcher: Matcher) {
            self.gameId = gameId
            self.gameTitle = gameTitle
            self.datasetTitle = datasetTitle
            self.bundledCount = bundledCount
            self.commonCount = commonCount
            self.imported = imported
            self.learned = learned
            self.matcher = matcher
        }
    }

    private let lock = NSLock()
    private let ioQueue = DispatchQueue(label: "vn.hgh.gamedict.io", qos: .utility)
    private var manifestCache: [String: Any]?
    private var commonCache: [String: String]?
    private var gameMenusCache: [String: [String: String]]?
    private var activeKey = ""
    private var activeGame: LoadedGame?
    private var sessionDbHits = 0
    private var sessionPartialHits = 0
    private var sessionAiCalls = 0

    static var isEnabled: Bool {
        UserDefaults.standard.object(forKey: prefEnabled) as? Bool ?? true
    }

    static var isAutoLearnEnabled: Bool {
        UserDefaults.standard.object(forKey: prefAutoLearn) as? Bool ?? true
    }

    func recordAICall() {
        lock.lock()
        sessionAiCalls += 1
        lock.unlock()
    }

    func preload(game gameId: String) {
        let gid = Self.normalizeGameId(gameId)
        ioQueue.async { [weak self] in
            guard let self else { return }
            self.lock.lock()
            _ = self.getOrLoadLocked(gameId: gid, titleHint: nil)
            self.lock.unlock()
        }
    }

    func lookup(game gameId: String, text rawText: String) -> LookupResult {
        guard Self.isEnabled, !rawText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return .miss
        }
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        let loaded = getOrLoadLocked(gameId: gid, titleHint: nil)
        let res = loaded.matcher.resolve(rawText)
        if res.fullHit { sessionDbHits += 1 }
        else if res.partialHit { sessionPartialHits += 1 }
        lock.unlock()
        return res
    }

    func learn(game gameId: String, source: String, translation: String) {
        guard Self.isAutoLearnEnabled else { return }
        let src = source.trimmingCharacters(in: .whitespacesAndNewlines)
        let vi = translation.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !src.isEmpty, !vi.isEmpty, src.count <= 600, vi.count <= 900 else { return }
        guard Self.compactKey(src) != Self.compactKey(vi) else { return }
        let gid = Self.normalizeGameId(gameId)
        ioQueue.async { [weak self] in
            guard let self else { return }
            self.lock.lock()
            defer { self.lock.unlock() }
            let loaded = self.getOrLoadLocked(gameId: gid, titleHint: nil)
            if loaded.imported[src] != nil || loaded.learned[src] == vi { return }
            loaded.learned[src] = vi
            if loaded.learned.count > Self.maxLearnedPerGame {
                if let dropKey = loaded.learned.keys.first { loaded.learned.removeValue(forKey: dropKey) }
            }
            loaded.matcher.add(source: src, translation: vi, layer: 2)
            try? Self.writeMapFile(self.userFile(gameId: gid, name: "learned.json"), entries: loaded.learned)
        }
    }

    func hasDedicatedDataset(gameId: String, title: String?) -> Bool {
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        defer { lock.unlock() }
        if FileManager.default.fileExists(atPath: userFile(gameId: gid, name: "imported.json").path) { return true }
        if findManifestEntryLocked(gameId: gid, title: title) != nil { return true }
        return loadGameMenusLocked()[gid] != nil
    }

    func stats(for gameId: String, title: String? = nil) -> Stats {
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        defer { lock.unlock() }
        let loaded = getOrLoadLocked(gameId: gid, titleHint: title)
        return Stats(gameId: gid, gameTitle: loaded.gameTitle, datasetTitle: loaded.datasetTitle,
                     bundledCount: loaded.bundledCount, commonCount: loaded.commonCount,
                     importedCount: loaded.imported.count, learnedCount: loaded.learned.count,
                     sessionDbHits: sessionDbHits, sessionPartialHits: sessionPartialHits,
                     sessionAiCalls: sessionAiCalls)
    }

    func readImported(game gameId: String) -> [String: String] {
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        defer { lock.unlock() }
        return Self.readMapFile(userFile(gameId: gid, name: "imported.json"))
    }

    func parseFile(at url: URL) throws -> ParseResult {
        let data = try Data(contentsOf: url)
        guard data.count <= Self.maxImportBytes else {
            throw NSError(domain: "GameDictionary", code: 1,
                          userInfo: [NSLocalizedDescriptionKey: "Tệp vượt quá giới hạn 16 MB."])
        }
        guard let raw = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .utf16) else {
            throw NSError(domain: "GameDictionary", code: 2,
                          userInfo: [NSLocalizedDescriptionKey: "Không đọc được mã hóa UTF-8 của tệp."])
        }
        let parsed = Self.parseDataset(raw, fileName: url.lastPathComponent)
        if parsed.entries.isEmpty {
            let msg = parsed.skippedNoSource > 0
                ? "Tệp có \(parsed.skippedNoSource) dòng tiếng Việt nhưng chưa có cột câu gốc (source/en) để khớp."
                : "Không tìm thấy cặp dịch hợp lệ trong tệp."
            throw NSError(domain: "GameDictionary", code: 3, userInfo: [NSLocalizedDescriptionKey: msg])
        }
        return parsed
    }

    @discardableResult
    func saveImported(game gameId: String, entries: [String: String], overwrite: Bool) throws -> Int {
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        defer { lock.unlock() }
        var target = overwrite ? [String: String]() : Self.readMapFile(userFile(gameId: gid, name: "imported.json"))
        for (k, v) in entries { target[k] = v }
        try Self.writeMapFile(userFile(gameId: gid, name: "imported.json"), entries: target)
        if gid == activeKey { activeGame = nil }
        _ = getOrLoadLocked(gameId: gid, titleHint: nil)
        return target.count
    }

    func clearLearned(game gameId: String) {
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        defer { lock.unlock() }
        try? FileManager.default.removeItem(at: userFile(gameId: gid, name: "learned.json"))
        if gid == activeKey { activeGame = nil }
    }

    func clearImported(game gameId: String) {
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        defer { lock.unlock() }
        try? FileManager.default.removeItem(at: userFile(gameId: gid, name: "imported.json"))
        if gid == activeKey { activeGame = nil }
    }

    func resolveSlug(gameId: String, title: String?) -> String {
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        defer { lock.unlock() }
        if let entry = findManifestEntryLocked(gameId: gid, title: title),
           let slug = entry["slug"] as? String, !slug.isEmpty {
            return slug
        }
        return Self.slugifyTitle(title, fallbackId: gid)
    }

    private func getOrLoadLocked(gameId: String, titleHint: String?) -> LoadedGame {
        if let loaded = activeGame, activeKey == gameId { return loaded }
        let title = titleHint ?? UserDefaults.standard.string(forKey: "hgh.title." + gameId) ?? gameId
        let matcher = Matcher()
        let imported = Self.readMapFile(userFile(gameId: gameId, name: "imported.json"))
        matcher.addAll(imported, layer: 0)

        var bundled = [String: String]()
        var datasetTitle = ""
        if let entry = findManifestEntryLocked(gameId: gameId, title: title) {
            datasetTitle = entry["title"] as? String ?? ""
            if let rel = entry["file"] as? String, !rel.isEmpty {
                for (k, v) in loadBundledDataset(relativePath: rel) { bundled[k] = v }
            }
        }
        if let menu = loadGameMenusLocked()[gameId] {
            for (k, v) in menu where bundled[k] == nil { bundled[k] = v }
        }
        matcher.addAll(bundled, layer: 1)

        let learned = Self.readMapFile(userFile(gameId: gameId, name: "learned.json"))
        matcher.addAll(learned, layer: 2)

        let common = loadCommonLocked()
        matcher.addAll(common, layer: 3)

        let loaded = LoadedGame(gameId: gameId, gameTitle: title, datasetTitle: datasetTitle,
                                bundledCount: bundled.count, commonCount: common.count,
                                imported: imported, learned: learned, matcher: matcher)
        activeKey = gameId
        activeGame = loaded
        return loaded
    }

    private func loadManifestLocked() -> [String: Any] {
        if let m = manifestCache { return m }
        if let url = Bundle.main.url(forResource: "manifest", withExtension: "json", subdirectory: "game_datasets"),
           let data = try? Data(contentsOf: url),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            manifestCache = obj
            return obj
        }
        manifestCache = [:]
        return [:]
    }

    private func findManifestEntryLocked(gameId: String, title: String?) -> [String: Any]? {
        let manifest = loadManifestLocked()
        guard let games = manifest["games"] as? [[String: Any]] else { return nil }
        let lowerId = gameId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let lowerTitle = (title ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased()

        for g in games {
            if let slug = g["slug"] as? String, slug.lowercased() == lowerId { return g }
            if let ids = g["ids"] as? [String], ids.contains(where: { $0.lowercased() == lowerId }) { return g }
        }
        if !lowerTitle.isEmpty {
            for g in games {
                if let t = g["title"] as? String, !t.isEmpty,
                   lowerTitle == t.lowercased() || lowerTitle.contains(t.lowercased()) { return g }
                if let aliases = g["aliases"] as? [String],
                   aliases.contains(where: { !$0.isEmpty && lowerTitle.contains($0.lowercased()) }) { return g }
            }
        }
        return nil
    }

    private func loadCommonLocked() -> [String: String] {
        if let c = commonCache { return c }
        let rel = loadManifestLocked()["common"] as? String ?? "common/localization_vi.json"
        let entries = loadBundledDataset(relativePath: rel)
        commonCache = entries
        return entries
    }

    private func loadBundledDataset(relativePath: String) -> [String: String] {
        guard let root = Bundle.main.resourceURL?.appendingPathComponent("game_datasets").appendingPathComponent(relativePath),
              let data = try? Data(contentsOf: root),
              let raw = String(data: data, encoding: .utf8) else { return [:] }
        return Self.parseDataset(raw, fileName: relativePath).entries
    }

    private func loadGameMenusLocked() -> [String: [String: String]] {
        if let m = gameMenusCache { return m }
        var out = [String: [String: String]]()
        if let url = Bundle.main.url(forResource: "games", withExtension: "json"),
           let data = try? Data(contentsOf: url),
           let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] {
            for item in arr {
                guard let id = item["id"] as? String, let menu = item["menu"] as? [String: String], !menu.isEmpty else { continue }
                out[id] = menu
            }
        }
        gameMenusCache = out
        return out
    }

    private func userFile(gameId: String, name: String) -> URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return base.appendingPathComponent("HGH", isDirectory: true)
            .appendingPathComponent("game_datasets", isDirectory: true)
            .appendingPathComponent(Self.sanitizeFolderName(gameId), isDirectory: true)
            .appendingPathComponent(name)
    }

    private static func readMapFile(_ url: URL) -> [String: String] {
        guard let data = try? Data(contentsOf: url),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return [:] }
        if let entries = obj["entries"] as? [String: String] { return entries }
        var out = [String: String]()
        for (k, v) in obj {
            if let s = v as? String, !k.isEmpty, !s.isEmpty { out[k] = s }
        }
        return out
    }

    private static func writeMapFile(_ url: URL, entries: [String: String]) throws {
        let dir = url.deletingLastPathComponent()
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let data = try JSONSerialization.data(withJSONObject: ["entries": entries], options: [.sortedKeys])
        try data.write(to: url, options: .atomic)
    }

    // MARK: - Pure Helpers & Multi-format Parser

    static func normalizeGameId(_ id: String?) -> String {
        let s = (id ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return s.isEmpty ? "default" : s
    }

    static func sanitizeFolderName(_ id: String) -> String {
        let cleaned = id.unicodeScalars.map { s -> Character in
            let v = s.value
            let ok = (v >= 48 && v <= 57) || (v >= 65 && v <= 90) || (v >= 97 && v <= 122) || v == 45 || v == 95
            return ok ? Character(s) : "_"
        }
        let str = String(cleaned)
        return str.isEmpty ? "default" : String(str.prefix(64))
    }

    static func slugifyTitle(_ title: String?, fallbackId: String) -> String {
        let base = (title?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false)
            ? title!.trimmingCharacters(in: .whitespacesAndNewlines)
            : normalizeGameId(fallbackId)
        let folded = base.replacingOccurrences(of: "đ", with: "d").replacingOccurrences(of: "Đ", with: "D")
            .folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "en_US_POSIX"))
            .lowercased()
        var out = ""
        var lastUnderscore = true
        for scalar in folded.unicodeScalars {
            let v = scalar.value
            if (v >= 97 && v <= 122) || (v >= 48 && v <= 57) {
                out.append(Character(scalar))
                lastUnderscore = false
            } else if !lastUnderscore {
                out.append("_")
                lastUnderscore = true
            }
        }
        while out.hasSuffix("_") { out.removeLast() }
        if out.isEmpty { out = sanitizeFolderName(fallbackId).lowercased() }
        if out.count > 48 {
            out = String(out.prefix(48))
            while out.hasSuffix("_") { out.removeLast() }
        }
        return out.isEmpty ? "custom_game" : out
    }

    static func normalizeWords(_ text: String) -> String {
        let unified = text.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "\u{2019}", with: "'")
            .replacingOccurrences(of: "\u{2018}", with: "'")
            .replacingOccurrences(of: "\u{201C}", with: "\"")
            .replacingOccurrences(of: "\u{201D}", with: "\"")
            .replacingOccurrences(of: "\u{2013}", with: "-")
            .replacingOccurrences(of: "\u{2014}", with: "-")
            .lowercased()
        var out = ""
        out.reserveCapacity(unified.count)
        var lastSpace = true
        for ch in unified {
            if ch.isLetter || ch.isNumber || ch == "'" || ch == "+" {
                out.append(ch)
                lastSpace = false
            } else if !lastSpace {
                out.append(" ")
                lastSpace = true
            }
        }
        while out.hasSuffix(" ") { out.removeLast() }
        return out
    }

    static func compactKey(_ text: String) -> String {
        let lower = text.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        var out = ""
        out.reserveCapacity(lower.count)
        for ch in lower where ch.isLetter || ch.isNumber || ch == "+" {
            out.append(ch)
        }
        return out
    }

    static func digitsOnly(_ text: String) -> String {
        String(text.filter { $0 >= "0" && $0 <= "9" })
    }

    static func editDistanceBounded(_ a: [Character], _ b: [Character], limit: Int) -> Int {
        let la = a.count, lb = b.count
        var prev = Array(0...lb)
        var curr = Array(repeating: 0, count: lb + 1)
        for i in 1...la {
            curr[0] = i
            var rowMin = i
            let ca = a[i - 1]
            for j in 1...lb {
                let cost = ca == b[j - 1] ? 0 : 1
                let v = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                curr[j] = v
                if v < rowMin { rowMin = v }
            }
            if rowMin > limit { return limit + 1 }
            swap(&prev, &curr)
        }
        return prev[lb]
    }

    private static let trailingContinuation = Set([
        "and", "or", "but", "to", "the", "of", "in", "on", "at", "with", "for",
        "that", "which", "who", "a", "an", "is", "are", "was", "were", "be", "have", "has", "will", "not"
    ])

    static func isIndependentMenuBlock(_ lines: [String]) -> Bool {
        guard lines.count >= 2 else { return false }
        var numbered = 0
        var totalLen = 0
        for line in lines {
            let t = line.trimmingCharacters(in: .whitespacesAndNewlines)
            if t.hasSuffix(",") { return false }
            if let lastWord = t.split(whereSeparator: { !$0.isLetter }).last?.lowercased(),
               trailingContinuation.contains(lastWord) {
                return false
            }
            if t.range(of: #"^\d{1,2}[.)]\s+"#, options: .regularExpression) != nil { numbered += 1 }
            totalLen += t.count
        }
        if numbered >= 2 { return true }
        return (totalLen / lines.count) <= 42
    }

    private static let metaKeys = Set([
        "game", "slug", "id", "title", "name", "language", "lang", "version", "author", "description", "source_lang", "target_lang"
    ])
    private static let sourceFields = ["source", "en", "original", "src", "english", "text_en", "msgid", "origin", "key_text"]
    private static let targetFields = ["vi", "target", "translation", "vietnamese", "text_vi", "msgstr", "translated", "text"]

    static func parseDataset(_ rawInput: String, fileName: String) -> ParseResult {
        var out = [String: String]()
        let clean = rawInput.hasPrefix("\u{FEFF}") ? String(rawInput.dropFirst()) : rawInput
        let trimmed = clean.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return ParseResult(entries: [:], skippedNoSource: 0, format: "empty") }

        let lower = fileName.lowercased()
        if trimmed.hasPrefix("{") || trimmed.hasPrefix("[") {
            if let data = trimmed.data(using: .utf8),
               let obj = try? JSONSerialization.jsonObject(with: data) {
                var skipped = 0
                if let arr = obj as? [Any] {
                    parseJSONArray(arr, into: &out, skipped: &skipped)
                    return ParseResult(entries: out, skippedNoSource: skipped, format: "json")
                }
                if let dict = obj as? [String: Any] {
                    for wrapper in ["entries", "strings", "translations", "data", "items", "localization"] {
                        if let arr = dict[wrapper] as? [Any] {
                            parseJSONArray(arr, into: &out, skipped: &skipped)
                            return ParseResult(entries: out, skippedNoSource: skipped, format: "json")
                        }
                        if let map = dict[wrapper] as? [String: Any] {
                            parseJSONObject(map, into: &out, skipped: &skipped, skipMeta: false)
                            return ParseResult(entries: out, skippedNoSource: skipped, format: "json")
                        }
                    }
                    parseJSONObject(dict, into: &out, skipped: &skipped, skipMeta: true)
                    return ParseResult(entries: out, skippedNoSource: skipped, format: "json")
                }
            }
        }

        if lower.hasSuffix(".po") || (trimmed.contains("msgid \"") && trimmed.contains("msgstr \"")) {
            parsePO(trimmed, into: &out)
            return ParseResult(entries: out, skippedNoSource: 0, format: "po")
        }

        if lower.hasSuffix(".csv") {
            parseCSV(trimmed, into: &out)
            return ParseResult(entries: out, skippedNoSource: 0, format: "csv")
        }

        parseDelimited(trimmed, into: &out)
        return ParseResult(entries: out, skippedNoSource: 0, format: lower.hasSuffix(".tsv") ? "tsv" : "txt")
    }

    private static func parseJSONArray(_ arr: [Any], into out: inout [String: String], skipped: inout Int) {
        for item in arr {
            if let obj = item as? [String: Any] {
                let src = firstString(obj, keys: sourceFields)
                let vi = firstString(obj, keys: targetFields)
                if !src.isEmpty && !vi.isEmpty { out[src] = vi }
                else if src.isEmpty && !vi.isEmpty { skipped += 1 }
            } else if let pair = item as? [String], pair.count >= 2 {
                let s = pair[0].trimmingCharacters(in: .whitespacesAndNewlines)
                let v = pair[1].trimmingCharacters(in: .whitespacesAndNewlines)
                if !s.isEmpty && !v.isEmpty { out[s] = v }
            }
        }
    }

    private static func parseJSONObject(_ obj: [String: Any], into out: inout [String: String], skipped: inout Int, skipMeta: Bool) {
        for (key, value) in obj {
            if skipMeta && metaKeys.contains(key.lowercased()) { continue }
            if let str = value as? String {
                let k = key.trimmingCharacters(in: .whitespacesAndNewlines)
                let v = str.trimmingCharacters(in: .whitespacesAndNewlines)
                if !k.isEmpty && !v.isEmpty { out[k] = v }
            } else if let nested = value as? [String: Any] {
                let src = firstString(nested, keys: sourceFields)
                let vi = firstString(nested, keys: targetFields)
                if !src.isEmpty && !vi.isEmpty { out[src] = vi }
                else if src.isEmpty && !vi.isEmpty { skipped += 1 }
            }
        }
    }

    private static func firstString(_ obj: [String: Any], keys: [String]) -> String {
        for k in keys {
            if let s = obj[k] as? String {
                let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
                if !t.isEmpty { return t }
            }
        }
        return ""
    }

    private static func parsePO(_ raw: String, into out: inout [String: String]) {
        var msgid = "", msgstr = "", mode = 0
        func flush() {
            let k = msgid.trimmingCharacters(in: .whitespacesAndNewlines)
            let v = msgstr.trimmingCharacters(in: .whitespacesAndNewlines)
            if !k.isEmpty && !v.isEmpty { out[k] = v }
            msgid = ""; msgstr = ""
        }
        for line in raw.components(separatedBy: .newlines) {
            let t = line.trimmingCharacters(in: .whitespacesAndNewlines)
            if t.isEmpty || t.hasPrefix("#") { flush(); mode = 0; continue }
            if t.hasPrefix("msgid ") {
                flush(); mode = 1
                msgid += unquotePO(String(t.dropFirst(6)).trimmingCharacters(in: .whitespaces))
            } else if t.hasPrefix("msgstr ") {
                mode = 2
                msgstr += unquotePO(String(t.dropFirst(7)).trimmingCharacters(in: .whitespaces))
            } else if t.hasPrefix("\"") && t.hasSuffix("\"") {
                if mode == 1 { msgid += unquotePO(t) }
                else if mode == 2 { msgstr += unquotePO(t) }
            }
        }
        flush()
    }

    private static func unquotePO(_ raw: String) -> String {
        var s = raw
        if s.count >= 2 && s.hasPrefix("\"") && s.hasSuffix("\"") {
            s = String(s.dropFirst().dropLast())
        }
        var out = ""
        var escaping = false
        for ch in s {
            if escaping {
                if ch == "n" { out.append("\n") }
                else if ch == "t" { out.append("\t") }
                else { out.append(ch) }
                escaping = false
            } else if ch == "\\" {
                escaping = true
            } else {
                out.append(ch)
            }
        }
        return out
    }

    private static func parseCSV(_ raw: String, into out: inout [String: String]) {
        for (idx, line) in raw.components(separatedBy: .newlines).enumerated() {
            let t = line.trimmingCharacters(in: .whitespacesAndNewlines)
            if t.isEmpty || t.hasPrefix("#") { continue }
            let cols = splitCSVRow(t)
            guard cols.count >= 2 else { continue }
            let k = cols[0].trimmingCharacters(in: .whitespacesAndNewlines)
            let v = cols[1].trimmingCharacters(in: .whitespacesAndNewlines)
            if idx == 0 && isHeaderPair(k, v) { continue }
            if !k.isEmpty && !v.isEmpty { out[k] = v }
        }
    }

    private static func splitCSVRow(_ row: String) -> [String] {
        var cols = [String]()
        var cur = ""
        var inQuotes = false
        let chars = Array(row)
        var i = 0
        while i < chars.count {
            let c = chars[i]
            if inQuotes {
                if c == "\"" {
                    if i + 1 < chars.count && chars[i + 1] == "\"" { cur.append("\""); i += 1 }
                    else { inQuotes = false }
                } else { cur.append(c) }
            } else {
                if c == "\"" { inQuotes = true }
                else if c == "," { cols.append(cur); cur = "" }
                else { cur.append(c) }
            }
            i += 1
        }
        cols.append(cur)
        return cols
    }

    private static func parseDelimited(_ raw: String, into out: inout [String: String]) {
        for (idx, line) in raw.components(separatedBy: .newlines).enumerated() {
            let t = line.trimmingCharacters(in: .whitespacesAndNewlines)
            if t.isEmpty || t.hasPrefix("#") || t.hasPrefix("//") { continue }
            if let range = t.range(of: "\t") ?? t.range(of: " | ") ?? t.range(of: "|") ?? t.range(of: "=") {
                let k = String(t[..<range.lowerBound]).trimmingCharacters(in: .whitespacesAndNewlines)
                let v = String(t[range.upperBound...]).trimmingCharacters(in: .whitespacesAndNewlines)
                if idx == 0 && isHeaderPair(k, v) { continue }
                if !k.isEmpty && !v.isEmpty { out[k] = v }
            } else if t.contains(",") {
                let cols = splitCSVRow(t)
                if cols.count >= 2 {
                    let k = cols[0].trimmingCharacters(in: .whitespacesAndNewlines)
                    let v = cols[1].trimmingCharacters(in: .whitespacesAndNewlines)
                    if idx == 0 && isHeaderPair(k, v) { continue }
                    if !k.isEmpty && !v.isEmpty { out[k] = v }
                }
            }
        }
    }

    private static func isHeaderPair(_ a: String, _ b: String) -> Bool {
        let x = a.lowercased(), y = b.lowercased()
        return ["source", "en", "english", "original", "key"].contains(x)
            && ["vi", "vietnamese", "target", "translation", "value"].contains(y)
    }

    static func buildLocalizationPayload(slug: String, title: String, entries: [String: String]) throws -> String {
        let payload: [String: Any] = [
            "game": slug,
            "title": title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? slug : title.trimmingCharacters(in: .whitespacesAndNewlines),
            "language": "vi",
            "entries": entries
        ]
        let data = try JSONSerialization.data(withJSONObject: payload, options: [.prettyPrinted, .sortedKeys])
        return (String(data: data, encoding: .utf8) ?? "{}") + "\n"
    }

    static func updateManifestJSON(_ manifestRaw: String, slug: String, gameId: String, gameTitle: String, entryCount: Int) throws -> String {
        var manifest = [String: Any]()
        if let data = manifestRaw.data(using: .utf8),
           let parsed = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            manifest = parsed
        }
        if manifest["version"] == nil { manifest["version"] = 1 }
        manifest["datasetVersion"] = ((manifest["datasetVersion"] as? Int) ?? 1) + 1
        if manifest["common"] == nil { manifest["common"] = "common/localization_vi.json" }
        var games = (manifest["games"] as? [[String: Any]]) ?? []
        let relFile = "\(slug)/localization_vi.json"
        let cleanTitle = gameTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? slug : gameTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        if let idx = games.firstIndex(where: { ($0["slug"] as? String)?.lowercased() == slug.lowercased() }) {
            var item = games[idx]
            if (item["title"] as? String)?.isEmpty ?? true { item["title"] = cleanTitle }
            item["file"] = relFile
            item["count"] = entryCount
            item["datasetVersion"] = ((item["datasetVersion"] as? Int) ?? 1) + 1
            var ids = (item["ids"] as? [String]) ?? []
            if !gameId.isEmpty && gameId != "default" && !ids.contains(where: { $0.lowercased() == gameId.lowercased() }) {
                ids.append(gameId)
            }
            item["ids"] = ids
            games[idx] = item
        } else {
            var ids = [String]()
            if !gameId.isEmpty && gameId != "default" { ids.append(gameId) }
            if slug != gameId { ids.append(slug) }
            games.append([
                "slug": slug,
                "title": cleanTitle,
                "ids": ids,
                "aliases": [cleanTitle.lowercased()],
                "file": relFile,
                "count": entryCount,
                "datasetVersion": 1
            ])
        }
        manifest["games"] = games
        let data = try JSONSerialization.data(withJSONObject: manifest, options: [.prettyPrinted, .sortedKeys])
        return (String(data: data, encoding: .utf8) ?? "{}") + "\n"
    }
}
