import Foundation
import SQLite3

/// Game-aware localization database and exact/fuzzy matcher (pure Foundation + SQLite3 so CLI checks can run it).
/// Resolves user-imported packs (including streaming SQLite packs up to 100 GB), bundled game_datasets,
/// auto-learned AI cache, and common gaming terms before calling AI so tokens are saved.
final class GameDictionary {
    static let shared = GameDictionary()

    static let prefEnabled = "hgh.gameDbEnabled"
    static let prefAutoLearn = "hgh.gameDbAutoLearn"
    private static let maxLearnedPerGame = 4000
    static let maxImportBytes: Int64 = 1024 * 1024 * 1024 * 1024 // 1 TB
    static let streamingThresholdBytes: Int64 = 16 * 1024 * 1024 // 16 MB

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

    func importedDbURL(game gameId: String) -> URL {
        userFile(gameId: Self.normalizeGameId(gameId), name: "imported.db")
    }

    func importedCount(game gameId: String) -> Int {
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        defer { lock.unlock() }
        let jsonCount = Self.readMapFile(userFile(gameId: gid, name: "imported.json")).count
        let dbCount = Int(min(Int64(Int.max), LargeDatasetStore.count(dbURL: userFile(gameId: gid, name: "imported.db"))))
        return jsonCount + dbCount
    }

