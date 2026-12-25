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
        if live.band != 0 && live.band != 5 { live.band = 0 }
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
        if index == 0 && OcrRegion.loadSaved(forGame: live.game) != nil {
            if live.band != 5 { live.reloadGameRegion(live.game) }
        } else if live.band != index {
            live.band = index
        }
        let fast = UserDefaults.standard.bool(forKey: "hgh.fast")
        let hz = UserDefaults.standard.object(forKey: "hgh.scan") as? Int ?? 3
        let autoOn = OcrRegion.isAutoDetectEnabled()
        let isCustom = (live.band == 5)
        config.lock.lock()
        config.area = live.scanArea
        config.isCustom = isCustom
        config.autoDetect = autoOn
        config.fast = fast
        config.language = "en"
        config.interval = 1.0 / Double(max(1, min(10, hz)))
        config.autoTracker.reset()
        config.contentBounds = OcrRegion.fullFrame
        config.contentFrameCount = 0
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
                  let job = config.take(image: image) else { return }
            let dlg = XboxOCR.read(image, area: job.mappedArea, fast: job.fast, language: job.language,
                                   orientation: XboxOCR.orientation(sample), probeMode: job.probing)
            config.finish(scanBox: job.scanBox, dialogue: dlg, updateTracker: !job.isCustom && job.autoDetect)
            DispatchQueue.main.async {
                guard token == self.generation, self.on else { return }
                self.live.update(dlg.text)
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
    var area = OcrRegion.defaultBottom
    var isCustom = false
    var autoDetect = true
    var fast = false
    var language = "en"
    var interval = 1.0 / 3.0
    let autoTracker = OcrRegion.AutoTracker()
    var contentBounds = OcrRegion.fullFrame
    var contentFrameCount = 0
    private var last = 0.0
    private var busy = false

    func take(image: CVPixelBuffer) -> (scanBox: CGRect, mappedArea: CGRect, probing: Bool, isCustom: Bool, autoDetect: Bool, fast: Bool, language: String)? {
        lock.lock()
        let now = CACurrentMediaTime()
        guard !busy, now - last >= interval else {
            lock.unlock()
            return nil
        }
        busy = true
        last = now
        let checkBounds = !isCustom && (contentFrameCount % 25 == 0)
        contentFrameCount += 1
        let baseArea = area
        let customFlag = isCustom
        let autoFlag = autoDetect
        let fastFlag = fast
        let lang = language
        let currentBounds = contentBounds
        let scanBox = customFlag ? baseArea : autoTracker.nextScanBox(autoEnabled: autoFlag, userHasCustom: false, baseBox: baseArea)
        let probing = !customFlag && autoTracker.isProbing
        lock.unlock()

        let effectiveBounds = checkBounds ? Live.detectPixelBufferBounds(image) : currentBounds
        if checkBounds {
            lock.lock()
            contentBounds = effectiveBounds
            lock.unlock()
        }
        let mapped = customFlag ? scanBox : OcrRegion.mapRect(scanBox, intoContentBounds: effectiveBounds)
        return (scanBox, mapped, probing, customFlag, autoFlag, fastFlag, lang)
    }

    func finish(scanBox: CGRect, dialogue: OcrRegion.FilteredDialogue, updateTracker: Bool) {
        lock.lock()
        if updateTracker {
            if dialogue.text.isEmpty {
                autoTracker.onEmptyFrame()
            } else {
                autoTracker.onDialogueFound(scannedBox: scanBox, relTop: dialogue.minTop, relBottom: dialogue.maxBottom)
            }
        }
        busy = false
        lock.unlock()
    }
}

enum XboxOCR {
    static func read(_ image: CVPixelBuffer, area: CGRect, fast: Bool, language: String,
                     orientation: CGImagePropertyOrientation, probeMode: Bool = false) -> OcrRegion.FilteredDialogue {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = fast ? .fast : .accurate
        request.regionOfInterest = visionRect(area)
        if let languages = try? request.supportedRecognitionLanguages(),
           let match = languages.first(where: { $0.hasPrefix(language) }) {
            request.recognitionLanguages = [match]
        }
        try? VNImageRequestHandler(cvPixelBuffer: image, orientation: orientation, options: [:]).perform([request])
        var blocks: [OcrRegion.DetectedBlock] = []
        for obs in request.results ?? [] {
            guard let txt = obs.topCandidates(1).first?.string.trimmingCharacters(in: .whitespacesAndNewlines),
                  !txt.isEmpty else { continue }
            let bb = obs.boundingBox
            let topLeft = CGRect(x: bb.minX, y: max(0, 1 - bb.maxY), width: bb.width, height: bb.height)
            blocks.append(OcrRegion.DetectedBlock(text: txt, rect: topLeft))
        }
        return OcrRegion.extractDialogue(blocks: blocks, probeMode: probeMode)
    }

    /// SwiftUI rects start at the top. Vision regions start at the lower left.
    static func visionRect(_ area: CGRect) -> CGRect {
        OcrRegion.toVisionRegionOfInterest(area)
    }

    static func orientation(_ sample: CMSampleBuffer) -> CGImagePropertyOrientation {
        guard let value = CMGetAttachment(sample, key: RPVideoSampleOrientationKey as CFString,
                                           attachmentModeOut: nil) as? NSNumber,
              let parsed = CGImagePropertyOrientation(rawValue: value.uint32Value) else { return .up }
        return parsed
    }
}
