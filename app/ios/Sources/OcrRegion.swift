import Foundation
import CoreGraphics

/// Normalized OCR region geometry (default 90% width x 30% height, horizontally centered,
/// 5% bottom margin -> X=5%, Y=65%), letterbox/pillarbox content-bounds mapping,
/// HUD noise filtering, per-game ROI persistence, and hysteresis-stabilized auto subtitle detection.
enum OcrRegion {
    static let defaultX: CGFloat = 0.05
    static let defaultY: CGFloat = 0.65
    static let defaultWidth: CGFloat = 0.90
    static let defaultHeight: CGFloat = 0.30
    static let defaultBottom = CGRect(x: defaultX, y: defaultY, width: defaultWidth, height: defaultHeight)
    static let fullFrame = CGRect(x: 0, y: 0, width: 1, height: 1)
    static let prefAutoDetect = "hgh.autoDetectRoi"

    static func clamp01(_ v: CGFloat) -> CGFloat {
        min(1, max(0, v))
    }

    static func sanitize(_ rect: CGRect) -> CGRect {
        let l = min(0.95, clamp01(rect.minX))
        let t = min(0.95, clamp01(rect.minY))
        let w = min(1 - l, max(0.05, rect.width))
        let h = min(1 - t, max(0.05, rect.height))
        return CGRect(x: l, y: t, width: w, height: h)
    }

    static func preset(band: Int) -> CGRect {
        switch band {
        case 3: return fullFrame
        case 4: return CGRect(x: 0.05, y: 0.08, width: 0.90, height: 0.84)
        case 1: return CGRect(x: defaultX, y: 0.35, width: defaultWidth, height: defaultHeight)
        case 2: return CGRect(x: defaultX, y: 0.05, width: defaultWidth, height: defaultHeight)
        default: return defaultBottom
        }
    }

    /// Maps a normalized top-left ROI into active content bounds (compensating for black letterbox/pillarbox bars).
    static func mapRect(_ roi: CGRect, intoContentBounds bounds: CGRect) -> CGRect {
        let b = bounds.isEmpty ? fullFrame : bounds
        let x = clamp01(b.minX + clamp01(roi.minX) * b.width)
        let y = clamp01(b.minY + clamp01(roi.minY) * b.height)
        let maxX = clamp01(b.minX + clamp01(roi.maxX) * b.width)
        let maxY = clamp01(b.minY + clamp01(roi.maxY) * b.height)
        return CGRect(x: x, y: y, width: max(0.01, maxX - x), height: max(0.01, maxY - y))
    }

    /// Converts top-left normalized rect to Vision's lower-left regionOfInterest.
    static func toVisionRegionOfInterest(_ area: CGRect) -> CGRect {
        let x = clamp01(area.minX)
        let y = clamp01(area.minY)
        let width = min(1 - x, max(0, area.width))
        let height = min(1 - y, max(0, area.height))
        return CGRect(x: x, y: max(0, 1 - (y + height)), width: width, height: height)
    }

    /// Integer pixel rectangle in a frameWidth x frameHeight source frame.
    static func pixelRect(for roi: CGRect, frameWidth: Int, frameHeight: Int, contentBounds: CGRect = fullFrame) -> CGRect {
        let mapped = mapRect(roi, intoContentBounds: contentBounds)
        let w = CGFloat(frameWidth)
        let h = CGFloat(frameHeight)
        let l = max(0, min(w - 1, (mapped.minX * w).rounded()))
        let t = max(0, min(h - 1, (mapped.minY * h).rounded()))
        let r = max(l + 1, min(w, (mapped.maxX * w).rounded()))
        let b = max(t + 1, min(h, (mapped.maxY * h).rounded()))
        return CGRect(x: l, y: t, width: r - l, height: b - t)
    }

