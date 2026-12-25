import SwiftUI
import PhotosUI
import Vision
import Translation
import AVFoundation

struct Subtitles: View {
    @State private var personalKey = PersonalGemini.configured
    @State private var openAIKey = PersonalGemini.openAIConfigured
    @State private var groqKey = PersonalGemini.groqConfigured
    @AppStorage("hgh.engine") private var engine = "local"
    private var hasAnyAI: Bool { personalKey || openAIKey || groqKey }
    private var activeProviderLabel: String {
        engine == "groq" ? "Groq" : engine == "openai" ? "OpenAI" : personalKey ? "Gemini" : groqKey ? "Groq" : "OpenAI"
    }
    @State private var item: PhotosPickerItem?
    @State private var source = ""
    @State private var target = ""
    @State private var language = "en"
    @State private var message = ""
    @State private var rate = 0.5
    @State private var speaker = AVSpeechSynthesizer()
    @State private var request: UUID?
    @State private var remoteID: UUID?
    @State private var player: AVAudioPlayer?
    @State private var reading: Task<Void,Never>?
    @AppStorage("hgh.voice") private var selected = 0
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
                    if hasAnyAI && engine != "local" && language != "vi" {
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
                    stopReading()
                    reading = Task { await readTarget() }
                }.disabled(target.isEmpty)
                Button("Dừng đọc") { stopReading() }
                if hasAnyAI {
                    Text("Dịch trực tuyến qua \(activeProviderLabel) bằng khóa cá nhân.").font(.footnote)
                    Button("Dịch với \(activeProviderLabel)") { Task { await direct() } }.disabled(source.isEmpty)
                }
            }.navigationTitle("Dịch phụ đề").navigationBarTitleDisplayMode(.inline)
                .toolbar { Button("Đóng") { dismiss() } }
        }
        .onDisappear { remoteID = nil; stopReading() }
        .onChange(of: source) { _ in stopReading(); remoteID = nil; request = nil; target = ""; message = "" }
        .onChange(of: language) { _ in stopReading(); remoteID = nil; request = nil; target = ""; message = "" }
        .task(id: item) { await recognizePhoto() }
    }

    @MainActor private func direct() async {
        if language == "vi" { local(); return }
        let id = UUID()
        typing = false
        stopReading()
        request = nil
        remoteID = id
        target = ""
        let game = UserDefaults.standard.string(forKey:"hgh.game") ?? "default"
        if GameDictionary.isEnabled {
            let hit = GameDictionary.shared.lookup(game: game, text: source)
            if hit.fullHit {
                target = hit.text
                message = "Từ điển game · 0 token AI"
                return
            }
        }
        let label = activeProviderLabel
        message = "Đang dịch với \(label)…"
        do {
            GameDictionary.shared.recordAICall()
            let text = try await PersonalGemini.translate(source, source:language, game:game, openAI:engine == "openai", groq:engine == "groq")
            guard remoteID == id else { return }
            GameDictionary.shared.learn(game: game, source: source, translation: text)
            target = text
            message = "Bản dịch từ \(label) (đã lưu vào dữ liệu game)"
        } catch {
            guard remoteID == id else { return }
            local()
            message = "\(label) không khả dụng. Kiểm tra khóa hoặc hạn mức. " + message
        }
    }

    private func stopReading() {
        reading?.cancel()
        player?.stop()
        speaker.stopSpeaking(at:.immediate)
    }
    @MainActor private func readTarget() async {
        let game = UserDefaults.standard.string(forKey:"hgh.game") ?? "default"
        let (words, profile, namedVoice) = CharacterTimbre.dialogue(target,source:source,game:game)
        let autoEmotion = UserDefaults.standard.object(forKey:"hgh.emotion") as? Bool ?? true
        let tone = autoEmotion ? EmotionTone.detect(words,original:source) : .neutral
        let effectiveRate = max(AVSpeechUtteranceMinimumSpeechRate, min(AVSpeechUtteranceMaximumSpeechRate, Float(rate) * tone.rateMul))
        let userVol = Float(UserDefaults.standard.object(forKey:"hgh.volume") as? Double ?? 1)
        let targetGain = EmotionTone.clamp(userVol * tone.volumeMul, min:0, max:2)
        let audio = await DirectVoice.shared.render(words,index:selected,override:namedVoice,
                                                    speed:Double(effectiveRate) / Double(AVSpeechUtteranceDefaultSpeechRate),
                                                    emotion:tone.code,
                                                    gain:Double(targetGain))
        guard !Task.isCancelled else { return }
        if let audio, audio.play() {
            audio.volume = EmotionTone.clamp(targetGain, min:0, max:1)
            player = audio
            return
        }
        guard let voice = profile.voice ?? AVSpeechSynthesisVoice(language:"vi-VN") else { message = "Thiếu giọng Việt"; return }
        let speech = AVSpeechUtterance(string:words)
        speech.pitchMultiplier = EmotionTone.clamp(Float(profile.pitch) * tone.pitchMul, min:0.65, max:1.65)
        speech.volume = EmotionTone.clamp(targetGain, min:0, max:1)
        speech.voice = voice
        speech.rate = effectiveRate
        speaker.speak(speech)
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
        stopReading()
        remoteID = nil
        target = ""
        if language == "vi" {
            target = source
            message = "Phụ đề tiếng Việt"
        } else {
            let game = UserDefaults.standard.string(forKey:"hgh.game") ?? "default"
            if GameDictionary.isEnabled {
                let hit = GameDictionary.shared.lookup(game: game, text: source)
                if hit.fullHit {
                    target = hit.text
                    message = "Từ điển game · 0 token AI"
                    return
                }
            }
            if #available(iOS 18.0, *) {
                message = "Đang chuẩn bị mô hình và dịch…"
                request = UUID()
            } else { message = "Dịch trên thiết bị cần iOS 18 trở lên." }
        }
    }
}

final class NoRedirect: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}
