import SwiftUI

@MainActor final class TvSender: ObservableObject {
    static let shared = TvSender()
    @Published private(set) var base: URL?
    @Published private(set) var status = ""
    @Published private(set) var busy = false
    private var ticket = ""
    private var latest: String?
    private var sending: Task<Void,Never>?
    private let client: URLSession

    private init() {
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpShouldSetCookies = false
        client = URLSession(configuration:config, delegate:NoRedirect(),delegateQueue:nil)
    }

    static func origin(_ address: String) -> URL? {
        guard var parts = URLComponents(string:address.trimmingCharacters(in:.whitespacesAndNewlines)),
              parts.scheme == "https", parts.user == nil, parts.password == nil,
              parts.host?.isEmpty == false else { return nil }
        parts.path = ""
        parts.query = nil
        parts.fragment = nil
        return parts.url
    }

    private func post(_ base: URL, _ route: String, key: String, body:[String:Any]) async throws -> Data {
        var req = URLRequest(url:base.appendingPathComponent("tv").appendingPathComponent(route),timeoutInterval:5)
        req.httpMethod = "POST"
        req.setValue("Bearer " + key,forHTTPHeaderField:"Authorization")
        req.setValue("application/json",forHTTPHeaderField:"Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject:body)
        let (data,response) = try await client.data(for:req)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode),
              data.count <= 65536 else { throw URLError(.badServerResponse) }
        return data
    }

    func pair(address: String, token: String, code: String) async {
        guard !busy, base == nil else { return }
        guard let host = Self.origin(address), token.count >= 24, code.utf8.count == 8,
              code.utf8.allSatisfy({ (48...57).contains($0) }) else {
            status = "Kiểm tra HTTPS, mã Companion và 8 chữ số trên TV."
            return
        }
        busy = true
        defer { busy = false }
        do {
            let data = try await post(host,"pair",key:token,body:["code":code])
            guard let object = try JSONSerialization.jsonObject(with:data) as? [String:Any],
                  let session = object["session"] as? String, !session.isEmpty else { throw URLError(.badServerResponse) }
            ticket = session
            base = host
            status = "Đã ghép TV."
        } catch { status = "Không ghép được. Kiểm tra mã trên TV và kết nối Companion." }
    }

    func disconnect() async {
        guard let host = base, !busy else { return }
        busy = true
        defer { busy = false }
        let old = ticket
        ticket = ""
        base = nil
        latest = nil
        sending?.cancel()
        sending = nil
        do {
            _ = try await post(host,"disconnect",key:old,body:[:])
            status = "Đã ngắt kết nối."
        } catch { status = "Đã dừng gửi. Không xác nhận được việc đóng phiên trên TV." }
    }

    // Only one transfer at a time. When the network is slow keep the newest subtitle.
    func send(_ line: String) {
        guard let host = base, !ticket.isEmpty else { return }
        latest = String(line.prefix(4096))
        guard sending == nil else { return }
        let token = ticket
        sending = Task {
            while let text = latest, !Task.isCancelled {
                latest = nil
                do {
                    _ = try await post(host,"caption",key:token,body:["text":text,"style":Self.style()])
                    if !Task.isCancelled { status = "Đã gửi phụ đề tới Companion." }
                } catch {
                    if !Task.isCancelled { status = "Không gửi được. Kiểm tra mạng hoặc ghép lại TV." }
                }
            }
            if !Task.isCancelled { sending = nil }
        }
    }

    private static func style() -> [String:Any] {
        let d = UserDefaults.standard
        let scale = d.object(forKey:"hgh.size") as? Double ?? 1
        let width = d.object(forKey:"hgh.caption.stroke") as? Double ?? 1
        let fill = d.object(forKey:"hgh.caption.fill") as? Int ?? 0xffffff
        let edge = d.integer(forKey:"hgh.caption.edge")
        return ["size":min(200,max(50,Int((scale*100).rounded()))),
                "color":String(format:"#%06X",fill & 0xffffff),
                "outline":String(format:"#%06X",edge & 0xffffff),
                "width":min(8,max(0,Int(width.rounded())))]
    }
}

@MainActor struct TVPairing: View {
    @ObservedObject private var sender = TvSender.shared
    @State private var address = ""
    @State private var token = ""
    @State private var code = ""

    var body: some View {
        Section("Phụ đề trên TV") {
            if let host = sender.base {
                Text(host.absoluteString)
                Button("Gửi thử") { sender.send("Xin chào! Phụ đề tiếng Việt đã sẵn sàng.") }
                Button("Ngắt kết nối", role:.destructive) { Task { await sender.disconnect() } }
            } else {
                TextField("https://máy-chủ-companion",text:$address)
                    .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    .onChange(of:address) { _ in token = ""; code = "" }
                SecureField("Mã Companion (HGH_TOKEN)",text:$token)
                Text("Mở địa chỉ sau trên trình duyệt TV rồi nhập mã hiện trên TV vào điện thoại.")
                if let host = TvSender.origin(address) {
                    Text(host.appendingPathComponent("tv/pair").absoluteString).textSelection(.enabled)
                } else { Text("https://máy-chủ-companion/tv/pair").foregroundStyle(.secondary) }
                TextField("Mã TV 8 chữ số",text:$code).keyboardType(.numberPad)
                Button("Ghép TV") {
                    Task {
                        await sender.pair(address:address, token:token, code:code)
                        if sender.base != nil { token = ""; code = "" }
                    }
                }.disabled(code.count != 8 || token.count < 24 || TvSender.origin(address) == nil)
            }
            if sender.busy { ProgressView() }
            if !sender.status.isEmpty { Text(sender.status) }
            Text("Trong phiên ghép, phụ đề game và video web được gửi qua Companion tới TV, kể cả khi dịch trên thiết bị. Để xem cùng HDMI, TV cần hỗ trợ chia màn hình.").font(.footnote).foregroundStyle(.secondary)
        }.disabled(sender.busy)
    }
}
