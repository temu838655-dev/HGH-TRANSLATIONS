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
let misleading = response(#"{\"error\":{\"message\":\"Invalid API key while upstream service failed\"}}"#)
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
