import SwiftUI
import AVFoundation
import Vision
import Translation

@MainActor final class Live: ObservableObject {
    @Published var source = "off"
    @Published var band = 0
    @Published var speak = false
    @Published var text = ""
    @Published var pending = ""
    private var last = 0.0
    private var analyzing = false
    private var previous = ""
    private var empty = 0
    private var epoch = UUID()
    private let voice = AVSpeechSynthesizer()
    private weak var view: HGHPlayback?
    func attach(_ output: HGHPlayback) {
        guard source != "off" else { return }
        view = output
        output.frameHandler = { [weak self] buffer in self?.frame(buffer) }
    }
    func frame(_ image: CVPixelBuffer) {
        view?.duck = voice.isSpeaking
        let now = CACurrentMediaTime()
        guard !analyzing, now - last >= 0.32 else { return }
        last = now
        analyzing = true
        let rect = CGRect(x: 0.08, y: [0.05,0.375,0.70][band], width: 0.84, height: 0.25)
        let code = source
        let tag = epoch
        DispatchQueue.global(qos: .utility).async {
            let ocr = VNRecognizeTextRequest()
            ocr.recognitionLevel = .accurate
            ocr.regionOfInterest = rect
            if let languages = try? ocr.supportedRecognitionLanguages(),
               let language = languages.first(where: { $0.hasPrefix(code) }) { ocr.recognitionLanguages = [language] }
            try? VNImageRequestHandler(cvPixelBuffer: image, options: [:]).perform([ocr])
            let value = (ocr.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator:" ")
            DispatchQueue.main.async {
                guard tag == self.epoch else { return }
                self.analyzing = false
                self.update(value)
            }
        }
    }
    func update(_ line: String) {
        if line.isEmpty {
            empty += 1
            if empty >= 2 { text = ""; pending = ""; previous = "" }
            return
        }
        empty = 0
        guard previous != line else { return }
        previous = line
        if source == "vi" { publish(line) } else { pending = line }
    }
    func publish(_ result: String) {
        text = result
        if speak, let vi = AVSpeechSynthesisVoice(language:"vi-VN") {
            voice.stopSpeaking(at:.immediate)
            let utterance = AVSpeechUtterance(string:result)
            utterance.voice = vi
            voice.speak(utterance)
        }
    }
    func stop() {
        epoch = UUID()
        view?.frameHandler = nil
        view?.duck = false
        voice.stopSpeaking(at:.immediate)
        text = ""; pending = ""; previous = ""; analyzing = false
    }
}

struct LiveOutput: View {
    @ObservedObject var live: Live
    var body: some View {
        VStack {
            Spacer()
            if !live.pending.isEmpty {
                if #available(iOS 18.0, *) {
                    let line = live.pending
                    Color.clear.frame(height: 1).id(line)
                        .translationTask(source: Locale.Language(identifier:live.source),target:Locale.Language(identifier:"vi")) { session in
                            do {
                                let answer = try await session.translate(line)
                                if live.pending == line { live.publish(answer.targetText) }
                            } catch { if live.pending == line { live.text = line } }
                        }
                } else { Text(live.pending).background(.black.opacity(0.75)) }
            }
            if !live.text.isEmpty {
                Text(live.text).font(.headline).multilineTextAlignment(.center).lineLimit(4)
                    .accessibilityIdentifier("captions")
                    .padding(8).background(.black.opacity(0.75),in:RoundedRectangle(cornerRadius:8))
            }
        }.padding(.horizontal,115).padding(.bottom,10).allowsHitTesting(false)
    }
}
