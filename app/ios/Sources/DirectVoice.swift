import SwiftUI
import AVFoundation

@MainActor final class DirectVoice: ObservableObject {
    static let shared = DirectVoice()
    // Selections are saved by position: only append.
    nonisolated static let names = ["Giọng hệ thống","Bắc · Minh Quân","Bắc · Mai Anh","Trung · Quang Sơn","Trung · Ngọc Trân","Nam · Adam","Nam · Kim Thanh",
        "Bắc · Anh Khôi","Bắc · Minh Đức","Bắc · Mạnh Dũng","Bắc · Ngọc Huyền","Bắc · Ngọc Linh","Bắc · Phạm Tuyên","Bắc · Quỳnh Anh","Bắc · Thanh Bình","Bắc · Trúc Ly","Bắc · Xuân Vĩnh","Bắc · Đoan Trang",
        "Nam · Minh Triết","Nam · Mỹ Duyên","Nam · Thái Sơn","Nam · Thùy Dung","Nam · Thục Đoan","Nam · Đức Trí"]
    @Published var address = "" {
        didSet { if address != oldValue { token = ""; enabled = false } }
    }
    @Published var token = ""
    @Published var enabled = false
    var endpoint: URL? {
        guard let url = URL(string:address), url.scheme == "https", url.host?.isEmpty == false,
              url.user == nil, url.password == nil, url.fragment == nil, url.query == nil else { return nil }
        return url
    }
    private let client: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpShouldSetCookies = false
        config.timeoutIntervalForResource = 0.8
        return URLSession(configuration:config,delegate:NoRedirect(),delegateQueue:nil)
    }()

    func render(_ line:String, index:Int, override:String?, speed:Double, emotion:String = "neutral") async -> AVAudioPlayer? {
        guard enabled, let url = endpoint, index > 0, Self.names.indices.contains(index),
              let preset = Self.names[index].components(separatedBy:" · ").last else { return nil }
        var request = URLRequest(url:url,timeoutInterval:0.8)
        request.httpMethod = "POST"
        request.setValue("application/json",forHTTPHeaderField:"Content-Type")
        if !token.isEmpty { request.setValue("Bearer "+token,forHTTPHeaderField:"Authorization") }
        var payload:[String:Any] = ["model":"vieneu-v3-turbo","input":line,"voice":override ?? preset,
                                    "speed":min(2,max(0.5,speed)),"response_format":"wav"]
        if !emotion.isEmpty && emotion != "neutral" {
            payload["emotion"] = emotion
            payload["style"] = emotion
        }
        do {
            try Task.checkCancellation()
            request.httpBody = try JSONSerialization.data(withJSONObject:payload)
            let (data,response) = try await client.data(for:request)
            guard !Task.isCancelled, enabled, endpoint == url,
                  (response as? HTTPURLResponse)?.statusCode == 200, data.count <= 4_000_000,
                  data.starts(with:"RIFF".utf8), data.dropFirst(8).starts(with:"WAVE".utf8) else { return nil }
            return try AVAudioPlayer(data:data)
        } catch { return nil }
    }
}

@MainActor struct DirectVoiceFields: View {
    @ObservedObject private var voice = DirectVoice.shared
    var body: some View {
        Section("ViNeu trực tiếp") {
            TextField("https://…/v1/audio/speech",text:$voice.address)
                .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
            SecureField("Khóa API ViNeu (nếu cần)",text:$voice.token).privacySensitive()
            Toggle("Gửi lời Việt đến địa chỉ trên",isOn:$voice.enabled).disabled(voice.endpoint == nil)
            Text("Dùng API tương thích Audio Speech trả về WAV. Địa chỉ và khóa chỉ giữ trong phiên. Ứng dụng dùng giọng máy khi tắt hoặc chờ quá 800 ms.").font(.footnote).foregroundStyle(.secondary)
        }
    }
}
