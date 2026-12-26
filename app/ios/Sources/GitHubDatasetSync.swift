import Foundation
import Security

/// Safe GitHub dataset sync for iOS:
/// - Never hardcodes a GitHub token in the app bundle.
/// - Stores an optional user-supplied Fine-Grained Token in iOS Keychain OR uses an HTTPS Backend / GitHub App URL.
/// - Creates an isolated dataset/<slug>-<timestamp> branch, commits localization_vi.json + manifest.json,
///   and opens a Pull Request against main (merges with existing remote data unless overwrite was confirmed).
enum GitHubDatasetSync {
    static let repo = "temu838655-dev/HGH-TRANSLATIONS"
    static let baseBranch = "main"
    static let prefAutoSync = "hgh.githubDatasetAutoSync"
    static let prefBackendURL = "hgh.githubSyncEndpoint"
    static let defaultBackendURL = ""
    private static let apiBase = "https://api.github.com/repos/\(repo)"
    private static let rawBase = "https://raw.githubusercontent.com/\(repo)/\(baseBranch)/app/catalog/game_datasets/"

    struct SyncResult {
        let branch: String
        let prURL: String
        let totalEntries: Int
    }

    struct PullResult {
        let datasetTitle: String
        let addedCount: Int
        let remoteVersion: Int
    }

