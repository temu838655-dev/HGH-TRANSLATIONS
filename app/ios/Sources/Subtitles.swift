import SwiftUI
import PhotosUI
import Vision
import Translation
import AVFoundation

struct Subtitles: View {
    @State private var item: PhotosPickerItem?
    @State private var source = ""
    @State private var target = ""
    @State private var language = "en"
    @State private var message = ""
    @State private var rate = 0.5
    @State private var speaker = AVSpeechSynthesizer()
    @State private var request: UUID?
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
                }
                PhotosPicker("Chọn ảnh phụ đề", selection: $item, matching: .images)
                TextField("Nhập hoặc sửa câu gốc", text: $source, axis: .vertical)
                Button("Dịch sang tiếng Việt") {
                    speaker.stopSpeaking(at: .immediate)
                    target = ""
                    if language == "vi" {
                        target = source
                        message = "Phụ đề tiếng Việt"
                    } else if #available(iOS 18.0, *) {
                        message = "Đang chuẩn bị mô hình và dịch…"
                        request = UUID()
                    } else {
                        message = "Dịch trên thiết bị cần iOS 18 trở lên."
                    }
                }.disabled(source.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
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
                    guard let voice = AVSpeechSynthesisVoice(language: "vi-VN") else { message = "Thiếu giọng Việt"; return }
                    let speech = AVSpeechUtterance(string: target)
                    speech.voice = voice
                    speech.rate = Float(rate)
                    speaker.stopSpeaking(at: .immediate)
                    speaker.speak(speech)
                }.disabled(target.isEmpty)
                Button("Dừng đọc") { speaker.stopSpeaking(at: .immediate) }
            }.navigationTitle("Dịch phụ đề").navigationBarTitleDisplayMode(.inline)
                .toolbar { Button("Đóng") { dismiss() } }
        }
        .onDisappear { speaker.stopSpeaking(at: .immediate) }
        .onChange(of: source) { _ in request = nil; target = ""; message = "" }
        .onChange(of: language) { _ in request = nil; target = ""; message = "" }
        .task(id: item) {
            guard let photo = item else { return }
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
    }
}