    /// Detects symmetric black letterbox/pillarbox bars while safeguarding dark cutscenes.
    static func detectContentBounds(width: Int, height: Int, lumaAt: (Int, Int) -> Int) -> CGRect {
        guard width >= 32, height >= 32 else { return fullFrame }
        var interiorMax = 0
        for gy in 1...5 {
            let y = height * gy / 6
            for gx in 1...5 {
                let x = width * gx / 6
                let l = lumaAt(x, y)
                if l > interiorMax { interiorMax = l }
            }
        }
        if interiorMax < 26 { return fullFrame }

        let blackLimit = 14
        let maxBarY = Int(CGFloat(height) * 0.28)
        let stepY = max(2, height / 90)
        var topPx = 0
        while topPx < maxBarY && isDarkRow(width: width, y: topPx, limit: blackLimit, lumaAt: lumaAt) {
            topPx += stepY
        }
        var bottomBarPx = 0
        while bottomBarPx < maxBarY && isDarkRow(width: width, y: height - 1 - bottomBarPx, limit: blackLimit, lumaAt: lumaAt) {
            bottomBarPx += stepY
        }

        var topNorm: CGFloat = 0
        var bottomNorm: CGFloat = 1
        let topFrac = CGFloat(topPx) / CGFloat(height)
        let botFrac = CGFloat(bottomBarPx) / CGFloat(height)
        if topFrac >= 0.02 && botFrac >= 0.02
            && abs(topFrac - botFrac) <= max(0.03, 0.28 * max(topFrac, botFrac))
            && (1 - topFrac - botFrac) >= 0.45 {
            topNorm = topFrac
            bottomNorm = 1 - botFrac
        }

        let maxBarX = Int(CGFloat(width) * 0.28)
        let stepX = max(2, width / 90)
        var leftPx = 0
        while leftPx < maxBarX && isDarkCol(height: height, x: leftPx, limit: blackLimit, lumaAt: lumaAt) {
            leftPx += stepX
        }
        var rightBarPx = 0
        while rightBarPx < maxBarX && isDarkCol(height: height, x: width - 1 - rightBarPx, limit: blackLimit, lumaAt: lumaAt) {
            rightBarPx += stepX
        }

        var leftNorm: CGFloat = 0
        var rightNorm: CGFloat = 1
        let leftFrac = CGFloat(leftPx) / CGFloat(width)
        let rightFrac = CGFloat(rightBarPx) / CGFloat(width)
        if leftFrac >= 0.02 && rightFrac >= 0.02
            && abs(leftFrac - rightFrac) <= max(0.03, 0.28 * max(leftFrac, rightFrac))
            && (1 - leftFrac - rightFrac) >= 0.45 {
            leftNorm = leftFrac
            rightNorm = 1 - rightFrac
        }

        return CGRect(x: leftNorm, y: topNorm, width: rightNorm - leftNorm, height: bottomNorm - topNorm)
    }

    private static func isDarkRow(width: Int, y: Int, limit: Int, lumaAt: (Int, Int) -> Int) -> Bool {
        let startX = width / 10
        let endX = width - startX
        let samples = 12
        for i in 0..<samples {
            let x = startX + (endX - startX) * i / (samples - 1)
            if lumaAt(x, y) > limit { return false }
        }
        return true
    }

    private static func isDarkCol(height: Int, x: Int, limit: Int, lumaAt: (Int, Int) -> Int) -> Bool {
        let startY = height / 10
        let endY = height - startY
        let samples = 12
        for i in 0..<samples {
            let y = startY + (endY - startY) * i / (samples - 1)
            if lumaAt(x, y) > limit { return false }
        }
        return true
    }

    // MARK: - HUD Noise Filtering

