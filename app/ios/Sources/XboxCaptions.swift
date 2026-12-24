import SwiftUI
import UIKit
import ReplayKit
import Vision
import CoreMedia
import CoreVideo

/// Reads English on the in-app Xbox picture and reuses the PlayStation caption pipeline.
/// ReplayKit only sees this app. It does not record the microphone or other apps.
@MainActor final class XboxCaptions: ObservableObject {
    let live = Live()
    @Published var on = false
    @Published var note = ""
    @Published var band = 0 { didSet { applyBand() } }
    private let config = ScanConfig()
    private var generation = 0

    init() {
        live.source = "en"
        if live.band != 0 { live.band = 0 }
        applyBand()
    }

    func toggle() {
        if on { stop(); return }
        start()
    }

    func start() {
        note = ""
        refresh()
        let recorder = RPScreenRecorder.shared()
        guard recorder.isAvailable else {
            note = "Máy này không đọc được hình trong ứng dụng. Hãy dùng iPhone thật, không phải máy ảo."
            return
        }
        generation += 1
        begin(generation)
    }

    func stop() {
        generation += 1
        on = false
        note = ""
        live.stop()
        let recorder = RPScreenRecorder.shared()
        if recorder.isRecording { recorder.stopCapture { _ in } }
    }

    private func refresh() {
        live.source = "en"
        live.personalKey = PersonalGemini.configured
        live.openAIKey = PersonalGemini.openAIConfigured
        live.groqKey = PersonalGemini.groqConfigured
        let engine = UserDefaults.standard.string(forKey: "hgh.engine") ?? "local"
        live.useGroq = engine == "groq"
        live.useOpenAI = engine == "openai"
        live.sendText = engine == "gemini" || engine == "openai" || engine == "groq"
        applyBand()
    }

    private func applyBand() {
        let index = min(2, max(0, band))
        if live.band != index { live.band = index }
        let fast = UserDefaults.standard.bool(forKey: "hgh.fast")
        let hz = UserDefaults.standard.object(forKey: "hgh.scan") as? Int ?? 3
        config.lock.lock()
        config.area = live.scanArea
        config.fast = fast
        config.language = "en"
        config.interval = 1.0 / Double(max(1, min(10, hz)))
        config.lock.unlock()
    }

    private func begin(_ token: Int, retry: Bool = true) {
        guard token == generation else { return }
        let recorder = RPScreenRecorder.shared()
        if recorder.isRecording {
            guard retry else {
                on = false
                note = "Không dừng được lần ghi hình trước. Hãy thoát Xbox rồi thử lại."
                return
            }
            recorder.stopCapture { _ in
                DispatchQueue.main.async { self.begin(token, retry: false) }
            }
            return
        }
        recorder.isMicrophoneEnabled = false
        on = true
        let config = self.config
        recorder.startCapture { sample, kind, error in
            guard error == nil, kind == .video, let image = CMSampleBufferGetImageBuffer(sample),
                  let job = config.take() else { return }
            let line = XboxOCR.read(image, area: job.area, fast: job.fast, language: job.language,
                                     orientation: XboxOCR.orientation(sample))
            config.finish()
            DispatchQueue.main.async {
                guard token == self.generation, self.on else { return }
                self.live.update(line)
            }
        } completionHandler: { error in
            DispatchQueue.main.async {
                guard token == self.generation else { return }
                if let error {
                    self.generation += 1
                    self.on = false
                    self.note = Self.message(error)
                    self.live.stop()
                    if RPScreenRecorder.shared().isRecording {
                        RPScreenRecorder.shared().stopCapture { _ in }
                    }
                    return
                }
                self.on = true
                self.note = ""
            }
        }
    }

    private static func message(_ error: Error) -> String {
        let ns = error as NSError
        if ns.domain == RPRecordingErrorDomain, ns.code == RPRecordingErrorCode.userDeclined.rawValue {
            return "Bạn đã từ chối ghi hình. Cho phép nếu muốn dịch phụ đề Xbox."
        }
        return "Không bắt đầu được lớp dịch. Thử lại sau khi vào game."
    }
}

private final class ScanConfig: @unchecked Sendable {
    let lock = NSLock()
    var area = CGRect(x: 0.08, y: 0.70, width: 0.84, height: 0.25)
    var fast = false
    var language = "en"
    var interval = 1.0 / 3.0
    private var last = 0.0
    private var busy = false

    func take() -> (area: CGRect, fast: Bool, language: String)? {
        lock.lock()
        defer { lock.unlock() }
        let now = CACurrentMediaTime()
        guard !busy, now - last >= interval else { return nil }
        busy = true
        last = now
        return (area, fast, language)
    }
    func finish() {
        lock.lock()
        busy = false
        lock.unlock()
    }
}

enum XboxOCR {
    static func read(_ image: CVPixelBuffer, area: CGRect, fast: Bool, language: String,
                     orientation: CGImagePropertyOrientation) -> String {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = fast ? .fast : .accurate
        request.regionOfInterest = visionRect(area)
        if let languages = try? request.supportedRecognitionLanguages(),
           let match = languages.first(where: { $0.hasPrefix(language) }) {
            request.recognitionLanguages = [match]
        }
        try? VNImageRequestHandler(cvPixelBuffer: image, orientation: orientation, options: [:]).perform([request])
        return (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: " ")
    }

    /// SwiftUI rects start at the top. Vision regions start at the lower left.
    static func visionRect(_ area: CGRect) -> CGRect {
        let x = min(1, max(0, area.minX))
        let y = min(1, max(0, area.minY))
        let width = min(1 - x, max(0, area.width))
        let height = min(1 - y, max(0, area.height))
        return CGRect(x: x, y: max(0, 1 - (y + height)), width: width, height: height)
    }

    static func orientation(_ sample: CMSampleBuffer) -> CGImagePropertyOrientation {
        guard let value = CMGetAttachment(sample, key: RPVideoSampleOrientationKey as CFString,
                                           attachmentModeOut: nil) as? NSNumber,
              let parsed = CGImagePropertyOrientation(rawValue: value.uint32Value) else { return .up }
        return parsed
    }
}