    private func lookupLargeSingleLocked(dbURL: URL, text: String) -> String? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let norm = Self.compactKey(trimmed)
        if !norm.isEmpty, let hit = LargeDatasetStore.lookupNormalized(dbURL: dbURL, normKey: norm), !hit.isEmpty {
            return hit
        }
        if let range = trimmed.range(of: #"^[^:\n]{1,40}?(?:\s*[:：]\s*|\s+[-–—]\s+)"#, options: .regularExpression) {
            let prefix = String(trimmed[..<range.upperBound])
            let body = String(trimmed[range.upperBound...])
            let bodyNorm = Self.compactKey(body)
            if !bodyNorm.isEmpty, let hit = LargeDatasetStore.lookupNormalized(dbURL: dbURL, normKey: bodyNorm), !hit.isEmpty {
                return prefix + hit
            }
        }
        if let range = trimmed.range(of: #"^\s*\d{1,2}[.)]\s+"#, options: .regularExpression) {
            let prefix = String(trimmed[..<range.upperBound])
            let body = String(trimmed[range.upperBound...])
            let bodyNorm = Self.compactKey(body)
            if !bodyNorm.isEmpty, let hit = LargeDatasetStore.lookupNormalized(dbURL: dbURL, normKey: bodyNorm), !hit.isEmpty {
                return prefix + hit
            }
        }
        return nil
    }

    private func lookupLargeDbLocked(dbURL: URL, rawText: String) -> String? {
        guard FileManager.default.fileExists(atPath: dbURL.path) else { return nil }
        if let direct = lookupLargeSingleLocked(dbURL: dbURL, text: rawText) { return direct }
        if rawText.contains("\n") {
            let joined = rawText.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.joined(separator: " ")
            if let joinedHit = lookupLargeSingleLocked(dbURL: dbURL, text: joined) { return joinedHit }
            let lines = rawText.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
            var out = [String]()
            for line in lines {
                guard let hit = lookupLargeSingleLocked(dbURL: dbURL, text: line) else { return nil }
                out.append(hit)
            }
            if !out.isEmpty { return out.joined(separator: "\n") }
        }
        return nil
    }

    func lookup(game gameId: String, text rawText: String) -> LookupResult {
        guard Self.isEnabled, !rawText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return .miss
        }
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        let dbURL = userFile(gameId: gid, name: "imported.db")
        if let largeHit = lookupLargeDbLocked(dbURL: dbURL, rawText: rawText) {
            sessionDbHits += 1
            lock.unlock()
            return LookupResult(fullHit: true, partialHit: false, text: largeHit, sourceLayer: "imported",
                                originalLines: [rawText], resolvedLines: [largeHit], missingIndices: [])
        }
        let loaded = getOrLoadLocked(gameId: gid, titleHint: nil)
        var res = loaded.matcher.resolve(rawText)
        let sharedURL = userFile(gameId:gid,name:"community.db")
        let community = !res.fullHit && FileManager.default.fileExists(atPath:sharedURL.path)
        if community,let hit = lookupLargeDbLocked(dbURL:sharedURL,rawText:rawText) { res = .full(hit,layer:"community") }
        if !res.fullHit && rawText.contains("\n") && (community || FileManager.default.fileExists(atPath:dbURL.path)) {
            let rows = rawText.components(separatedBy:.newlines).map { $0.trimmingCharacters(in:.whitespaces) }.filter { !$0.isEmpty }
            var missing = [Int]()
            var resolved = [String]()
            for (index,row) in rows.enumerated() {
                if let local = lookupLargeSingleLocked(dbURL:dbURL,text:row) ?? (community ? lookupLargeSingleLocked(dbURL:sharedURL,text:row) : nil) { resolved.append(local) }
                else {
                    let fallback = loaded.matcher.resolve(row)
                    if !fallback.fullHit { missing.append(index) }
                    resolved.append(fallback.fullHit ? fallback.text : row)
                }
            }
            if missing.count < rows.count {
                res = missing.isEmpty ? .full(resolved.joined(separator:"\n"),layer:"mixed")
                    : .partial(originals:rows,resolved:resolved,missing:missing)
            }
        }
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
        if FileManager.default.fileExists(atPath: userFile(gameId: gid, name: "imported.json").path)
            || FileManager.default.fileExists(atPath: userFile(gameId: gid, name: "imported.db").path) { return true }
        if findManifestEntryLocked(gameId: gid, title: title) != nil { return true }
        return loadGameMenusLocked()[gid] != nil
    }

    func stats(for gameId: String, title: String? = nil) -> Stats {
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        defer { lock.unlock() }
        let loaded = getOrLoadLocked(gameId: gid, titleHint: title)
        let dbCount = Int(min(Int64(Int.max), LargeDatasetStore.count(dbURL: userFile(gameId: gid, name: "imported.db"))))
        return Stats(gameId: gid, gameTitle: loaded.gameTitle, datasetTitle: loaded.datasetTitle,
                     bundledCount: loaded.bundledCount, commonCount: loaded.commonCount,
                     importedCount: loaded.imported.count + dbCount, learnedCount: loaded.learned.count,
                     sessionDbHits: sessionDbHits, sessionPartialHits: sessionPartialHits,
                     sessionAiCalls: sessionAiCalls)
    }

    func readImported(game gameId: String) -> [String: String] {
        let gid = Self.normalizeGameId(gameId)
        lock.lock()
        defer { lock.unlock() }
        return Self.readMapFile(userFile(gameId: gid, name: "imported.json"))
    }

    func importLargeFile(
        at url: URL,
        game gameId: String,
        overwrite: Bool,
        progress: ((Int64, Int64, Int64) -> Void)? = nil
    ) throws -> LargeDatasetStore.ImportStats {
        let gid = Self.normalizeGameId(gameId)
        let dbURL = userFile(gameId: gid, name: "imported.db")
        let res = try LargeDatasetStore.importFile(sourceURL: url, dbURL: dbURL, overwrite: overwrite, progress: progress)
        lock.lock()
        if overwrite {
            try? FileManager.default.removeItem(at: userFile(gameId: gid, name: "imported.json"))
        }
        if gid == activeKey { activeGame = nil }
        lock.unlock()
        return res
    }

    func parseFile(at url: URL) throws -> ParseResult {
        let fileSize = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize).map { Int64($0) }
            ?? ((try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value ?? 0)
        guard fileSize <= Self.maxImportBytes else {
            throw NSError(domain: "GameDictionary", code: 1,
                          userInfo: [NSLocalizedDescriptionKey: "Tệp vượt quá giới hạn tối đa 1 TB."])
        }
        let source = try FileHandle(forReadingFrom: url)
        defer { try? source.close() }
        let data = try source.read(upToCount: Int(Self.streamingThresholdBytes)+1) ?? Data()
        guard Int64(data.count) <= Self.streamingThresholdBytes else {
            throw NSError(domain: "GameDictionary", code: 1,
                          userInfo: [NSLocalizedDescriptionKey: "Tệp lớn hơn 16 MB cần nhập qua luồng SQLite (importLargeFile)."])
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
        if overwrite { LargeDatasetStore.delete(dbURL: userFile(gameId: gid, name: "imported.db")) }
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
        LargeDatasetStore.delete(dbURL: userFile(gameId: gid, name: "imported.db"))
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

/// O(1)-RAM streaming JSON/JSONL parser and on-disk SQLite3 store for datasets up to 1 TB
/// with sub-millisecond indexed OCR lookup (exact + prefix/length fuzzy typo recovery).
enum LargeDatasetStore {
    struct ImportStats {
        let importedCount: Int64
        let totalInDb: Int64
        let bytesRead: Int64
    }

    private static let metadataKeys: Set<String> = [
        "game", "slug", "id", "title", "name", "language", "lang",
        "version", "author", "description", "source_lang", "target_lang"
    ]
    private static let sourceFields: Set<String> = [
        "source", "en", "original", "src", "english", "text_en", "msgid", "origin", "key_text"
    ]
    private static let targetFields: Set<String> = [
        "vi", "target", "translation", "vietnamese", "text_vi", "msgstr", "translated", "text"
    ]
    private static let batchSize: Int64 = 5000
    private static let maxStringBytes = 32768
    private static let prefixLen = 12
    private static let sqliteTransient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

    private static let dbLock = NSLock()
    private static var cachedPath = ""
    private static var cachedDb: OpaquePointer?
    private static var cachedHasPrefixIndex = false
    private static var hotCache: [String: String] = [:]
    private static var hotOrder: [String] = []

    static func prefixKey(_ norm: String) -> String {
        String(norm.prefix(prefixLen))
    }

    static func closeCached() {
        dbLock.lock()
        defer { dbLock.unlock() }
        if let db = cachedDb {
            sqlite3_close_v2(db)
            cachedDb = nil
        }
        cachedPath = ""
        cachedHasPrefixIndex = false
        hotCache.removeAll()
        hotOrder.removeAll()
    }

    static func delete(dbURL: URL) {
        dbLock.lock()
        if dbURL.path == cachedPath, let db = cachedDb {
            sqlite3_close_v2(db)
            cachedDb = nil
            cachedPath = ""
            cachedHasPrefixIndex = false
            hotCache.removeAll()
            hotOrder.removeAll()
        }
        dbLock.unlock()
        let fm = FileManager.default
        try? fm.removeItem(at: dbURL)
        try? fm.removeItem(atPath: dbURL.path + "-wal")
        try? fm.removeItem(atPath: dbURL.path + "-shm")
        try? fm.removeItem(atPath: dbURL.path + "-journal")
    }

    private static func putHotLocked(_ key: String, _ value: String) {
        if hotCache[key] == nil {
            hotOrder.append(key)
            if hotOrder.count > 512 {
                let drop = hotOrder.removeFirst()
                hotCache.removeValue(forKey: drop)
            }
        }
        hotCache[key] = value
    }

    private static func openReadOnlyLocked(dbURL: URL) -> OpaquePointer? {
        if let db = cachedDb, cachedPath == dbURL.path { return db }
        if let db = cachedDb { sqlite3_close_v2(db); cachedDb = nil; cachedPath = ""; cachedHasPrefixIndex = false }
        guard FileManager.default.fileExists(atPath: dbURL.path) else { return nil }
        var db: OpaquePointer?
        if sqlite3_open_v2(dbURL.path, &db, SQLITE_OPEN_READONLY, nil) == SQLITE_OK, let opened = db {
            sqlite3_exec(opened, "PRAGMA cache_size=-16000; PRAGMA mmap_size=67108864;", nil, nil, nil)
            var hasPfx = false
            var stmt: OpaquePointer?
            if sqlite3_prepare_v2(opened, "PRAGMA table_info(entries);", -1, &stmt, nil) == SQLITE_OK, let s = stmt {
                while sqlite3_step(s) == SQLITE_ROW {
                    if let ptr = sqlite3_column_text(s, 1), String(cString: ptr).lowercased() == "pfx" {
                        hasPfx = true; break
                    }
                }
                sqlite3_finalize(s)
            }
            cachedDb = opened
            cachedPath = dbURL.path
            cachedHasPrefixIndex = hasPfx
            hotCache.removeAll()
            hotOrder.removeAll()
            return opened
        }
        if let db { sqlite3_close_v2(db) }
        return nil
    }

    static func count(dbURL: URL) -> Int64 {
        dbLock.lock()
        defer { dbLock.unlock() }
        guard let db = openReadOnlyLocked(dbURL: dbURL) else { return 0 }
        var stmt: OpaquePointer?
        if sqlite3_prepare_v2(db,"SELECT total FROM import_stats WHERE id=1",-1,&stmt,nil)==SQLITE_OK,let stats=stmt {
            let saved = sqlite3_step(stats)==SQLITE_ROW ? sqlite3_column_int64(stats,0) : nil
            sqlite3_finalize(stats)
            stmt=nil
            if let saved { return saved }
        }
        guard sqlite3_prepare_v2(db, "SELECT COUNT(*) FROM entries", -1, &stmt, nil) == SQLITE_OK, let s = stmt else {
            return 0
        }
        defer { sqlite3_finalize(s) }
        return sqlite3_step(s) == SQLITE_ROW ? sqlite3_column_int64(s, 0) : 0
    }

    static func ocrSimilarity(_ a: String, _ b: String) -> Double {
        if a.isEmpty || b.isEmpty { return 0 }
        if a == b { return 1 }
        guard (a.last?.isLetter == true && b.last?.isLetter == true) || a.filter({$0.isNumber}) == b.filter({$0.isNumber}) else { return 0 }
        let ca = Array(a.unicodeScalars)
        let cb = Array(b.unicodeScalars)
        let n = ca.count, m = cb.count
        let maxLen = max(n, m)
        if abs(n - m) > max(4, maxLen / 5) { return 0 }
        if maxLen > 180 {
            let sa = Set(a.split(separator: " "))
            let tb = b.split(separator: " ")
            let shared = tb.filter { sa.contains($0) }.count
            return Double(2 * shared) / Double(max(1, sa.count + tb.count))
        }
        var prev = Array(0...m)
        var curr = Array(repeating: 0, count: m + 1)
        for i in 1...n {
            curr[0] = i
            let x = ca[i - 1]
            for j in 1...m {
                let cost = (x == cb[j - 1]) ? 0 : 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            swap(&prev, &curr)
        }
        return 1.0 - (Double(prev[m]) / Double(maxLen))
    }

    static func lookupNormalized(dbURL: URL, normKey: String) -> String? {
        guard !normKey.isEmpty else { return nil }
        dbLock.lock()
        defer { dbLock.unlock() }
        guard let db = openReadOnlyLocked(dbURL: dbURL) else { return nil }
        let cacheKey = cachedPath + "\n" + normKey
        if let cached = hotCache[cacheKey] { return cached.isEmpty ? nil : cached }

        // 1. Exact B-tree PRIMARY KEY lookup (O(log N), < 0.1 ms even at 1 TB)
        var stmt: OpaquePointer?
        if sqlite3_prepare_v2(db, "SELECT tgt FROM entries WHERE norm = ? LIMIT 1", -1, &stmt, nil) == SQLITE_OK,
           let s = stmt {
            defer { sqlite3_finalize(s) }
            normKey.withCString { sqlite3_bind_text(s, 1, $0, -1, sqliteTransient) }
            if sqlite3_step(s) == SQLITE_ROW, let ptr = sqlite3_column_text(s, 0) {
                let hit = String(cString: ptr)
                putHotLocked(cacheKey, hit)
                return hit
            }
        }
        // 2. Indexed prefix + length fuzzy lookup for minor OCR typos (no table scan!)
        if cachedHasPrefixIndex && normKey.count >= 8 {
            let pfx = prefixKey(normKey)
            let minLen = Int64(max(4, normKey.count - 4))
            let maxLen = Int64(normKey.count + 4)
            var fstmt: OpaquePointer?
            if sqlite3_prepare_v2(db, "SELECT norm, tgt FROM entries WHERE pfx = ? AND len BETWEEN ? AND ? LIMIT 16", -1, &fstmt, nil) == SQLITE_OK,
               let fs = fstmt {
                defer { sqlite3_finalize(fs) }
                pfx.withCString { sqlite3_bind_text(fs, 1, $0, -1, sqliteTransient) }
                sqlite3_bind_int64(fs, 2, minLen)
                sqlite3_bind_int64(fs, 3, maxLen)
                var best: String?
                var bestScore = 0.85
                while sqlite3_step(fs) == SQLITE_ROW {
                    guard let np = sqlite3_column_text(fs, 0), let tp = sqlite3_column_text(fs, 1) else { continue }
                    let candNorm = String(cString: np)
                    let candTgt = String(cString: tp)
                    let sim = ocrSimilarity(normKey, candNorm)
                    if sim == bestScore && best != candTgt { best = nil }
                    if sim > bestScore {
                        bestScore = sim
                        best = candTgt
                    }
                }
                if let best, !best.isEmpty {
                    putHotLocked(cacheKey, best)
                    return best
                }
            }
        }
        putHotLocked(cacheKey, "")
        return nil
    }

    static func importFile(
        sourceURL: URL,
        dbURL: URL,
        overwrite: Bool,
        progress: ((Int64, Int64, Int64) -> Void)? = nil
    ) throws -> ImportStats {
        let totalBytes = (try? sourceURL.resourceValues(forKeys: [.fileSizeKey]).fileSize).map { Int64($0) }
            ?? ((try? FileManager.default.attributesOfItem(atPath: sourceURL.path)[.size] as? NSNumber)?.int64Value ?? 0)
        guard totalBytes <= GameDictionary.maxImportBytes else {
            throw NSError(domain: "LargeDatasetStore", code: 1,
                          userInfo: [NSLocalizedDescriptionKey: "Tệp vượt quá giới hạn tối đa 1 TB."])
        }
        try FileManager.default.createDirectory(at: dbURL.deletingLastPathComponent(), withIntermediateDirectories: true)
        closeCached()
        if overwrite { delete(dbURL: dbURL) }

        var db: OpaquePointer?
        guard sqlite3_open_v2(dbURL.path, &db, SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE, nil) == SQLITE_OK,
              let writeDb = db else {
            if let db { sqlite3_close_v2(db) }
            throw NSError(domain: "LargeDatasetStore", code: 2,
                          userInfo: [NSLocalizedDescriptionKey: "Không mở được cơ sở dữ liệu SQLite."])
        }
        defer { sqlite3_close_v2(writeDb) }

        func databaseError() -> NSError {
            let code = sqlite3_errcode(writeDb)
            let detail = code == SQLITE_FULL ? "Không đủ dung lượng để lưu dữ liệu và chỉ mục." : String(cString:sqlite3_errmsg(writeDb))
            return NSError(domain:"LargeDatasetStore",code:Int(code),userInfo:[NSLocalizedDescriptionKey:detail])
        }
        func execute(_ sql:String) throws {
            guard sqlite3_exec(writeDb,sql,nil,nil,nil) == SQLITE_OK else { throw databaseError() }
        }
        try execute("PRAGMA journal_mode=WAL; PRAGMA synchronous=NORMAL; PRAGMA temp_store=FILE; PRAGMA cache_size=-16000;")
        try execute("CREATE TABLE IF NOT EXISTS entries (norm TEXT PRIMARY KEY, pfx TEXT NOT NULL DEFAULT '', len INTEGER NOT NULL DEFAULT 0, src TEXT NOT NULL, tgt TEXT NOT NULL);")
        try execute("CREATE INDEX IF NOT EXISTS idx_entries_pfx_len ON entries(pfx, len);")
        try execute("CREATE TABLE IF NOT EXISTS import_stats(id INTEGER PRIMARY KEY,total INTEGER); DELETE FROM import_stats;")

        var insertStmt: OpaquePointer?
        guard sqlite3_prepare_v2(writeDb, "INSERT OR REPLACE INTO entries (norm, pfx, len, src, tgt) VALUES (?, ?, ?, ?, ?);", -1, &insertStmt, nil) == SQLITE_OK,
              let stmt = insertStmt else {
            throw NSError(domain: "LargeDatasetStore", code: 3,
                          userInfo: [NSLocalizedDescriptionKey: "Không chuẩn bị được lệnh lưu SQLite."])
        }
        defer { sqlite3_finalize(stmt) }

        let handle = try FileHandle(forReadingFrom: sourceURL)
        defer { try? handle.close() }

        var imported: Int64 = 0
        var inBatch: Int64 = 0
        var lastReport = Date().timeIntervalSinceReferenceDate
        let scanner = ByteJsonScanner(handle: handle, limit: GameDictionary.maxImportBytes)

        try execute("BEGIN TRANSACTION;")
        var parseError: Error?
        do {
            try streamParse(scanner: scanner) { src, tgt in
                let k = src.trimmingCharacters(in: .whitespacesAndNewlines)
                let v = tgt.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !k.isEmpty, !v.isEmpty else { return }
                let norm = GameDictionary.compactKey(k)
                guard !norm.isEmpty else { return }
                let pfx = prefixKey(norm)
                sqlite3_reset(stmt)
                sqlite3_clear_bindings(stmt)
                norm.withCString { sqlite3_bind_text(stmt, 1, $0, -1, sqliteTransient) }
                pfx.withCString { sqlite3_bind_text(stmt, 2, $0, -1, sqliteTransient) }
                sqlite3_bind_int64(stmt, 3, Int64(norm.count))
                k.withCString { sqlite3_bind_text(stmt, 4, $0, -1, sqliteTransient) }
                v.withCString { sqlite3_bind_text(stmt, 5, $0, -1, sqliteTransient) }
                guard sqlite3_step(stmt) == SQLITE_DONE else { throw databaseError() }
                do {
                    imported += 1
                    inBatch += 1
                    if inBatch >= batchSize {
                        try execute("COMMIT; BEGIN TRANSACTION;")
                        inBatch = 0
                        let now = Date().timeIntervalSinceReferenceDate
                        if now - lastReport >= 0.25 {
                            lastReport = now
                            progress?(imported, scanner.bytesRead, totalBytes)
                        }
                    }
                }
            }
            try execute("COMMIT;")
        } catch {
            sqlite3_exec(writeDb, "ROLLBACK;", nil, nil, nil)
            parseError = error
        }
        if let err = parseError {
            if overwrite && imported == 0 { delete(dbURL: dbURL) }
            throw err
        }
        guard imported > 0 else {
            throw NSError(domain: "LargeDatasetStore", code: 4,
                          userInfo: [NSLocalizedDescriptionKey: "Không tìm thấy cặp dịch hợp lệ trong tệp JSON."])
        }
        closeCached()
        var countStmt: OpaquePointer?
        var totalInDb: Int64 = imported
        if dbURL.lastPathComponent != "community.db", sqlite3_prepare_v2(writeDb, "SELECT COUNT(*) FROM entries;", -1, &countStmt, nil) == SQLITE_OK,
           let cs = countStmt {
            if sqlite3_step(cs) == SQLITE_ROW { totalInDb = sqlite3_column_int64(cs, 0) }
            sqlite3_finalize(cs)
            try execute("INSERT OR REPLACE INTO import_stats VALUES(1,\(totalInDb));")
        }
        progress?(imported, scanner.bytesRead, totalBytes)
        return ImportStats(importedCount: imported, totalInDb: totalInDb, bytesRead: scanner.bytesRead)
    }

    // MARK: - O(1)-RAM Chunked UTF-8 JSON / JSONL Scanner

    private static func streamParse(scanner: ByteJsonScanner, emit: (String, String) throws -> Void) throws {
        var b = try scanner.skipWs(stripBom: true)
        if b == -1 { return }
        if b == 91 { // '['
            _ = try scanner.readByte()
            try parseArray(scanner: scanner, emit: emit)
            return
        }
        if b == 123 { // '{'
            while b == 123 {
                _ = try scanner.readByte()
                try parseRootOrRowObject(scanner: scanner, emit: emit)
                b = try scanner.skipWs(stripBom: false)
                if b == 44 { _ = try scanner.readByte(); b = try scanner.skipWs(stripBom: false) }
            }
            return
        }
        throw NSError(domain: "LargeDatasetStore", code: 5,
                      userInfo: [NSLocalizedDescriptionKey: "Tệp lớn chỉ hỗ trợ định dạng JSON / JSONL hợp lệ."])
    }

    private static func parseRootOrRowObject(scanner: ByteJsonScanner, emit: (String, String) throws -> Void) throws {
        var b = try scanner.skipWs(stripBom: false)
        if b == 125 { _ = try scanner.readByte(); return }
        var rowSrc: String?
        var rowTgt: String?
        var sawNested = false
        while b != -1 && b != 125 {
            guard b == 34 else {
                throw NSError(domain: "LargeDatasetStore", code: 6,
                              userInfo: [NSLocalizedDescriptionKey: "Cú pháp JSON không hợp lệ."])
            }
            let key = try scanner.readString()
            b = try scanner.skipWs(stripBom: false)
            guard b == 58 else {
                throw NSError(domain: "LargeDatasetStore", code: 7,
                              userInfo: [NSLocalizedDescriptionKey: "Thiếu dấu ':' trong JSON."])
            }
            _ = try scanner.readByte()
            b = try scanner.skipWs(stripBom: false)
            if b == 123 {
                _ = try scanner.readByte()
                try parseKeyValueObject(scanner: scanner, emit: emit)
                sawNested = true
            } else if b == 91 {
                _ = try scanner.readByte()
                try parseArray(scanner: scanner, emit: emit)
                sawNested = true
            } else if b == 34 {
                let val = try scanner.readString()
                let low = key.lowercased()
                if sourceFields.contains(low) {
                    if rowSrc == nil || rowSrc!.isEmpty { rowSrc = val }
                } else if targetFields.contains(low) {
                    if rowTgt == nil || rowTgt!.isEmpty { rowTgt = val }
                } else if !metadataKeys.contains(low) {
                    try emit(key, val)
                }
            } else {
                try scanner.skipValue()
            }
            b = try scanner.skipWs(stripBom: false)
            if b == 44 { _ = try scanner.readByte(); b = try scanner.skipWs(stripBom: false) }
            else if b == 125 { _ = try scanner.readByte(); break }
        }
        if !sawNested, let s = rowSrc, let t = rowTgt { try emit(s, t) }
    }

    private static func parseKeyValueObject(scanner: ByteJsonScanner, emit: (String, String) throws -> Void) throws {
        var b = try scanner.skipWs(stripBom: false)
        if b == 125 { _ = try scanner.readByte(); return }
        while b != -1 && b != 125 {
            guard b == 34 else {
                throw NSError(domain: "LargeDatasetStore", code: 6,
                              userInfo: [NSLocalizedDescriptionKey: "Cú pháp JSON không hợp lệ trong object."])
            }
            let key = try scanner.readString()
            b = try scanner.skipWs(stripBom: false)
            guard b == 58 else {
                throw NSError(domain: "LargeDatasetStore", code: 7,
                              userInfo: [NSLocalizedDescriptionKey: "Thiếu dấu ':' trong JSON."])
            }
            _ = try scanner.readByte()
            b = try scanner.skipWs(stripBom: false)
            if b == 34 {
                let val = try scanner.readString()
                if !metadataKeys.contains(key.lowercased()) { try emit(key, val) }
            } else if b == 123 {
                _ = try scanner.readByte()
                try parseRowObject(scanner: scanner, emit: emit)
            } else if b == 91 {
                _ = try scanner.readByte()
                try parseArray(scanner: scanner, emit: emit)
            } else {
                try scanner.skipValue()
            }
            b = try scanner.skipWs(stripBom: false)
            if b == 44 { _ = try scanner.readByte(); b = try scanner.skipWs(stripBom: false) }
            else if b == 125 { _ = try scanner.readByte(); break }
        }
    }

    private static func parseArray(scanner: ByteJsonScanner, emit: (String, String) throws -> Void) throws {
        var b = try scanner.skipWs(stripBom: false)
        if b == 93 { _ = try scanner.readByte(); return }
        while b != -1 && b != 93 {
            if b == 123 {
                _ = try scanner.readByte()
                try parseRowObject(scanner: scanner, emit: emit)
            } else if b == 91 {
                _ = try scanner.readByte()
                try parsePairArray(scanner: scanner, emit: emit)
            } else {
                try scanner.skipValue()
            }
            b = try scanner.skipWs(stripBom: false)
            if b == 44 { _ = try scanner.readByte(); b = try scanner.skipWs(stripBom: false) }
            else if b == 93 { _ = try scanner.readByte(); break }
        }
    }

    private static func parsePairArray(scanner: ByteJsonScanner, emit: (String, String) throws -> Void) throws {
        var first: String?
        var second: String?
        var idx = 0
        var b = try scanner.skipWs(stripBom: false)
        while b != -1 && b != 93 {
            if b == 34 {
                let v = try scanner.readString()
                if idx == 0 { first = v } else if idx == 1 { second = v }
            } else {
                try scanner.skipValue()
            }
            idx += 1
            b = try scanner.skipWs(stripBom: false)
            if b == 44 { _ = try scanner.readByte(); b = try scanner.skipWs(stripBom: false) }
            else if b == 93 { _ = try scanner.readByte(); break }
        }
        if let f = first, let s = second { try emit(f, s) }
    }

    private static func parseRowObject(scanner: ByteJsonScanner, emit: (String, String) throws -> Void) throws {
        var src: String?
        var tgt: String?
        var b = try scanner.skipWs(stripBom: false)
        if b == 125 { _ = try scanner.readByte(); return }
        while b != -1 && b != 125 {
            guard b == 34 else {
                throw NSError(domain: "LargeDatasetStore", code: 6,
                              userInfo: [NSLocalizedDescriptionKey: "Cú pháp JSON không hợp lệ trong mảng."])
            }
            let key = try scanner.readString()
            b = try scanner.skipWs(stripBom: false)
            guard b == 58 else {
                throw NSError(domain: "LargeDatasetStore", code: 7,
                              userInfo: [NSLocalizedDescriptionKey: "Thiếu dấu ':' trong mảng."])
            }
            _ = try scanner.readByte()
            b = try scanner.skipWs(stripBom: false)
            if b == 34 {
                let val = try scanner.readString()
                let low = key.lowercased()
                if sourceFields.contains(low) {
                    if src == nil || src!.isEmpty { src = val }
                } else if targetFields.contains(low) {
                    if tgt == nil || tgt!.isEmpty { tgt = val }
                }
            } else {
                try scanner.skipValue()
            }
            b = try scanner.skipWs(stripBom: false)
            if b == 44 { _ = try scanner.readByte(); b = try scanner.skipWs(stripBom: false) }
            else if b == 125 { _ = try scanner.readByte(); break }
        }
        if let s = src, let t = tgt { try emit(s, t) }
    }

    private final class ByteJsonScanner {
        private let handle: FileHandle
        private let limit: Int64
        private var buf: [UInt8] = []
        private var pos = 0
        private var eof = false
        private(set) var bytesRead: Int64 = 0

        init(handle: FileHandle, limit: Int64) {
            self.handle = handle
            self.limit = limit
        }

        private func refill() throws {
            let chunk = try handle.read(upToCount: 262_144) ?? Data()
            if chunk.isEmpty {
                eof = true
                buf = []
                pos = 0
            } else {
                bytesRead += Int64(chunk.count)
                if bytesRead > limit {
                    throw NSError(domain: "LargeDatasetStore", code: 1,
                                  userInfo: [NSLocalizedDescriptionKey: "Tệp vượt quá giới hạn tối đa 1 TB."])
                }
                buf = [UInt8](chunk)
                pos = 0
            }
        }

        func peekByte() throws -> Int {
            if pos >= buf.count {
                if eof { return -1 }
                try refill()
                if buf.isEmpty { return -1 }
            }
            return Int(buf[pos])
        }

        func readByte() throws -> Int {
            let b = try peekByte()
            if b != -1 { pos += 1 }
            return b
        }

        func skipWs(stripBom: Bool) throws -> Int {
            var b = try peekByte()
            if stripBom && b == 0xEF {
                _ = try readByte()
                if try peekByte() == 0xBB { _ = try readByte() }
                if try peekByte() == 0xBF { _ = try readByte() }
                b = try peekByte()
            }
            while b == 32 || b == 10 || b == 13 || b == 9 {
                _ = try readByte()
                b = try peekByte()
            }
            return b
        }

        func readString() throws -> String {
            guard try readByte() == 34 else {
                throw NSError(domain: "LargeDatasetStore", code: 8,
                              userInfo: [NSLocalizedDescriptionKey: "Thiếu dấu ngoặc kép mở chuỗi JSON."])
            }
            var out = [UInt8]()
            out.reserveCapacity(64)
            while true {
                let b = try readByte()
                if b == -1 {
                    throw NSError(domain: "LargeDatasetStore", code: 9,
                                  userInfo: [NSLocalizedDescriptionKey: "Chuỗi JSON chưa được đóng."])
                }
                if b == 34 { return String(decoding: out, as: UTF8.self) }
                if b == 92 { // '\'
                    let esc = try readByte()
                    if esc == -1 { break }
                    switch esc {
                    case 34: if out.count < maxStringBytes { out.append(34) }
                    case 92: if out.count < maxStringBytes { out.append(92) }
                    case 47: if out.count < maxStringBytes { out.append(47) }
                    case 98: if out.count < maxStringBytes { out.append(8) }
                    case 102: if out.count < maxStringBytes { out.append(12) }
                    case 110: if out.count < maxStringBytes { out.append(10) }
                    case 114: if out.count < maxStringBytes { out.append(13) }
                    case 116: if out.count < maxStringBytes { out.append(9) }
                    case 117: // \uXXXX
                        var code: UInt32 = 0
                        for _ in 0..<4 {
                            let h = try readByte()
                            let digit: UInt32
                            if h >= 48 && h <= 57 { digit = UInt32(h - 48) }
                            else if h >= 65 && h <= 70 { digit = UInt32(h - 55) }
                            else if h >= 97 && h <= 102 { digit = UInt32(h - 87) }
                            else { digit = 0 }
                            code = (code << 4) | digit
                        }
                        if let scalar = UnicodeScalar(code) {
                            let encoded = String(scalar).utf8
                            if out.count + encoded.count <= maxStringBytes { out.append(contentsOf: encoded) }
                        }
                    default:
                        if out.count < maxStringBytes { out.append(UInt8(esc)) }
                    }
                } else {
                    if out.count < maxStringBytes { out.append(UInt8(b)) }
                }
            }
            return String(decoding: out, as: UTF8.self)
        }

        func skipValue() throws {
            var b = try skipWs(stripBom: false)
            if b == 34 {
                _ = try readString()
            } else if b == 123 {
                _ = try readByte()
                var depth = 1
                while depth > 0 {
                    let x = try peekByte()
                    if x == -1 { return }
                    if x == 34 { _ = try readString() }
                    else {
                        _ = try readByte()
                        if x == 123 { depth += 1 }
                        else if x == 125 { depth -= 1 }
                    }
                }
            } else if b == 91 {
                _ = try readByte()
                var depth = 1
                while depth > 0 {
                    let x = try peekByte()
                    if x == -1 { return }
                    if x == 34 { _ = try readString() }
                    else {
                        _ = try readByte()
                        if x == 91 { depth += 1 }
                        else if x == 93 { depth -= 1 }
                    }
                }
            } else {
                while b != -1 && b != 44 && b != 125 && b != 93 && b != 32 && b != 10 && b != 13 && b != 9 {
                    _ = try readByte()
                    b = try peekByte()
                }
            }
        }
    }
}
