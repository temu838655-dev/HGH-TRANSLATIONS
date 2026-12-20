import SwiftUI
import PhotosUI
import Vision
import Translation
import AVFoundation

struct Subtitles: View {
    @State private var personalKey = PersonalGemini.configured
    @AppStorage("hgh.engine") private var engine = "local"
    @State private var item: PhotosPickerItem?
    @State private var source = ""
    @State private var target = ""
    @State private var language = "en"
    @State private var message = ""
    @State private var rate = 0.5
    @State private var speaker = AVSpeechSynthesizer()
    @State private var request: UUID?
    @State private var server = ""
    @State private var token = ""
    @State private var remoteID: UUID?
    @State private var region = 0
    @State private var gender = 0
    @State private var player: AVAudioPlayer?
    private let voices = [["Minh Quân", "Mai Anh"], ["Quang Sơn", "Ngọc Trân"], ["Adam", "Kim Thanh"]]
    @FocusState private var typing: Bool
    @Environment(\.dismiss) var dismiss
    var body: some View {
        NavigationStack {
            Form {
                Picker("Ngôn ngữ gốc", selection: $language) {
                    Text("Anh").tag("en")
                    Text("Nhật").tag("ja")
                    Text("Trung").tag("zh-Hans")
                    Text("Hàn").tag("ko")
                    Text("Việt").tag("vi")
                }.pickerStyle(.menu).accessibilityIdentifier("sourceLanguage")
                PhotosPicker("Chọn ảnh phụ đề", selection: $item, matching: .images)
                TextField("Nhập hoặc sửa câu gốc", text: $source).focused($typing).onSubmit { typing = false }
                    .accessibilityIdentifier("sourceText").autocorrectionDisabled().textInputAutocapitalization(.never)
                Button("Dịch sang tiếng Việt") {
                    if personalKey && engine == "gemini" && language != "vi" {
                        Task { await direct() }
                    } else { local() }
                }
                    .disabled(source.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if #available(iOS 18.0, *), let token = request {
                    Text(message).id(token)
                        .translationTask(source: Locale.Language(identifier: language), target: Locale.Language(identifier: "vi")) { session in
                            do {
                                let response = try await session.translate(source)
                                guard request == token else { return }
                                target = response.targetText
                                message = "Bản dịch"
                            } catch {
                                if request == token { message = "Không dịch được. Kiểm tra hỗ trợ ngôn ngữ và gói dịch." }
                            }
                        }
                } else { Text(message) }
                Text(target).font(.title3).textSelection(.enabled)
                HStack {
                    Text("Tốc độ")
                    Slider(value: $rate, in: 0.3...0.65)
                }
                Button("Đọc bản dịch") {
                    let game = UserDefaults.standard.string(forKey:"hgh.game") ?? "default"
                    let (words, profile) = CharacterTimbre.dialogue(target,source:source,game:game)
                    guard let voice = profile.voice else { message = "Thiếu giọng Việt"; return }
                    let speech = AVSpeechUtterance(string: words)
                    speech.pitchMultiplier = Float(profile.pitch)
                    speech.voice = voice
                    speech.rate = Float(rate)
                    speaker.stopSpeaking(at: .immediate)
                    speaker.speak(speech)
                }.disabled(target.isEmpty)
                Button("Dừng đọc") { remoteID = nil; player?.stop(); speaker.stopSpeaking(at: .immediate) }
                if personalKey {
                    Text("Gemini gửi câu gốc trực tiếp đến Google.").font(.footnote)
                    Button("Dịch với Gemini") { Task { await direct() } }.disabled(source.isEmpty)
                } else { companion }
            }.navigationTitle("Dịch phụ đề").navigationBarTitleDisplayMode(.inline)
                .toolbar { Button("Đóng") { dismiss() } }
        }
        .onDisappear { remoteID = nil; player?.stop(); speaker.stopSpeaking(at: .immediate) }
        .onChange(of: source) { _ in remoteID = nil; request = nil; target = ""; message = "" }
        .onChange(of: language) { _ in remoteID = nil; request = nil; target = ""; message = "" }
        .task(id: item) { await recognizePhoto() }
    }

    @MainActor private func direct() async {
        if language == "vi" { local(); return }
        let id = UUID()
        typing = false
        player?.stop()
        speaker.stopSpeaking(at:.immediate)
        request = nil
        remoteID = id
        target = ""
        message = "Đang dịch với Gemini…"
        do {
            let game = UserDefaults.standard.string(forKey:"hgh.game") ?? "default"
            let text = try await PersonalGemini.translate(source, source:language, game:game)
            guard remoteID == id else { return }
            target = text
            message = "Bản dịch từ Google Gemini"
        } catch {
            guard remoteID == id else { return }
            local()
            message = "Gemini không khả dụng. Kiểm tra khóa hoặc hạn mức. " + message
        }
    }