    private static var keyQuery: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: "vn.hgh.translation",
         kSecAttrAccount as String: "github.dataset.sync"]
    }

    static var isAutoSyncEnabled: Bool {
        UserDefaults.standard.object(forKey: prefAutoSync) as? Bool ?? true
    }

    static var backendURL: String {
        let custom = (UserDefaults.standard.string(forKey: prefBackendURL) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return custom.hasPrefix("https://") ? custom : defaultBackendURL
    }

    static var hasToken: Bool { !readToken().isEmpty }

    static var isConfigured: Bool {
        backendURL.hasPrefix("https://") || hasToken
    }

    static var statusLabel: String {
        if backendURL.hasPrefix("https://") { return "● Đã kết nối Cloud đồng bộ GitHub tự động" }
        if hasToken { return "● Đồng bộ bằng khóa GitHub cá nhân (iOS Keychain)" }
        return "○ Chưa kết nối Cloud · dữ liệu vẫn lưu & dùng ngay trên máy"
    }

    static func saveToken(_ raw: String) throws {
        let clean = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.count >= 16, clean.count <= 512, !clean.contains("://"),
              clean.unicodeScalars.allSatisfy({ $0.value >= 33 && $0.value <= 126 }) else {
            throw NSError(domain: "GitHubSync", code: 1,
                          userInfo: [NSLocalizedDescriptionKey: "Token cần 16–512 ký tự ASCII không chứa khoảng trắng."])
        }
        SecItemDelete(keyQuery as CFDictionary)
        var add = keyQuery
        add[kSecValueData as String] = Data(clean.utf8)
        add[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        let status = SecItemAdd(add as CFDictionary, nil)
        guard status == errSecSuccess else {
            throw NSError(domain: "GitHubSync", code: 2,
                          userInfo: [NSLocalizedDescriptionKey: "Không lưu được token vào iOS Keychain."])
        }
    }

    static func clearToken() {
        SecItemDelete(keyQuery as CFDictionary)
    }

    private static func readToken() -> String {
        var search = keyQuery
        search[kSecReturnData as String] = true
        var item: CFTypeRef?
        guard SecItemCopyMatching(search as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data,
              let token = String(data: data, encoding: .utf8) else { return "" }
        return token.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpShouldSetCookies = false
        return URLSession(configuration: config)
    }()

    static func testConnection() async throws -> String {
        if backendURL.hasPrefix("https://"), let url = URL(string: backendURL) {
            var req = URLRequest(url: url, timeoutInterval: 15)
            req.httpMethod = "GET"
            let (_, resp) = try await session.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            if (200..<405).contains(code) { return "✓ Kết nối được Backend (\(code))" }
            throw NSError(domain: "GitHubSync", code: code, userInfo: [NSLocalizedDescriptionKey: "Backend phản hồi HTTP \(code)"])
        }
        let token = readToken()
        guard !token.isEmpty else {
            throw NSError(domain: "GitHubSync", code: 3, userInfo: [NSLocalizedDescriptionKey: "Chưa lưu khóa GitHub hoặc URL Backend."])
        }
        let info = try await apiJSON(method: "GET", url: apiBase, token: token, body: nil)
        let perms = info["permissions"] as? [String: Any]
        let canPush = perms?["push"] as? Bool ?? false
        let name = info["full_name"] as? String ?? repo
        return canPush
            ? "✓ Khóa hợp lệ · có quyền tạo nhánh & PR trên \(name)"
            : "⚠ Đọc được \(name) nhưng khóa thiếu quyền Contents/Pull requests (Read & Write)"
    }

    static func syncToGitHub(gameId: String, gameTitle: String, entries: [String: String], overwrite: Bool) async throws -> SyncResult {
        let cleanId = gameId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanId.isEmpty, cleanId != "default" else {
            throw NSError(domain: "GitHubSync", code: 4, userInfo: [NSLocalizedDescriptionKey: "Hãy chọn một game cụ thể trước khi đồng bộ."])
        }
        guard !entries.isEmpty else {
            throw NSError(domain: "GitHubSync", code: 5, userInfo: [NSLocalizedDescriptionKey: "Game này chưa có dữ liệu đã nạp để đồng bộ."])
        }
        let slug = GameDictionary.shared.resolveSlug(gameId: cleanId, title: gameTitle)
        let cleanTitle = gameTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? slug : gameTitle.trimmingCharacters(in: .whitespacesAndNewlines)

        if backendURL.hasPrefix("https://") {
            let body: [String: Any] = [
                "repo": repo, "slug": slug, "gameId": cleanId,
                "title": cleanTitle, "overwrite": overwrite, "entries": entries
            ]
            let res = try await apiJSON(method: "POST", url: backendURL, token: nil, body: body)
            return SyncResult(
                branch: res["branch"] as? String ?? "dataset/\(slug)",
                prURL: (res["prUrl"] as? String) ?? (res["html_url"] as? String) ?? "https://github.com/\(repo)/pulls",
                totalEntries: res["count"] as? Int ?? entries.count
            )
        }

        let token = readToken()
        guard !token.isEmpty else {
            throw NSError(domain: "GitHubSync", code: 6, userInfo: [NSLocalizedDescriptionKey: "Chưa cấu hình khóa GitHub hoặc URL Backend."])
        }

        // 1. Latest main SHA
        let refObj = try await apiJSON(method: "GET", url: "\(apiBase)/git/ref/heads/\(baseBranch)", token: token, body: nil)
        guard let obj = refObj["object"] as? [String: Any], let baseSha = obj["sha"] as? String else {
            throw NSError(domain: "GitHubSync", code: 7, userInfo: [NSLocalizedDescriptionKey: "Không lấy được SHA nhánh main."])
        }

        // 2. Create dataset branch
        let df = DateFormatter()
        df.dateFormat = "yyyyMMdd-HHmmss"
        df.timeZone = TimeZone(secondsFromGMT: 0)
        let branch = "dataset/\(slug)-\(df.string(from: Date()))"
        _ = try await apiJSON(method: "POST", url: "\(apiBase)/git/refs", token: token,
                              body: ["ref": "refs/heads/\(branch)", "sha": baseSha])

        // 3. Merge with existing remote dataset unless overwrite confirmed
        let datasetPath = "app/catalog/game_datasets/\(slug)/localization_vi.json"
        var finalEntries = [String: String]()
        var existingSha: String?
        if let existing = try await apiJSONAllow404(url: "\(apiBase)/contents/\(datasetPath)?ref=\(branch)", token: token) {
            existingSha = existing["sha"] as? String
            if !overwrite, let content = existing["content"] as? String {
                let remoteRaw = decodeGitHubBase64(content)
                for (k, v) in GameDictionary.parseDataset(remoteRaw, fileName: "localization_vi.json").entries {
                    finalEntries[k] = v
                }
            }
        }
        for (k, v) in entries { finalEntries[k] = v }

        // 4. Commit localization_vi.json
        let payloadJSON = try GameDictionary.buildLocalizationPayload(slug: slug, title: cleanTitle, entries: finalEntries)
        var putDataset: [String: Any] = [
            "message": "dataset(\(slug)): cập nhật \(finalEntries.count) mục cho \(cleanTitle)",
            "content": Data(payloadJSON.utf8).base64EncodedString(),
            "branch": branch
        ]
        if let sha = existingSha { putDataset["sha"] = sha }
        _ = try await apiJSON(method: "PUT", url: "\(apiBase)/contents/\(datasetPath)", token: token, body: putDataset)

        // 5. Update & commit manifest.json
        let manifestPath = "app/catalog/game_datasets/manifest.json"
        let manifestObj = try await apiJSONAllow404(url: "\(apiBase)/contents/\(manifestPath)?ref=\(branch)", token: token)
        let manifestSha = manifestObj?["sha"] as? String
        let manifestRaw = (manifestObj?["content"] as? String).map(decodeGitHubBase64) ?? ""
        let updatedManifest = try GameDictionary.updateManifestJSON(manifestRaw, slug: slug, gameId: cleanId, gameTitle: cleanTitle, entryCount: finalEntries.count)
        var putManifest: [String: Any] = [
            "message": "dataset(\(slug)): cập nhật manifest.json (\(finalEntries.count) mục)",
            "content": Data(updatedManifest.utf8).base64EncodedString(),
            "branch": branch
        ]
        if let sha = manifestSha { putManifest["sha"] = sha }
        _ = try await apiJSON(method: "PUT", url: "\(apiBase)/contents/\(manifestPath)", token: token, body: putManifest)

        // 6. Open Pull Request into main
        let prBody = """
        Đồng bộ tự động từ ứng dụng HGH Translator (iOS).

        - **Game:** \(cleanTitle) (`\(cleanId)`)
        - **Slug:** `\(slug)`
        - **Tổng mục sau cập nhật:** \(finalEntries.count)
        - **Chế độ:** \(overwrite ? "Ghi đè (đã xác nhận)" : "Gộp an toàn với dataset cũ")
        - **Tệp cập nhật:** `\(datasetPath)`, `\(manifestPath)`
        """
        let pr = try await apiJSON(method: "POST", url: "\(apiBase)/pulls", token: token, body: [
            "title": "dataset(\(slug)): \(cleanTitle) (\(finalEntries.count) mục Việt hóa)",
            "head": branch,
            "base": baseBranch,
            "body": prBody
        ])
        let prURL = pr["html_url"] as? String ?? "https://github.com/\(repo)/pulls"
        return SyncResult(branch: branch, prURL: prURL, totalEntries: finalEntries.count)
    }

    static func pullLatestFromGitHub(gameId: String, gameTitle: String) async throws -> PullResult {
        let manifestText = try await getRawText(rawBase + "manifest.json")
        guard let data = manifestText.data(using: .utf8),
              let manifest = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let games = manifest["games"] as? [[String: Any]] else {
            throw NSError(domain: "GitHubSync", code: 8, userInfo: [NSLocalizedDescriptionKey: "Manifest trên GitHub không hợp lệ."])
        }
        let lowerId = GameDictionary.normalizeGameId(gameId).lowercased()
        let lowerTitle = gameTitle.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let matched = games.first { g in
            if let s = g["slug"] as? String, s.lowercased() == lowerId { return true }
            if let ids = g["ids"] as? [String], ids.contains(where: { $0.lowercased() == lowerId }) { return true }
            return false
        } ?? games.first { g in
            guard !lowerTitle.isEmpty else { return false }
            if let t = g["title"] as? String, !t.isEmpty, lowerTitle == t.lowercased() || lowerTitle.contains(t.lowercased()) { return true }
            if let aliases = g["aliases"] as? [String], aliases.contains(where: { !$0.isEmpty && lowerTitle.contains($0.lowercased()) }) { return true }
            return false
        }
        guard let found = matched, let relFile = found["file"] as? String, !relFile.isEmpty else {
            throw NSError(domain: "GitHubSync", code: 9,
                          userInfo: [NSLocalizedDescriptionKey: "Trên GitHub chưa có gói riêng cho «\(gameTitle)». Bạn có thể tự nhập file Việt hóa rồi đồng bộ lên!"])
        }
        let dsRaw = try await getRawText(rawBase + relFile)
        let parsed = GameDictionary.parseDataset(dsRaw, fileName: relFile)
        guard !parsed.entries.isEmpty else {
            throw NSError(domain: "GitHubSync", code: 10, userInfo: [NSLocalizedDescriptionKey: "Dataset trên GitHub chưa có cặp dịch có câu gốc."])
        }
        _ = try GameDictionary.shared.saveImported(game: gameId, entries: parsed.entries, overwrite: false)
        return PullResult(
            datasetTitle: found["title"] as? String ?? gameTitle,
            addedCount: parsed.entries.count,
            remoteVersion: (found["datasetVersion"] as? Int) ?? (manifest["datasetVersion"] as? Int) ?? 1
        )
    }

    private static func decodeGitHubBase64(_ raw: String) -> String {
        let stripped = raw.replacingOccurrences(of: "\n", with: "").replacingOccurrences(of: "\r", with: "").trimmingCharacters(in: .whitespaces)
        guard let data = Data(base64Encoded: stripped) else { return "" }
        return String(data: data, encoding: .utf8) ?? ""
    }

    private static func makeRequest(method: String, url: String, token: String?, body: [String: Any]?) throws -> URLRequest {
        guard let parsed = URL(string: url) else { throw URLError(.badURL) }
        var req = URLRequest(url: parsed, timeoutInterval: 25)
        req.httpMethod = method
        req.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        req.setValue("HGH-Translations-iOS", forHTTPHeaderField: "User-Agent")
        req.setValue("2022-11-28", forHTTPHeaderField: "X-GitHub-Api-Version")
        if let token, !token.isEmpty { req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        if let body {
            req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        return req
    }

    private static func getRawText(_ url: String) async throws -> String {
        let req = try makeRequest(method: "GET", url: url, token: nil, body: nil)
        let (data, resp) = try await session.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(code) else {
            throw NSError(domain: "GitHubSync", code: code, userInfo: [NSLocalizedDescriptionKey: "GitHub phản hồi HTTP \(code)"])
        }
        return String(data: data, encoding: .utf8) ?? ""
    }

    private static func apiJSONAllow404(url: String, token: String?) async throws -> [String: Any]? {
        let req = try makeRequest(method: "GET", url: url, token: token, body: nil)
        let (data, resp) = try await session.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if code == 404 { return nil }
        guard (200..<300).contains(code) else { throw shortError(code: code, data: data) }
        return (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
    }

    private static func apiJSON(method: String, url: String, token: String?, body: [String: Any]?) async throws -> [String: Any] {
        let req = try makeRequest(method: method, url: url, token: token, body: body)
        let (data, resp) = try await session.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(code) else { throw shortError(code: code, data: data) }
        if data.isEmpty { return [:] }
        return (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
    }

    private static func shortError(code: Int, data: Data) -> NSError {
        let msg: String
        if code == 401 { msg = "Khóa GitHub không hợp lệ hoặc đã hết hạn (HTTP 401)" }
        else if code == 403 { msg = "Khóa GitHub thiếu quyền Contents/Pull requests (HTTP 403)" }
        else if code == 404 { msg = "Không tìm thấy repo hoặc nhánh trên GitHub (HTTP 404)" }
        else if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                let m = obj["message"] as? String, !m.isEmpty { msg = "GitHub HTTP \(code): \(m)" }
        else { msg = "Lỗi GitHub HTTP \(code)" }
        return NSError(domain: "GitHubSync", code: code, userInfo: [NSLocalizedDescriptionKey: msg])
    }
}

import CryptoKit
import SQLite3

// Public assets contain only source/translation pairs. Publish the index last.
extension GitHubDatasetSync {
    private struct Part: Codable { let name:String; let bytes:Int }
    private static let limit = 256 << 20
    private static let publisher = URLSession(configuration:.ephemeral,delegate:NoRedirect(),delegateQueue:nil)
    private static let gate = PackGate()
    private actor PackGate {
        private var active = Set<String>()
        func enter(_ game:String) -> Bool { active.insert(game).inserted }
        func leave(_ game:String) { active.remove(game) }
    }
    static func schedule(_ game:String, title:String, publish:Bool = false) {
        guard isAutoSyncEnabled, !game.isEmpty, game != "default", !game.hasPrefix("custom-") else { return }
        let pending = "hgh.publish."+game
        let prefs = UserDefaults.standard
        if publish && hasToken { prefs.set(UUID().uuidString,forKey:pending) }
        Task.detached(priority:.utility) {
            guard await gate.enter(game) else { return }
            let request = prefs.string(forKey:pending)
            do {
                try await syncPack(game,title:title,upload:request != nil)
                if request == prefs.string(forKey:pending) { prefs.removeObject(forKey:pending) }
            } catch { IssueLog.record(.sync) }
            await gate.leave(game)
            if let next = prefs.string(forKey:pending), next != request { schedule(game,title:title) }
        }
    }
    private static func syncPack(_ game:String,title:String,upload:Bool) async throws {
        let dictionary = GameDictionary.shared
        let slug = dictionary.resolveSlug(gameId:game,title:title)
        guard slug.range(of:"^[a-zA-Z0-9_-]{1,100}$",options:.regularExpression) != nil else { throw URLError(.badURL) }
        let tag = "dict-"+slug
        let stamp = "hgh.checked."+tag
        let prefs = UserDefaults.standard
        let now = Date().timeIntervalSince1970
        if !upload && now-prefs.double(forKey:stamp)<21600 { return }
        let token = upload ? readToken() : ""
        var release = try await apiJSONAllow404(url:apiBase+"/releases/tags/"+tag,token:token)
        if !token.isEmpty && release == nil {
            release = try await apiJSON(method:"POST",url:apiBase+"/releases",token:token,
                body:["tag_name":tag,"target_commitish":"main","name":"Từ điển · "+slug,"prerelease":true,"make_latest":"false"])
        }
        let names = Set((release?["assets"] as? [[String:Any]] ?? []).compactMap { $0["name"] as? String })
        if !token.isEmpty,let id = release?["id"] as? Int {
            try await exportRows(game,release:id,token:token,existing:names)
        } else if !hasToken,let index = names.filter({ $0.range(of:"^pack-[0-9]{13}[.]json$",options:.regularExpression) != nil }).max() {
            let db = dictionary.importedDbURL(game:game).deletingLastPathComponent().appendingPathComponent("community.db")
            if !FileManager.default.fileExists(atPath:db.path) || prefs.string(forKey:"pack."+tag) != index {
                let base = "https://github.com/"+repo+"/releases/download/"+tag+"/"
                let bytes = try await getRawText(base+index)
                guard bytes.utf8.count<262144 else { throw URLError(.badServerResponse) }
                let parts = try JSONDecoder().decode([Part].self,from:Data(bytes.utf8))
                guard (1...900).contains(parts.count) else { throw URLError(.badServerResponse) }
                for (n,part) in parts.enumerated() {
                    let step = "part."+tag+".\(n)"
                    if FileManager.default.fileExists(atPath:db.path) && prefs.string(forKey:step)==part.name { continue }
                    guard isAutoSyncEnabled, (2...limit).contains(part.bytes),
                          part.name.range(of:"^[a-f0-9]{64}[.]json$",options:.regularExpression) != nil,
                          let url = URL(string:base+part.name) else { throw URLError(.badURL) }
                    let disk = try FileManager.default.temporaryDirectory.resourceValues(forKeys:[.volumeAvailableCapacityKey])
                    guard (disk.volumeAvailableCapacity ?? 0) > part.bytes*4+(512<<20) else { throw URLError(.cannotCreateFile) }
                    var request = URLRequest(url:url)
                    request.allowsCellularAccess = false
                    request.allowsExpensiveNetworkAccess = false
                    let (tmp,response) = try await session.download(for:request)
                    defer { try? FileManager.default.removeItem(at:tmp) }
                    guard (response as? HTTPURLResponse)?.statusCode == 200,
                          try tmp.resourceValues(forKeys:[.fileSizeKey]).fileSize == part.bytes,
                          try checksum(tmp)==part.name else { throw URLError(.badServerResponse) }
                    _ = try LargeDatasetStore.importFile(sourceURL:tmp,dbURL:db,overwrite:false)
                    prefs.set(part.name,forKey:step)
                }
                prefs.set(index,forKey:"pack."+tag)
            }
        }
        prefs.set(now,forKey:stamp)
    }
    private static func checksum(_ url:URL) throws -> String {
        let input = try FileHandle(forReadingFrom:url)
        defer { try? input.close() }
        var hash = SHA256()
        while let chunk = try input.read(upToCount:131072), !chunk.isEmpty { hash.update(data:chunk) }
        return hash.finalize().map { String(format:"%02x",$0) }.joined()+".json"
    }
    private static func exportRows(_ game:String,release:Int,token:String,existing:Set<String>) async throws {
        let dictionary = GameDictionary.shared
        let path = dictionary.importedDbURL(game:game).path
        let tmp = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at:tmp) }
        var parts = [Part]()
        var db:OpaquePointer?
        var stmt:OpaquePointer?
        defer { sqlite3_finalize(stmt); sqlite3_close_v2(db) }
        if FileManager.default.fileExists(atPath:path) {
            guard sqlite3_open_v2(path,&db,SQLITE_OPEN_READONLY,nil)==SQLITE_OK,
                  sqlite3_prepare_v2(db,"SELECT src,tgt FROM entries ORDER BY rowid",-1,&stmt,nil)==SQLITE_OK else { throw URLError(.cannotOpenFile) }
        }
        var extra = dictionary.readImported(game:game).sorted { $0.key<$1.key }.makeIterator()
        var reading = stmt != nil
        func next() throws -> [String]? {
            if reading {
                let code = sqlite3_step(stmt)
                if code == SQLITE_ROW,let a=sqlite3_column_text(stmt,0),let b=sqlite3_column_text(stmt,1) {
                    return [String(cString:a),String(cString:b)]
                }
                guard code == SQLITE_DONE else { throw URLError(.cannotDecodeContentData) }
                reading = false
            }
            if let pair = extra.next() { return [pair.key,pair.value] }
            return nil
        }
        func send(_ name:String) async throws {
            guard isAutoSyncEnabled && hasToken else { throw URLError(.cancelled) }
            let endpoint="https://uploads.github.com/repos/"+repo+"/releases/\(release)/assets?name="+name
            var req = try makeRequest(method:"POST",url:endpoint,token:token,body:nil)
            req.setValue("application/json",forHTTPHeaderField:"Content-Type")
            req.timeoutInterval=180
            req.allowsCellularAccess=false
            req.allowsExpensiveNetworkAccess=false
            let (_,response)=try await publisher.upload(for:req,fromFile:tmp)
            guard (response as? HTTPURLResponse)?.statusCode == 201 else { throw URLError(.badServerResponse) }
        }
        let encoder = JSONEncoder()
        var row = try next()
        while row != nil {
            guard parts.count<900 else { throw URLError(.dataLengthExceedsMaximum) }
            try Data([91]).write(to:tmp)
            let file = try FileHandle(forWritingTo:tmp)
            try file.seekToEnd()
            var size=1
            var buffer=Data()
            while let pair=row {
                let data=try autoreleasepool { try encoder.encode(pair) }
                guard data.count<=1048576, !pair.contains(where:{ value in
                    ["github_pat_","ghp_","sk-proj-","AIzaSy","gsk_","Bearer "].contains(where:{value.contains($0)})
                }) else { throw URLError(.cannotDecodeContentData) }
                if size+data.count+2>limit { break }
                if size>1 { buffer.append(44);size+=1 }
                buffer.append(data);size+=data.count
                if buffer.count>=131072 { try file.write(contentsOf:buffer);buffer.removeAll(keepingCapacity:true) }
                row=try next()
            }
            buffer.append(93)
            try file.write(contentsOf:buffer)
            try file.close()
            let name=try checksum(tmp)
            if !existing.contains(name) { try await send(name) }
            parts.append(Part(name:name,bytes:size+1))
        }
        guard !parts.isEmpty else { throw URLError(.zeroByteResource) }
        try encoder.encode(parts).write(to:tmp)
        try await send("pack-\(Int64(Date().timeIntervalSince1970*1000)).json")
    }
}
