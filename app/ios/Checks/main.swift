import Foundation
import CoreGraphics

// Local-only checks. Dummy keys, simulated HTTP errors, deterministic clock.
let now = Date(timeIntervalSince1970: 1_700_000_000)
let legacy = "test_legacy_secret_012345"
var keys = try GeminiRotation.restore(Data(legacy.utf8))
precondition(keys.entries.count == 1 && keys.entries[0].secret == legacy)
try keys.add("test_second_secret_012345")
try keys.add("test_third_secret_012345")
do {
    try keys.add(legacy)
    fatalError("Duplicate accepted")
} catch GeminiRotation.Failure.duplicate {}
let ids = keys.entries.map(\.id)
let all = keys.ids
func choose(_ when: Date) -> UUID? { keys.choose(in:all,now:when)?.id }
func response(_ text:String) -> Data { Data(text.utf8) }
precondition(choose(now) == ids[0])
let throttle = response(#"{"error":{"details":[{"retryDelay":"35.5s"}]}}"#)
precondition(keys.failed(ids[0],status:429,retryAfter:"10",body:throttle,now:now))
precondition(choose(now) == ids[1])
precondition(keys.labels(now:now)[0].retryAt == now.addingTimeInterval(35.5))
precondition(!keys.labels(now:now)[0].title.contains(legacy))
let saved = try JSONEncoder().encode(keys)
keys = try GeminiRotation.restore(saved)
precondition(choose(now) == ids[1])
// A later quota error on slot 2 advances to slot 3 even if slot 1 has recovered.
let later = now.addingTimeInterval(40)
precondition(keys.failed(ids[1],status:429,retryAfter:"120",body:Data(),now:later))
precondition(choose(later) == ids[2])
precondition(keys.failed(ids[2],status:429,retryAfter:nil,body:Data(),now:later))
precondition(choose(later) == ids[0])
precondition(keys.failed(ids[0],status:429,retryAfter:"60",body:Data(),now:later))
precondition(choose(later) == nil)
let ready = later.addingTimeInterval(61)
precondition(choose(ready) == ids[0])
for code in [400,401,403,404,500,503] {
    precondition(!keys.failed(ids[0],status:code,retryAfter:nil,body:Data(),now:ready))
    precondition(choose(ready) == ids[0])
}
// A server or transport failure mentioning an invalid key must not revoke it.
let misleading = response(#"{"error":{"message":"Invalid API key while upstream service failed"}}"#)
precondition(!keys.failed(ids[0],status:500,retryAfter:nil,body:misleading,now:ready))
precondition(!keys.labels(now:ready)[0].revoked)
let invalid = response(#"{"error":{"details":[{"reason":"API_KEY_INVALID"}]}}"#)
precondition(keys.failed(ids[0],status:400,retryAfter:nil,body:invalid,now:ready))
precondition(choose(ready) == ids[2])
let unavailable = response(#"{"error":{"details":[{"reason":"GLOBAL_RATE_LIMIT_EXCEEDED"}]}}"#)
precondition(!keys.failed(ids[2],status:429,retryAfter:"300",body:unavailable,now:ready))
precondition(choose(ready.addingTimeInterval(180)) == nil)
precondition(choose(ready.addingTimeInterval(310)) == ids[2])
keys.remove(ids[2])
precondition(!keys.failed(ids[2],status:429,retryAfter:"30",body:Data(),now:ready))
precondition(choose(ready.addingTimeInterval(310)) == ids[1])
keys.remove(ids[1])
keys.remove(ids[0])
precondition(choose(ready.addingTimeInterval(310)) == nil)
print("Gemini rotation, migration, provider errors, cooldowns and removal passed")

var openAIKeys = GeminiRotation()
try openAIKeys.add("unit_test_credential_a")
try openAIKeys.add("unit_test_credential_b")
let firstID = openAIKeys.entries[0].id
let invalidKey = response(#"{"error":{"code":"invalid_api_key"}}"#)
precondition(!openAIKeys.failed(firstID,status:500,retryAfter:nil,body:invalidKey,now:now))
precondition(openAIKeys.failed(firstID,status:401,retryAfter:nil,body:invalidKey,now:now))
let candidates = openAIKeys.ids
let nextID = openAIKeys.choose(in:candidates,now:now)?.id
precondition(nextID == openAIKeys.entries[1].id)
let content = [["type":"output_text","text":"Đợi đã!"]]
let message: [String:Any] = ["type":"message","role":"assistant","content":content]
let complete = try OpenAIResponse.translation(["status":"completed","output":[message]])
precondition(complete == "Đợi đã!")
precondition((try? OpenAIResponse.translation(["status":"incomplete","output":[message]])) == nil)
let refusal: [String:Any] = ["type":"message","role":"assistant","content":[["type":"refusal"]]]
precondition((try? OpenAIResponse.translation(["status":"completed","output":[refusal]])) == nil)
print("OpenAI key isolation, rotation and response parsing passed")

let renderer = "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n"
precondition(TVDiscovery.renderer("HTTP/1.1 200 OK\r\n"+renderer+"\r\n") == "UPnP")
precondition(TVDiscovery.renderer("HTTP/1.1 200 OK\r\n\r\n"+renderer) == nil)
precondition(TVDiscovery.renderer("HTTP/1.1 403 Forbidden\r\n"+renderer) == nil)
precondition(TVDiscovery.renderer("HTTP/1.1 200 OK\r\nST: ssdp:all\r\n") == nil)
print("SSDP renderer header checks passed")

let matcher = GameDictionary.Matcher()
matcher.add(source: "Continue", translation: "Tiếp tục (chung)", layer: 3)
matcher.add(source: "Continue", translation: "Tiếp tục (game)", layer: 1)
matcher.add(source: "Press X to Continue", translation: "Nhấn X để tiếp tục", layer: 1)
matcher.add(source: "Equipment", translation: "Trang bị", layer: 1)
matcher.add(source: "Level 2", translation: "Cấp 2", layer: 1)
matcher.add(source: "Boy!", translation: "Con trai!", layer: 1)
matcher.add(source: "New Game", translation: "Trò chơi mới", layer: 3)
matcher.add(source: "Settings", translation: "Cài đặt", layer: 3)

let exactHit = matcher.resolve("Continue")
precondition(exactHit.fullHit && exactHit.text == "Tiếp tục (game)")
let fuzzyHit = matcher.resolve("Press X to Continve")
precondition(fuzzyHit.fullHit && fuzzyHit.text == "Nhấn X để tiếp tục")
let fuzzyWord = matcher.resolve("Equiprnent")
precondition(fuzzyWord.fullHit && fuzzyWord.text == "Trang bị")
precondition(!matcher.resolve("Level 3").fullHit)
let spkHit = matcher.resolve("Kratos: Boy!")
precondition(spkHit.fullHit && spkHit.text == "Kratos: Con trai!")
let partialHit = matcher.resolve("Continue\nValkyrie Trial\nSettings")
precondition(!partialHit.fullHit && partialHit.partialHit && partialHit.missingTextForAI == "Valkyrie Trial")
precondition(partialHit.mergeAILines("Thử thách Valkyrie") == "Tiếp tục (game)\nThử thách Valkyrie\nCài đặt")
let jsonPack = #"[{"source":"The Shed","vi":"Nhà kho"},{"vi":"Chưa có tiếng Anh"}]"#
let parsedPack = GameDictionary.parseDataset(jsonPack, fileName: "localization_vi.json")
precondition(parsedPack.entries["The Shed"] == "Nhà kho" && parsedPack.skippedNoSource == 1)
precondition(GameDictionary.slugifyTitle("God of War Ragnarök", fallbackId: "gow-ragnarok") == "god_of_war_ragnarok")
let updatedManifest = try GameDictionary.updateManifestJSON("{\"version\":1,\"games\":[]}", slug: "it_takes_two", gameId: "ps5-090ee581947486af", gameTitle: "It Takes Two", entryCount: 8491)
precondition(updatedManifest.contains("\"it_takes_two\"") && updatedManifest.contains("8491"))
print("GameDictionary exact/fuzzy matching, parser and manifest checks passed")

// OcrRegion default 90% x 30% centered with 5% bottom margin (X=5%, Y=65%)
let defBox = OcrRegion.defaultBottom
precondition(abs(defBox.minX - 0.05) < 0.0001 && abs(defBox.minY - 0.65) < 0.0001)
precondition(abs(defBox.width - 0.90) < 0.0001 && abs(defBox.height - 0.30) < 0.0001)
precondition(abs(1.0 - defBox.maxY - 0.05) < 0.0001)
let px720 = OcrRegion.pixelRect(for: defBox, frameWidth: 1280, frameHeight: 720)
precondition(px720 == CGRect(x: 64, y: 468, width: 1152, height: 216))
let px1080 = OcrRegion.pixelRect(for: defBox, frameWidth: 1920, frameHeight: 1080)
precondition(px1080 == CGRect(x: 96, y: 702, width: 1728, height: 324))
let px4k = OcrRegion.pixelRect(for: defBox, frameWidth: 3840, frameHeight: 2160)
precondition(px4k == CGRect(x: 192, y: 1404, width: 3456, height: 648))

// Letterbox, pillarbox, and dark-scene safeguard
let lb = OcrRegion.detectContentBounds(width: 1920, height: 1080) { _, y in (y < 140 || y >= 940) ? 2 : 120 }
precondition(lb.minY >= 0.11 && lb.minY <= 0.15 && lb.maxY >= 0.85 && lb.maxY <= 0.89)
let mappedLb = OcrRegion.pixelRect(for: defBox, frameWidth: 1920, frameHeight: 1080, contentBounds: lb)
precondition(mappedLb.maxY <= 940 && mappedLb.minY >= 600)
let pb = OcrRegion.detectContentBounds(width: 1920, height: 1080) { x, _ in (x < 240 || x >= 1680) ? 3 : 110 }
precondition(pb.minX >= 0.11 && pb.minX <= 0.14 && pb.maxX >= 0.86 && pb.maxX <= 0.89)
let dark = OcrRegion.detectContentBounds(width: 1920, height: 1080) { _, _ in 8 }
precondition(dark == OcrRegion.fullFrame)

// AutoTracker: prolonged silence, 2-hit mid-dialogue confirmation, user-custom non-override, unlock
let tracker = OcrRegion.AutoTracker()
for _ in 0..<30 {
    _ = tracker.nextScanBox(autoEnabled: true, userHasCustom: false, baseBox: defBox)
    tracker.onEmptyFrame()
}
precondition(!tracker.isLockedNonDefault)
tracker.reset()
for _ in 0..<OcrRegion.AutoTracker.probeAfterEmpty {
    _ = tracker.nextScanBox(autoEnabled: true, userHasCustom: false, baseBox: defBox)
    tracker.onEmptyFrame()
}
let p1 = tracker.nextScanBox(autoEnabled: true, userHasCustom: false, baseBox: defBox)
precondition(tracker.isProbing && abs(p1.minY - 0.36) < 0.001)
tracker.onDialogueFound(scannedBox: p1, relTop: 0.35, relBottom: 0.65)
precondition(!tracker.isLockedNonDefault && tracker.isConfirming)
let p2 = tracker.nextScanBox(autoEnabled: true, userHasCustom: false, baseBox: defBox)
precondition(abs(p2.minY - p1.minY) < 0.001)
tracker.onDialogueFound(scannedBox: p2, relTop: 0.35, relBottom: 0.65)
precondition(tracker.isLockedNonDefault)
let userBox = CGRect(x: 0.10, y: 0.10, width: 0.80, height: 0.20)
precondition(tracker.nextScanBox(autoEnabled: true, userHasCustom: true, baseBox: userBox) == userBox)
for _ in 0..<OcrRegion.AutoTracker.unlockAfterEmpty {
    _ = tracker.nextScanBox(autoEnabled: true, userHasCustom: false, baseBox: defBox)
    tracker.onEmptyFrame()
}
precondition(!tracker.isLockedNonDefault)

// HUD noise filter vs 2-line / left-offset / numbered-choice dialogue
precondition(OcrRegion.filterHudLines("HP 100/100").isEmpty)
precondition(OcrRegion.filterHudLines("$1,250").isEmpty)
precondition(OcrRegion.filterHudLines("30 / 120").isEmpty)
precondition(OcrRegion.filterHudLines("N NE E").isEmpty)
precondition(OcrRegion.filterHudLines("Press X to Jump").isEmpty)
let filtered = OcrRegion.extractDialogue(blocks: [
    OcrRegion.DetectedBlock(text: "HP 100/100", rect: CGRect(x: 0.02, y: 0.05, width: 0.15, height: 0.10)),
    OcrRegion.DetectedBlock(text: "Quest", rect: CGRect(x: 0.02, y: 0.04, width: 0.12, height: 0.10)),
    OcrRegion.DetectedBlock(text: "Arthur: Stay close to the ridge.", rect: CGRect(x: 0.06, y: 0.45, width: 0.45, height: 0.18)),
    OcrRegion.DetectedBlock(text: "Storm is rolling in fast.", rect: CGRect(x: 0.20, y: 0.68, width: 0.55, height: 0.18))
], probeMode: true)
precondition(filtered.text == "Arthur: Stay close to the ridge.\nStorm is rolling in fast.")
let choices = OcrRegion.extractDialogue(blocks: [
    OcrRegion.DetectedBlock(text: "1. Tell the truth.", rect: CGRect(x: 0.10, y: 0.25, width: 0.45, height: 0.15)),
    OcrRegion.DetectedBlock(text: "2. Stay silent.", rect: CGRect(x: 0.10, y: 0.50, width: 0.40, height: 0.15))
], probeMode: false)
precondition(choices.text == "1. Tell the truth.\n2. Stay silent.")

// Per-game ROI isolation in UserDefaults
let suite = "vn.hgh.ocrtest.\(UUID().uuidString)"
let ud = UserDefaults(suiteName: suite)!
let customGameRect = CGRect(x: 0.08, y: 0.52, width: 0.84, height: 0.34)
OcrRegion.save(customGameRect, forGame: "elden-ring", defaults: ud)
let loadedElden = OcrRegion.loadSaved(forGame: "elden-ring", defaults: ud)
precondition(loadedElden != nil)
precondition(abs(loadedElden!.minX - customGameRect.minX) < 0.0001 && abs(loadedElden!.minY - customGameRect.minY) < 0.0001)
precondition(abs(loadedElden!.width - customGameRect.width) < 0.0001 && abs(loadedElden!.height - customGameRect.height) < 0.0001)
precondition(OcrRegion.loadSaved(forGame: "gow-ragnarok", defaults: ud) == nil)
OcrRegion.clear(forGame: "elden-ring", defaults: ud)
precondition(OcrRegion.loadSaved(forGame: "elden-ring", defaults: ud) == nil)
ud.removePersistentDomain(forName: suite)
print("OcrRegion 90x30 geometry, letterbox, AutoTracker, HUD filter and per-game ROI checks passed")

// LargeDatasetStore 1 TB streaming JSON + indexed OCR SQLite3 check
precondition(GameDictionary.maxImportBytes == 1024 * 1024 * 1024 * 1024)
let tmpDir = FileManager.default.temporaryDirectory.appendingPathComponent("hgh-large-\(UUID().uuidString)")
try FileManager.default.createDirectory(at: tmpDir, withIntermediateDirectories: true)
defer { try? FileManager.default.removeItem(at: tmpDir) }
let sampleJson = tmpDir.appendingPathComponent("big.json")
let sampleDb = tmpDir.appendingPathComponent("imported.db")
let payload = #"{"game":"gta6","entries":{"Stay close to the ridge!":"Đi sát theo sườn núi!","Watch out!":"Cẩn thận!"}}"#
try payload.data(using: .utf8)!.write(to: sampleJson)
let st = try LargeDatasetStore.importFile(sourceURL: sampleJson, dbURL: sampleDb, overwrite: true)
precondition(st.importedCount == 2 && st.totalInDb == 2)
precondition(LargeDatasetStore.count(dbURL: sampleDb) == 2)
precondition(LargeDatasetStore.lookupNormalized(dbURL: sampleDb, normKey: GameDictionary.compactKey("Stay close to the ridge!")) == "Đi sát theo sườn núi!")
// OCR typo tolerance via indexed (pfx, len) lookup (no table scan!)
precondition(LargeDatasetStore.lookupNormalized(dbURL: sampleDb, normKey: GameDictionary.compactKey("Stay close to the r1dge!")) == "Đi sát theo sườn núi!")
LargeDatasetStore.delete(dbURL: sampleDb)
precondition(LargeDatasetStore.count(dbURL: sampleDb) == 0)
print("Streaming JSON + indexed OCR SQLite3 checks passed")


let pad = String(repeating:" ",count:1800)
let fixture = (0...10000).map { "[\"Line \($0)\",\"Test \($0)\"]" + pad }.joined(separator:",")
let largeInput = Data(("[" + fixture + "]").utf8)
precondition(largeInput.count > GameDictionary.streamingThresholdBytes)
try largeInput.write(to:sampleJson)
let largeStats = try LargeDatasetStore.importFile(sourceURL:sampleJson,dbURL:sampleDb,overwrite:true)
precondition(largeStats.totalInDb == 10001 && largeStats.bytesRead == largeInput.count)
precondition(LargeDatasetStore.lookupNormalized(dbURL:sampleDb,normKey:GameDictionary.compactKey("Line 10000")) == "Test 10000")
LargeDatasetStore.delete(dbURL:sampleDb)
print("SQLite roundtrip passed for 10001 entries over 16 MiB")

precondition(OcrRegion.filterHudLines("1. Go home\nTalk\n3. Run away") == "1. Go home\n2. Talk\n3. Run away")
precondition(LargeDatasetStore.ocrSimilarity("boardplatform12","boardplatform13") == 0)

// OCR sends are bounded even if every provider/key is configured.
for code in [0,200,400,401,403,404,429,500,503] {
    let budget = OCRRequestBudget()
    var sent = 0
    for _ in 0..<24 {
        do { try budget.beforePost() } catch { continue }
        sent += 1
        if code != 0 { budget.status(code) }
    }
    precondition(sent == ([401,403,404,429].contains(code) ? 2 : 1))
}
var ocrWindow = OCRWindow()
var framesSent = 0
for index in 0..<100 {
    let text = index % 2 == 0 ? "Open gate 1!" : "OPEN GATE 1"
    if ocrWindow.reserve(OCRWindow.normalized(text),at:Double(index)/10) { framesSent += 1 }
}
precondition(framesSent == 1)
precondition(ocrWindow.reserve(OCRWindow.normalized("Open gate 2"),at:10))
precondition(ocrWindow.reserve(OCRWindow.normalized("Open gate 1"),at:20))
for i in 0..<3 { ocrWindow.failed(at:Double(21+i)) }
precondition(!ocrWindow.reserve("next",at:30))
precondition(ocrWindow.reserve("next",at:31))
