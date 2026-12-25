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
    static let defaultBackendURL = "https://hgh-dataset-sync.temu838655.workers.dev"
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
