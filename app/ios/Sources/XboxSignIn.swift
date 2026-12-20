import SwiftUI
import Security

/// Microsoft public-client device authorization. The WebView never receives these values.
@MainActor final class XboxSignIn: ObservableObject {
    static let registeredID = UUID(uuidString: Bundle.main.object(forInfoDictionaryKey: "XboxClientID") as? String ?? "")
    @Published private(set) var code = ""
    @Published private(set) var note = ""
    @Published private(set) var busy = false
    @Published private(set) var saved = false
    private var operation: Task<Void, Never>?
    private let scope = "XboxLive.signin offline_access"

    @Published var publicID = UserDefaults.standard.string(forKey:"hgh.xbox.publicID") ?? "" {
        didSet { if oldValue != publicID { checkSaved() } }
    }
    @Published private(set) var ready = false
    private(set) var access = ""
    private var refresh = ""
    private var clientID: String? {
        (Self.registeredID ?? UUID(uuidString:publicID.trimmingCharacters(in:.whitespacesAndNewlines)))?.uuidString
    }
    func clearSession() {
        ready = false
        access = ""
        refresh = ""
    }

    // This grant is restricted to registered clients with Xbox console transfer consent.
    func transfer() async throws -> String {
        guard ready, let id = clientID, !refresh.isEmpty else { throw URLError(.userAuthenticationRequired) }
        let session = URLSession(configuration:.ephemeral,delegate:NoRedirect(),delegateQueue:nil)
        defer { session.invalidateAndCancel() }
        let grant = try await post("transfer", ["client_id":id, "grant_type":"refresh_token",
            "refresh_token":refresh, "scope":"service::http://Passport.NET/purpose::PURPOSE_XBOX_CLOUD_CONSOLE_TRANSFER_TOKEN"],via:session)
        guard ready, clientID == id, grant.error == nil, let value = grant.access_token,
              !value.isEmpty else { throw URLError(.userAuthenticationRequired) }
        if let rotated = grant.refresh_token, !rotated.isEmpty {
            refresh = rotated
            saved = store(rotated,id:id)
        }
        return value
    }
    private func key(_ id: String) -> [String:Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: "vn.hgh.xbox.microsoft",
         kSecAttrAccount as String: id]
    }
    private func read(_ id: String) -> String? {
        var query = key(id)
        query[kSecReturnData as String] = true
        var value: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &value) == errSecSuccess,
              let data = value as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }
    private func store(_ token: String, id: String) -> Bool {
        let query = key(id)
        let fields: [String:Any] = [kSecValueData as String: Data(token.utf8),
                                    kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly]
        let status = SecItemUpdate(query as CFDictionary, fields as CFDictionary)
        if status != errSecItemNotFound { return status == errSecSuccess }
        return SecItemAdd(query.merging(fields) { _, value in value } as CFDictionary, nil) == errSecSuccess
    }
    func checkSaved() {
        saved = clientID.flatMap { read($0) } != nil
        note = ""
    }
    func cancel() {
        operation?.cancel()
        operation = nil
        busy = false
        code = ""
        note = ""
    }
    func logout() {
        clearSession()
        cancel()
        guard let id = clientID else { return }
        let status = SecItemDelete(key(id) as CFDictionary)
        saved = status != errSecSuccess && status != errSecItemNotFound
        note = saved ? "Không thể xóa phiên trong Keychain." : "Đã đăng xuất trên thiết bị này."
    }

    private struct Reply: Decodable {
        let user_code, device_code, access_token, refresh_token, error: String?
        let expires_in, interval: Int?
    }
    private func post(_ path: String, _ fields: [String:String], via session: URLSession) async throws -> Reply {
        let root = "https://login.microsoftonline.com/consumers/oauth2/v2.0/"
        guard let url = URL(string: path == "transfer" ? "https://login.live.com/oauth20_token.srf" : root + path) else { throw URLError(.badURL) }
        let safe = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "-._~"))
        let body = fields.map { key, value in
            key + "=" + (value.addingPercentEncoding(withAllowedCharacters: safe) ?? "")
        }.joined(separator: "&")
        var request = URLRequest(url: url, timeoutInterval: 15)
        request.httpMethod = "POST"
        request.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        request.httpBody = Data(body.utf8)
        let (data,response) = try await session.data(for: request)
        try Task.checkCancellation()
        guard let http = response as? HTTPURLResponse, [200,400,401].contains(http.statusCode),
              data.count <= 128_000 else { throw URLError(.badServerResponse) }
        let reply = try JSONDecoder().decode(Reply.self, from: data)
        guard http.statusCode == 200 || reply.error != nil else { throw URLError(.badServerResponse) }
        return reply
    }
    private func finish(_ reply: Reply, id: String, existing: String? = nil) {
        if let reason = reply.error {
            switch reason {
            case "authorization_declined", "access_denied": note = "Bạn đã từ chối đăng nhập."
            case "expired_token", "code_expired": note = "Mã đã hết hạn. Hãy lấy mã mới."
            case "invalid_grant" where existing != nil:
                logout()
                note = "Phiên đã hết hạn. Hãy đăng nhập lại."
            default: note = "Microsoft chưa cấp quyền. Kiểm tra đăng ký ứng dụng và quyền Xbox."
            }
            return
        }
        guard reply.access_token?.isEmpty == false else {
            note = "Microsoft chưa xác nhận đăng nhập."
            return
        }
        guard let refresh = reply.refresh_token ?? existing, !refresh.isEmpty else {
            note = "Thiếu quyền offline_access. Hãy kiểm tra cấp quyền Microsoft."
            return
        }
        access = reply.access_token ?? ""
        self.refresh = refresh
        ready = true
        if store(refresh, id: id) {
            saved = true
            note = "Đăng nhập Microsoft thành công."
        } else {
            note = "Microsoft đã xác nhận nhưng không thể lưu phiên trên máy."
        }
    }
    func start() {
        guard !busy else { return }
        guard let id = clientID else {
            note = "Nhập Application ID công khai hợp lệ hoặc mở Xbox Remote Play bên dưới."
            return
        }
        if Self.registeredID == nil { UserDefaults.standard.set(id,forKey:"hgh.xbox.publicID") }
        busy = true
        note = "Đang liên hệ Microsoft…"
        operation = Task {
            let session = URLSession(configuration: .ephemeral, delegate: NoRedirect(), delegateQueue: nil)
            defer {
                session.invalidateAndCancel()
                if !Task.isCancelled { busy = false; code = ""; operation = nil }
            }
            do {
                if let refresh = read(id) {
                    let response = try await post("token", ["client_id":id, "grant_type":"refresh_token",
                        "refresh_token":refresh, "scope":scope], via:session)
                    try Task.checkCancellation()
                    finish(response, id:id, existing:refresh)
                    return
                }
                let start = try await post("devicecode", ["client_id":id, "scope":scope], via:session)
                try Task.checkCancellation()
                guard start.error == nil, let user = start.user_code, !user.isEmpty,
                      let device = start.device_code, !device.isEmpty, let lifetime = start.expires_in,
                      lifetime > 0 else { finish(start, id:id); return }
                let expiry = Date().addingTimeInterval(TimeInterval(min(1800, lifetime)))
                var delay = max(5, min(1800, start.interval ?? 5))
                code = user
                note = "Nhập mã trên trang Microsoft. Chỉ xác nhận nếu tên ứng dụng và tài khoản đúng."
                while Date() < expiry {
                    try await Task.sleep(nanoseconds: UInt64(delay) * 1_000_000_000)
                    if Date() >= expiry { break }
                    let reply = try await post("token", ["client_id":id,
                        "grant_type":"urn:ietf:params:oauth:grant-type:device_code", "device_code":device], via:session)
                    try Task.checkCancellation()
                    if reply.error == "authorization_pending" { continue }
                    if reply.error == "slow_down" { delay += 5; continue }
                    finish(reply, id:id)
                    return
                }
                note = "Mã đã hết hạn. Hãy lấy mã mới."
            } catch {
                if !Task.isCancelled { note = "Không kết nối được với Microsoft. Hãy thử lại." }
            }
        }
    }
}
