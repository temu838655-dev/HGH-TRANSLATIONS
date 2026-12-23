import Foundation

/// Stored in a single Keychain item. Requests carry a snapshot of IDs, never
/// retry a key, and do not pick up new credentials added while in flight.
struct GeminiRotation: Codable, Equatable {
    static let limit = 8
    enum Failure: Error { case invalid, duplicate, full, storage, unavailable }
    struct Entry: Codable, Equatable, Identifiable {
        let id: UUID
        let secret: String
        var retryAt: Date?
        var revoked = false
    }
    struct Label: Identifiable {
        let id: UUID
        let title: String
        let current: Bool
        let revoked: Bool
        let retryAt: Date?
    }

    private(set) var entries: [Entry] = []
    private var preferred: UUID?
    private var serviceRetryAt: Date?

    static func restore(_ data: Data) throws -> Self {
        if let restored = try? JSONDecoder().decode(Self.self, from:data) { return restored }
        // Old versions saved one raw UTF-8 key. A corrupt JSON item must never
        // be treated as a credential or overwritten with an empty key list.
        guard data.first != 123, let value = String(data:data,encoding:.utf8) else { throw Failure.storage }
        var old = Self()
        try old.add(value)
        return old
    }

    mutating func add(_ value:String) throws {
        var secret = value.unicodeScalars.filter {
            $0.properties.generalCategory != .format && $0 != "\u{00A0}" && $0 != "\u{FEFF}"
        }.map(String.init).joined().trimmingCharacters(in:.whitespacesAndNewlines)
        func stripQuotes(_ text:String) -> String {
            var s = text
            while s.count >= 2, let a = s.first, let b = s.last,
                  (a == "\"" && b == "\"") || (a == "'" && b == "'") || (a == "`" && b == "`")
                    || (a == "\u{201C}" && b == "\u{201D}") || (a == "\u{2018}" && b == "\u{2019}") {
                s = String(s.dropFirst().dropLast()).trimmingCharacters(in:.whitespacesAndNewlines)
            }
            return s
        }
        secret = stripQuotes(secret)
        secret = secret.replacingOccurrences(
            of:"^(?:bearer\\s+|(?:gemini|openai)?[\\s_]*(?:api[\\s_]*key|khóa[\\s_]*api)\\s*[:=]\\s*)",
            with:"",
            options:[.regularExpression, .caseInsensitive]
        ).trimmingCharacters(in:.whitespacesAndNewlines)
        secret = stripQuotes(secret)
        guard (16...512).contains(secret.utf8.count),
              !secret.contains("://"),
              secret.utf8.allSatisfy({ (33...126).contains($0) }) else { throw Failure.invalid }
        guard !entries.contains(where:{ $0.secret == secret }) else { throw Failure.duplicate }
        guard entries.count < Self.limit else { throw Failure.full }
        let item = Entry(id:UUID(),secret:secret)
        entries.append(item)
        if preferred == nil { preferred = item.id }
    }

    mutating func remove(_ id:UUID) {
        entries.removeAll { $0.id == id }
        if preferred == id { preferred = nil }
    }

    mutating func markHealthy(_ id:UUID) {
        serviceRetryAt = nil
        if let idx = entries.firstIndex(where:{ $0.id == id }) {
            entries[idx].revoked = false
            entries[idx].retryAt = nil
        }
    }

    var ids: Set<UUID> { Set(entries.map(\.id)) }

    private func first(in permitted:Set<UUID>, now:Date) -> Entry? {
        guard (serviceRetryAt ?? .distantPast) <= now else { return nil }
        let start = entries.firstIndex { $0.id == preferred } ?? 0
        for offset in entries.indices {
            let item = entries[(start + offset) % entries.count]
            if permitted.contains(item.id), !item.revoked, (item.retryAt ?? .distantPast) <= now {
                return item
            }
        }
        return nil
    }

    mutating func choose(in permitted:Set<UUID>, now:Date = Date()) -> Entry? {
        guard let next = first(in:permitted, now:now) else { return nil }
        preferred = next.id
        return next
    }

    func labels(now:Date = Date()) -> [Label] {
        let active = first(in:ids,now:now)?.id
        return entries.enumerated().map { index,item in
            let until = max(item.retryAt ?? .distantPast, serviceRetryAt ?? .distantPast)
            return Label(id:item.id, title:"Khóa \(index + 1) · ••••\(item.secret.suffix(4))",
                         current:active == item.id, revoked:item.revoked, retryAt:until > now ? until : nil)
        }
    }

    private static func retryInterval(_ header:String?, details:[[String:Any]], now:Date) -> TimeInterval {
        var delays = [TimeInterval]()
        if let raw = header?.trimmingCharacters(in:.whitespacesAndNewlines) {
            if let seconds = TimeInterval(raw), seconds.isFinite, seconds >= 0 {
                delays.append(seconds)
            } else {
                let parser = DateFormatter()
                parser.locale = Locale(identifier:"en_US_POSIX")
                parser.timeZone = TimeZone(secondsFromGMT:0)
                parser.dateFormat = "EEE, dd MMM yyyy HH:mm:ss zzz"
                if let date = parser.date(from:raw) { delays.append(date.timeIntervalSince(now)) }
            }
        }
        for detail in details {
            if let raw = detail["retryDelay"] as? String, raw.hasSuffix("s"),
               let seconds = TimeInterval(String(raw.dropLast())), seconds.isFinite, seconds >= 0 {
                delays.append(seconds)
            }
        }
        return min(max(1,delays.max() ?? 8), Date.distantFuture.timeIntervalSince(now))
    }

    // Only quota errors and explicitly invalid API keys permit another attempt.
    // Authentication policies, model errors and transport failures stop immediately.
    mutating func failed(_ id:UUID, status:Int, retryAfter:String?, body:Data, now:Date = Date()) -> Bool {
        guard let index = entries.firstIndex(where:{ $0.id == id }) else { return false }
        let payload = (try? JSONSerialization.jsonObject(with:body)) as? [String:Any]
        let error = payload?["error"] as? [String:Any]
        let details = error?["details"] as? [[String:Any]] ?? []
        let reasons = Set(details.compactMap { $0["reason"] as? String })
        let message = (error?["message"] as? String ?? "").lowercased()
        if status == 429 {
            let until = now.addingTimeInterval(Self.retryInterval(retryAfter,details:details,now:now))
            if !reasons.isDisjoint(with:["GLOBAL_RATE_LIMIT_EXCEEDED","SERVICE_OVERLOADED","SERVICE_UNAVAILABLE","SERVICE_RATE_LIMIT_EXCEEDED"])
                || error?["status"] as? String == "UNAVAILABLE" || message.contains("overloaded") || message.contains("global rate limit") {
                serviceRetryAt = max(serviceRetryAt ?? .distantPast,until)
                return false
            }
            entries[index].retryAt = max(entries[index].retryAt ?? .distantPast,until)
        } else if [400,401,403].contains(status) && (
                  (status == 401 && error?["code"] as? String == "invalid_api_key") ||
                  !reasons.isDisjoint(with:["API_KEY_INVALID","API_KEY_EXPIRED","API_KEY_REVOKED"]) ||
                  ["api key not valid","invalid api key","api key expired","api key has been revoked"].contains(where:{ message.contains($0) })) {
            entries[index].revoked = true
        } else {
            return false
        }
        if preferred == id, let next = first(in:ids,now:now) { preferred = next.id }
        return true
    }
}
