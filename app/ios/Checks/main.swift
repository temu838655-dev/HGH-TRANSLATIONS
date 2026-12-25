import Foundation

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

