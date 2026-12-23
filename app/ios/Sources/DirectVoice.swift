import SwiftUI
import AVFoundation

@MainActor final class DirectVoice: ObservableObject {
    static let shared = DirectVoice()
    // Selections are saved by position: only append.
    nonisolated static let names = ["Giọng hệ thống","Bắc · Minh Quân","Bắc · Mai Anh","Trung · Quang Sơn","Trung · Ngọc Trân","Nam · Adam","Nam · Kim Thanh",
        "Bắc · Anh Khôi","Bắc · Minh Đức","Bắc · Mạnh Dũng","Bắc · Ngọc Huyền","Bắc · Ngọc Linh","Bắc · Phạm Tuyên","Bắc · Quỳnh Anh","Bắc · Thanh Bình","Bắc · Trúc Ly","Bắc · Xuân Vĩnh","Bắc · Đoan Trang",
        "Nam · Minh Triết","Nam · Mỹ Duyên","Nam · Thái Sơn","Nam · Thùy Dung","Nam · Thục Đoan","Nam · Đức Trí",
        "Edge Neural · vi-VN-HoaiMyNeural","Edge Neural · vi-VN-NamMinhNeural"]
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

    func render(_ line:String, index:Int, override:String?, speed:Double, emotion:String = "neutral", gain:Double = 1.0) async -> AVAudioPlayer? {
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
            let audioData = gain > 1.01 ? Self.boostWav(data, gain: min(2.0, gain)) : data
            return try AVAudioPlayer(data:audioData)
        } catch { return nil }
    }

    private static func boostWav(_ data: Data, gain: Double) -> Data {
        var bytes = [UInt8](data)
        guard bytes.count >= 44 else { return data }
        func u16(_ o: Int) -> UInt16 { UInt16(bytes[o]) | (UInt16(bytes[o+1]) << 8) }
        func u32(_ o: Int) -> Int { Int(bytes[o]) | (Int(bytes[o+1]) << 8) | (Int(bytes[o+2]) << 16) | (Int(bytes[o+3]) << 24) }
        var pos = 12
        var bitsPerSample: UInt16 = 16
        var audioFormat: UInt16 = 1
        var dataStart = -1
        var dataLen = 0
        while pos + 8 <= bytes.count {
            let chunkID = String(bytes: bytes[pos..<(pos+4)], encoding: .ascii) ?? ""
            let chunkSize = u32(pos + 4)
            let body = pos + 8
            if chunkID == "fmt ", chunkSize >= 16, body + 16 <= bytes.count {
                audioFormat = u16(body)
                bitsPerSample = u16(body + 14)
            } else if chunkID == "data" {
                dataStart = body
                dataLen = min(chunkSize, bytes.count - body)
                break
            }
            if chunkSize < 0 { break }
            pos = body + chunkSize + (chunkSize & 1)
        }
        guard audioFormat == 1, bitsPerSample == 16, dataStart >= 0, dataLen >= 2 else { return data }
        let end = dataStart + (dataLen & ~1)
        var i = dataStart
        while i + 1 < end {
            let raw = Int16(bitPattern: UInt16(bytes[i]) | (UInt16(bytes[i+1]) << 8))
            let scaled = max(-32768.0, min(32767.0, Double(raw) * gain))
            let out = UInt16(bitPattern: Int16(scaled.rounded()))
            bytes[i] = UInt8(out & 0xFF)
            bytes[i+1] = UInt8((out >> 8) & 0xFF)
            i += 2
        }
        return Data(bytes)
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