    private var companion: some View {
        DisclosureGroup("Google Gemini qua Companion") {
            TextField("https://máy-chủ", text: $server).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
            SecureField("Mã truy cập trong phiên", text: $token)
            Picker("Giọng đọc", selection: $region) {
                Text("Chỉ dịch").tag(0)
                Text("Bắc").tag(1)
                Text("Trung").tag(2)
                Text("Nam").tag(3)
            }
            if region > 0 {
                Picker("Giới tính", selection: $gender) {
                    Text("Nam").tag(0)
                    Text("Nữ").tag(1)
                }
                Text(voices[region-1][gender])
            }
            Button("Dịch với Gemini") { Task { await remote() } }
        }
    }

    @MainActor private func recognizePhoto() async {
        guard let photo = item else { return }
        remoteID = nil
        request = nil
        target = ""
        message = "Đang nhận dạng…"
        let lang = language
        do {
            guard let data = try await photo.loadTransferable(type: Data.self) else { throw CocoaError(.fileReadCorruptFile) }
            let text = try await Task.detached {
                let ocr = VNRecognizeTextRequest()
                ocr.recognitionLevel = .accurate
                let locales = try ocr.supportedRecognitionLanguages()
                if let match = locales.first(where: { $0.hasPrefix(lang) }) { ocr.recognitionLanguages = [match] }
                try VNImageRequestHandler(data: data, options: [:]).perform([ocr])
                return (ocr.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
            }.value
            try Task.checkCancellation()
            source = text
            message = text.isEmpty ? "Không nhận dạng được chữ" : ""
        } catch { if !Task.isCancelled { message = "Không đọc được ảnh" } }
    }
    private func local() {
        typing = false
        player?.stop()
        remoteID = nil
        speaker.stopSpeaking(at: .immediate)
        target = ""
        if language == "vi" {
            target = source
            message = "Phụ đề tiếng Việt"
        } else if #available(iOS 18.0, *) {
            message = "Đang chuẩn bị mô hình và dịch…"
            request = UUID()
        } else { message = "Dịch trên thiết bị cần iOS 18 trở lên." }
    }
    @MainActor private func remote() async {
        guard let base = URL(string: server), base.scheme == "https", base.host != nil,
              base.user == nil, let url = URL(string: "/v1/cue", relativeTo: base)?.absoluteURL,
              token.count >= 24, !source.isEmpty else {
            message = "Cần địa chỉ HTTPS, mã truy cập và câu gốc"
            return
        }
        let id = UUID()
        player?.stop()
        speaker.stopSpeaking(at: .immediate)
        let preset = region > 0 ? voices[region-1][gender] : nil
        remoteID = id
        request = nil
        target = ""
        message = "Đang gửi văn bản…"
        let session = URLSession(configuration: .ephemeral, delegate: NoRedirect(), delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        do {
            var req = URLRequest(url: url, timeoutInterval: 19)
            req.httpMethod = "POST"
            req.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            var payload: [String: Any] = ["engine":"gemini", "seq": 1, "data": source, "source": language == "zh-Hans" ? "zh" : language, "speed": rate * 2]
            let game = UserDefaults.standard.string(forKey:"hgh.game") ?? "default"
            payload["game"] = game
            let style = GameProfiles.style(game)
            payload["style"] = style
            if style == "custom" { payload["custom_prompt"] = DialogueStyle.instruction(game) }
            if let preset {
                payload["voice"] = preset
                payload["cast"] = GameProfiles.cast(game)
            }
            req.httpBody = try JSONSerialization.data(withJSONObject: payload)
            let (data, response) = try await session.data(for: req)
            guard remoteID == id else { return }
            guard (response as? HTTPURLResponse)?.statusCode == 200, data.count <= 5500000,
                  let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                  obj["seq"] as? Int == 1, let text = obj["text"] as? String, !text.isEmpty else { throw URLError(.badServerResponse) }
            target = text
            message = "Bản dịch từ Companion"
            if preset != nil {
                if let encoded = obj["wav"] as? String, let bytes = Data(base64Encoded: encoded),
                   let clip = try? AVAudioPlayer(data: bytes), clip.play() {
                    player = clip
                } else if let voice = AVSpeechSynthesisVoice(language: "vi-VN") {
                    let speech = AVSpeechUtterance(string: text)
                    speech.voice = voice
                    speech.rate = Float(rate)
                    speaker.speak(speech)
                    message = "Dùng giọng hệ thống"
                } else { message = "Thiếu giọng Việt" }
            }
        } catch {
            if remoteID == id { local() }
        }
    }
}

final class NoRedirect: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}