    private static let hudRegex: NSRegularExpression? = {
        let pattern = #"^(?:(?:\[[^\]]{1,8}\]|\([^\)]{1,8}\)|[LR][1-3]|[△○×□✕]|[WASDQERF]|ESC|TAB|ALT|CTRL|SHIFT|SPACE|ENTER|HOLD|PRESS|TAP)\s*){1,3}$|^(?:HP|MP|SP|XP|AP|LP|GP|LV\.?|LVL\.?|FPS|PING|MS|AMMO|MAG|SCORE|PTS?|GOLD|GIL|RUNES?|SOULS?|CREDITS?|MONEY|CASH|TIME)\s*[:/]?\s*[\d,./%+:-]+(?:\s*(?:HP|MP|SP|XP|FPS|MS|PTS?))?$|^(?:[\d,]+(?:\s*/\s*[\d,]+)+|\d{1,3}%|\d{1,2}:\d{2}(?::\d{2})?|\d+\s*(?:m|km|ft|yd|ms|fps|xp|hp|mp|pts?|gold|gil)|[\$€£¥]\s*[\d,]+(?:\.\d{1,2})?)$|^(?:[NESW]{1,2}(?:\s+[NESW]{1,2}){1,6}|\d{1,3}°)$"#
        return try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive])
    }()

    private static let numberedChoiceRegex = try? NSRegularExpression(pattern: #"^\s*\d{1,2}\s*[.)]\s+\S"#, options: [])
    private static let buttonVerbRegex = try? NSRegularExpression(
        pattern: #"^(?:press|hold|tap)\s+(?:\[[^\]]{1,6}\]|[a-z0-9△○×□✕]{1,4})\s+(?:to\s+)?[a-z]{2,14}$"#,
        options: [.caseInsensitive]
    )

    static func isNoise(_ text: String) -> Bool {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.isEmpty { return true }
        var letters = 0
        var hasNonAsciiLetter = false
        for scalar in t.unicodeScalars {
            if CharacterSet.letters.contains(scalar) {
                letters += 1
                if scalar.value > 127 { hasNonAsciiLetter = true }
            }
        }
        if letters == 0 { return true }
        if !hasNonAsciiLetter && letters < 2 { return true }
        return false
    }

    static func filterHudLines(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "" }
        var rows = trimmed.components(separatedBy: .newlines)
        if rows.count > 2 {
            for j in 1..<(rows.count-1) {
                let left=rows[j-1].trimmingCharacters(in:.whitespaces)
                let right=rows[j+1].trimmingCharacters(in:.whitespaces)
                if let first=Int(left.prefix(while:{$0.isNumber})), let last=Int(right.prefix(while:{$0.isNumber})),
                   last==first+2, left.range(of:#"^\d{1,2}[.)]\s+"#,options:.regularExpression) != nil,
                   right.range(of:#"^\d{1,2}[.)]\s+"#,options:.regularExpression) != nil,
                   rows[j].trimmingCharacters(in:.whitespaces).first?.isLetter == true {
                    rows[j]="\(first+1). "+rows[j]
                }
            }
        }
        var kept: [String] = []
        for row in rows {
            let line = row.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ")
            if line.isEmpty { continue }
            let range = NSRange(location: 0, length: line.utf16.count)
            if let numRx = numberedChoiceRegex, numRx.firstMatch(in: line, range: range) != nil {
                kept.append(line)
                continue
            }
            if isNoise(line) { continue }
            if let hudRx = hudRegex, hudRx.firstMatch(in: line, range: range) != nil { continue }
            if let btnRx = buttonVerbRegex, line.count <= 26, btnRx.firstMatch(in: line, range: range) != nil { continue }
            kept.append(line)
        }
        return kept.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
    }

    struct DetectedBlock {
        let text: String
        /// Normalized top-left coordinates [0..1] within the scanned ROI.
        let rect: CGRect
    }

    struct FilteredDialogue {
        let text: String
        let minTop: CGFloat
        let maxBottom: CGFloat
    }

    static func extractDialogue(blocks: [DetectedBlock], probeMode: Bool) -> FilteredDialogue {
        guard !blocks.isEmpty else { return FilteredDialogue(text: "", minTop: 0, maxBottom: 1) }
        var kept: [DetectedBlock] = []
        for b in blocks {
            let clean = filterHudLines(b.text)
            if clean.isEmpty { continue }
            if probeMode && isCornerHudBadge(clean, rect: b.rect) { continue }
            kept.append(DetectedBlock(text: clean, rect: b.rect))
        }
        guard !kept.isEmpty else { return FilteredDialogue(text: "", minTop: 0, maxBottom: 1) }
        kept.sort { a, b in
            let y1 = (a.rect.minY*25).rounded(), y2 = (b.rect.minY*25).rounded()
            if y1 != y2 { return y1 < y2 }
            return a.rect.minX < b.rect.minX
        }
        var minTop: CGFloat = 1
        var maxBottom: CGFloat = 0
        for b in kept {
            minTop = min(minTop, clamp01(b.rect.minY))
            maxBottom = max(maxBottom, clamp01(b.rect.maxY))
        }
        return FilteredDialogue(text: kept.map(\.text).joined(separator: "\n"), minTop: minTop, maxBottom: maxBottom)
    }

    private static func isCornerHudBadge(_ clean: String, rect: CGRect) -> Bool {
        let nearTop = rect.maxY < 0.22
        let nearSideEdge = rect.maxX < 0.22 || rect.minX > 0.78
        let shortNoPunct = clean.count <= 14 && !clean.contains(".") && !clean.contains("?") && !clean.contains("!")
        return nearTop && nearSideEdge && shortNoPunct
    }

    // MARK: - Hysteresis Auto Subtitle Position Tracker

    final class AutoTracker {
        static let probeAfterEmpty = 8
        static let probeInterval = 6
        static let lockConfirmHits = 2
        static let unlockAfterEmpty = 15

        private static let probeZones: [CGRect] = [
            CGRect(x: defaultX, y: 0.36, width: defaultWidth, height: 0.32), // Mid / RPG dialogue box
            CGRect(x: defaultX, y: 0.05, width: defaultWidth, height: 0.31), // Top subtitles
            CGRect(x: defaultX, y: 0.50, width: defaultWidth, height: 0.45)  // Expanded lower-mid 3-line area
        ]

        private var lockedBox: CGRect?
        private var lockedZone = -1
        private var candidateZone = -1
        private var candidateHits = 0
        private var emptyStreak = 0
        private var probeIndex = 0
        private var lastProbedZone = -1

        var isProbing: Bool { lastProbedZone >= 0 }
        var isConfirming: Bool { lockedBox == nil && candidateZone >= 0 && candidateHits > 0 && candidateHits < Self.lockConfirmHits }
        var isLockedNonDefault: Bool { lockedBox != nil }
        var lockedRegion: CGRect? { lockedBox }

        func reset() {
            lockedBox = nil
            lockedZone = -1
            candidateZone = -1
            candidateHits = 0
            emptyStreak = 0
            probeIndex = 0
            lastProbedZone = -1
        }

        func nextScanBox(autoEnabled: Bool, userHasCustom: Bool, baseBox: CGRect) -> CGRect {
            lastProbedZone = -1
            if !autoEnabled || userHasCustom {
                return baseBox.isEmpty ? OcrRegion.defaultBottom : baseBox
            }
            if let locked = lockedBox {
                return locked
            }
            if candidateZone >= 0 && candidateHits > 0 && candidateHits < Self.lockConfirmHits {
                lastProbedZone = candidateZone
                return Self.probeZones[candidateZone]
            }
            if emptyStreak >= Self.probeAfterEmpty && ((emptyStreak - Self.probeAfterEmpty) % Self.probeInterval == 0) {
                let z = probeIndex % Self.probeZones.count
                probeIndex += 1
                lastProbedZone = z
                return Self.probeZones[z]
            }
            return baseBox.isEmpty ? OcrRegion.defaultBottom : baseBox
        }

        func onEmptyFrame() {
            emptyStreak += 1
            if lastProbedZone >= 0 && lastProbedZone == candidateZone {
                candidateHits = 0
                candidateZone = -1
            }
            if lockedBox != nil && emptyStreak >= Self.unlockAfterEmpty {
                lockedBox = nil
                lockedZone = -1
                emptyStreak = 0
            }
        }

        func onDialogueFound(scannedBox: CGRect, relTop: CGFloat, relBottom: CGFloat) {
            emptyStreak = 0
            if lastProbedZone >= 0 {
                if candidateZone == lastProbedZone {
                    candidateHits += 1
                } else {
                    candidateZone = lastProbedZone
                    candidateHits = 1
                }
                if candidateHits >= Self.lockConfirmHits {
                    let absTop = scannedBox.minY + clamp01(relTop) * scannedBox.height
                    let absBot = scannedBox.minY + clamp01(relBottom) * scannedBox.height
                    var padTop = max(0.02, absTop - 0.06)
                    var padBot = min(0.98, absBot + 0.06)
                    if padBot - padTop < 0.24 {
                        let mid = (padTop + padBot) * 0.5
                        padTop = max(0.02, mid - 0.13)
                        padBot = min(0.98, padTop + 0.26)
                    } else if padBot - padTop > 0.36 {
                        padTop = max(0.02, padBot - 0.36)
                    }
                    lockedBox = CGRect(x: defaultX, y: padTop, width: defaultWidth, height: max(0.10, padBot - padTop))
                    lockedZone = lastProbedZone
                    candidateZone = -1
                    candidateHits = 0
                }
            } else if lockedBox == nil {
                candidateZone = -1
                candidateHits = 0
            }
        }
    }

    // MARK: - Per-Game ROI Persistence

    static func normalizeGameId(_ gameId: String) -> String {
        let trimmed = gameId.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? "default" : trimmed
    }

    static func prefKey(forGame gameId: String) -> String {
        "hgh.scanArea.\(normalizeGameId(gameId))"
    }

    static func isAutoDetectEnabled(_ defaults: UserDefaults = .standard) -> Bool {
        defaults.object(forKey: prefAutoDetect) as? Bool ?? true
    }

    static func loadSaved(forGame gameId: String, defaults: UserDefaults = .standard) -> CGRect? {
        let id = normalizeGameId(gameId)
        if let rect = decodeRect(defaults.data(forKey: prefKey(forGame: id))) {
            return rect
        }
        if id == "default", let legacy = decodeRect(defaults.data(forKey: "hgh.scanArea")) {
            return legacy
        }
        return nil
    }

    static func save(_ rect: CGRect, forGame gameId: String, defaults: UserDefaults = .standard) {
        let clean = sanitize(rect)
        guard let data = try? JSONEncoder().encode(clean) else { return }
        let id = normalizeGameId(gameId)
        defaults.set(data, forKey: prefKey(forGame: id))
        if id == "default" {
            defaults.set(data, forKey: "hgh.scanArea")
        }
    }

    static func clear(forGame gameId: String, defaults: UserDefaults = .standard) {
        let id = normalizeGameId(gameId)
        defaults.removeObject(forKey: prefKey(forGame: id))
        if id == "default" {
            defaults.removeObject(forKey: "hgh.scanArea")
        }
    }

    private static func decodeRect(_ data: Data?) -> CGRect? {
        guard let data,
              let area = try? JSONDecoder().decode(CGRect.self, from: data),
              !area.isEmpty,
              area.width >= 0.05, area.height >= 0.05,
              area.minX >= -0.001, area.minY >= -0.001,
              area.maxX <= 1.001, area.maxY <= 1.001 else { return nil }
        return sanitize(area)
    }
}

// A single OCR translation may rotate keys/models only after explicit rejection.
// No replay after a timeout, an ambiguous server error or an unusable 2xx reply.
final class OCRRequestBudget {
    @TaskLocal static var current: OCRRequestBudget?
    private var sent = 0
    private var rejected = false
    func beforePost() throws {
        try Task.checkCancellation()
        guard sent < 2, sent == 0 || rejected else { throw URLError(.cancelled) }
        sent += 1
        rejected = false
    }
    func status(_ code: Int) {
        rejected = [401,403,404,429].contains(code)
    }
}

struct OCRWindow {
    private var deadlines: [String:TimeInterval] = [:]
    private var failures = 0
    private var pausedUntil: TimeInterval = 0
    mutating func success() { failures = 0; pausedUntil = 0 }
    mutating func failed(at now:TimeInterval) {
        failures += 1
        if failures >= 3 { pausedUntil = now + 8; failures = 0 }
    }
    static func normalized(_ text:String) -> String {
        text.lowercased().components(separatedBy:.whitespacesAndNewlines.union(
            CharacterSet(charactersIn:".,!?;:。，！？；：|…"))).joined()
    }
    mutating func reserve(_ key:String, at now:TimeInterval) -> Bool {
        if now < pausedUntil { return false }
        if let deadline = deadlines[key], now < deadline { return false }
        if deadlines.count >= 64, let first = deadlines.min(by: { $0.value < $1.value }) {
            deadlines.removeValue(forKey:first.key)
        }
        deadlines[key] = now + 20
        return true
    }
}
