import SwiftUI
import AVFoundation
import Vision
import Translation

@MainActor final class Live: ObservableObject {
    @Published var source = "off"
    @Published var band = 0 { didSet { if band != oldValue { resetScan() } } }
    @Published var speak = false
    @Published var text = ""
    @Published var pending = ""
    @Published var sendAudio = false
    @Published var sendText = false
    @Published var bilingual = false
    @Published var game = "default"
    @Published var personalKey = PersonalGemini.configured
    var usesCompanion: Bool { (sendText && !personalKey) || sendAudio }
    private static var address = ""
    private static var credential = ""
    @Published var server = "" {
        didSet {
            if server != oldValue { token = ""; Self.address = server; Self.credential = "" }
        }
    }
    @Published var token = "" { didSet { if server == Self.address { Self.credential = token } } }
    @Published var fontScale = 1.0
    private var recent: [String] = []
    private var fast = false
    private var interval = 1.0/3.0
    private var hold = 3.0
    private var emotion = false
    private var accelerate = false
    private var lastShown = 0.0
    private var contextSize = 2
    init() {
        let d = UserDefaults.standard
        let existingToken = Self.credential
        server = Self.address
        token = existingToken
        game = d.string(forKey:"hgh.game") ?? "default"
        let narrate = d.bool(forKey:"hgh.narrate")
        sendText = d.string(forKey:"hgh.engine") == "gemini"
        source = narrate ? "vi" : "en"
        speak = narrate || d.bool(forKey:"hgh.speak")
        selected = speak ? min(6,max(0,d.integer(forKey:"hgh.voice"))) : 0
        speed = d.object(forKey:"hgh.speed") as? Double ?? 1
        bilingual = d.bool(forKey:"hgh.bilingual")
        fontScale = d.object(forKey:"hgh.size") as? Double ?? 1
        fast = d.bool(forKey:"hgh.fast")
        interval = 1.0/Double(max(1,d.object(forKey:"hgh.scan") as? Int ?? 3))
        emotion = d.bool(forKey:"hgh.emotion")
        accelerate = d.bool(forKey:"hgh.accelerate")
        hold = d.object(forKey:"hgh.hold") as? Double ?? 3
        contextSize = max(0,min(6,d.object(forKey:"hgh.context") as? Int ?? 2))
    }
    func resetScan() {
        seq += 1
        request?.cancel(); request = nil
        previous = ""; pending = ""; text = ""
        epoch = UUID(); analyzing = false
    }
    private func speechRate(_ line:String) -> Float {
        var rate = speed
        if accelerate && (voice.isSpeaking || remote?.isPlaying == true) { rate *= 1.2 }
        if emotion && line.hasSuffix("!") { rate *= 1.1 }
        return Float(min(2,rate)) * AVSpeechUtteranceDefaultSpeechRate
    }
    private func readVietnamese(_ line:String) {
        guard let vi = AVSpeechSynthesisVoice(language:"vi-VN") else { return }
        let utterance = AVSpeechUtterance(string:line)
        utterance.voice = vi
        utterance.rate = speechRate(line)
        if emotion && line.hasSuffix("?") { utterance.pitchMultiplier = 1.12 }
        remote?.stop()
        voice.stopSpeaking(at:.immediate)
        voice.speak(utterance)
    }
    @Published var selected = 0
    @Published var speed = 1.0
    let names = ["Không dùng giọng máy chủ","Bắc · Minh Quân","Bắc · Mai Anh","Trung · Quang Sơn","Trung · Ngọc Trân","Nam · Adam","Nam · Kim Thanh"]
    private var remote: AVAudioPlayer?
    private var request: Task<Void,Never>?
    private var buffer = [UInt8](repeating:0,count:128000)
    private var seq = 0
    private var session: URLSession?
    var endpoint: URL? { source == "off" ? nil : cueURL }
    var cueURL: URL? {
        guard game.range(of: "^[A-Za-z0-9_-]{1,64}$", options: .regularExpression) != nil,
              let base = URL(string: server), base.scheme == "https",base.host != nil,base.user == nil,
              token.count >= 24 else { return nil }
        return URL(string:"/v1/cue",relativeTo:base)?.absoluteURL
    }
    func poll(_ ptr: OpaquePointer) {
        view?.duck = remote?.isPlaying == true || voice.isSpeaking
        guard sendAudio, request == nil else { return }
        let count = hgh_read(ptr,2,&buffer,128000)
        guard count > 0, let url = endpoint else { return }
        submit(url, data: Data(buffer.prefix(Int(count))).base64EncodedString(), audio: true)
    }
    private func submit(_ url: URL, data payload: String, audio: Bool) {
        request?.cancel()
        seq += 1
        let id = seq
        let tag = epoch
        if session == nil {
            let config = URLSessionConfiguration.ephemeral
            config.urlCache = nil
            session = URLSession(configuration: config, delegate: NoRedirect(), delegateQueue: nil)
        }
        guard let session else { return }
        request = Task {
            defer { if tag == epoch && id == seq { request = nil } }
            do {
                if !audio { try await Task.sleep(nanoseconds: 90_000_000) }
                try Task.checkCancellation()
                var req = URLRequest(url: url, timeoutInterval: audio ? 16 : 5)
                req.httpMethod = "POST"
                req.setValue("application/json",forHTTPHeaderField:"Content-Type")
                req.setValue("Bearer " + token,forHTTPHeaderField:"Authorization")
                var body: [String:Any] = ["seq":id, "kind":audio ? "pcm" : "text", "game":game, "speed":speed,
                                          "source":source == "zh-Hans" ? "zh" : source, "data":payload]
                body["engine"] = "gemini"
                body["context"] = Array(recent.suffix(contextSize))
                body["style"] = GameProfiles.style(game)
                body["cast"] = GameProfiles.cast(game)
                body["emotion"] = emotion
                if accelerate && (voice.isSpeaking || remote?.isPlaying == true) { body["speed"] = min(2,speed*1.2) }
                if selected > 0 { body["voice"] = names[selected].components(separatedBy:" · ").last }
                req.httpBody = try JSONSerialization.data(withJSONObject:body)
                let (data,response) = try await session.data(for:req)
                guard tag == epoch, id == seq, !Task.isCancelled else { return }
                guard (response as? HTTPURLResponse)?.statusCode == 200,data.count <= 5500000,
                      let result = try JSONSerialization.jsonObject(with:data) as? [String:Any],
                      result["seq"] as? Int == id,let line = result["text"] as? String else { throw URLError(.badServerResponse) }
                recent.append(String(line.prefix(200)))
                recent = Array(recent.suffix(6))
                lastShown = CACurrentMediaTime()
                text = caption(line)
                voice.stopSpeaking(at:.immediate)
                remote?.stop()
                if selected > 0 {
                    if let wav = result["wav"] as? String,let bytes = Data(base64Encoded:wav),
                       let audio = try? AVAudioPlayer(data:bytes),audio.play() { remote = audio }
                    else { readVietnamese(line) }
                } else if speak { readVietnamese(line) }
                guard audio else { return }
                DispatchQueue.main.asyncAfter(deadline:.now()+6) {
                    if self.epoch == tag && self.seq == id { self.text = "" }
                }
            } catch {
                guard tag == epoch, id == seq, !Task.isCancelled else { return }
                if audio { text = "Companion không khả dụng · thử lại ở câu sau" }
                else { translateLocally(payload) }
            }
        }
    }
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
        if sendAudio { return }
        output.frameHandler = { [weak self] buffer in self?.frame(buffer) }
    }
    func frame(_ image: CVPixelBuffer) {
        view?.duck = remote?.isPlaying == true || voice.isSpeaking
        let now = CACurrentMediaTime()
        guard !analyzing, now - last >= interval else { return }
        last = now
        analyzing = true
        let rect: CGRect
        if band == 3 { rect = CGRect(x:0,y:0,width:1,height:1) }
        else if band == 4 { rect = CGRect(x:0.02,y:0.08,width:0.96,height:0.84) }
        else { rect = CGRect(x:0.08,y:[0.05,0.375,0.70][band],width:0.84,height:0.25) }
        let quick = fast
        let code = source
        let tag = epoch
        DispatchQueue.global(qos: .utility).async {
            let ocr = VNRecognizeTextRequest()
            ocr.recognitionLevel = quick ? .fast : .accurate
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
            if empty >= 2 && CACurrentMediaTime() - lastShown >= hold {
                seq += 1
                request?.cancel()
                request = nil
                text = ""; pending = ""; previous = ""
            }
            return
        }
        empty = 0
        guard previous != line else { return }
        previous = line
        pending = ""
        if hold == 0 { text = "" }
        if sendText && personalKey {
            if source == "vi" { publish(line) } else { direct(line) }
        } else if sendText, let url = endpoint { submit(url, data: line, audio: false) }
        else { translateLocally(line) }
    }
    private func direct(_ line: String) {
        request?.cancel()
        seq += 1
        let id = seq
        let tag = epoch
        request = Task {
            defer { if tag == epoch && id == seq { request = nil } }
            do {
                try await Task.sleep(nanoseconds: 90_000_000)
                let answer = try await PersonalGemini.translate(line, source: source, game: game,
                                                                recent: Array(recent.suffix(contextSize)))
                guard id == seq, tag == epoch, !Task.isCancelled else { return }
                recent.append(String(answer.prefix(200)))
                recent = Array(recent.suffix(6))
                publish(answer)
            } catch {
                guard id == seq, tag == epoch, !Task.isCancelled else { return }
                translateLocally(line)
            }
        }
    }
    private func translateLocally(_ line: String) {
        if source == "vi" { publish(line) } else { pending = line }
    }
    private func caption(_ result: String) -> String {
        if bilingual && !sendAudio && source != "vi" && previous != result {
            return previous + "\n" + result
        }
        return result
    }
    func publish(_ result: String) {
        text = caption(result)
        lastShown = CACurrentMediaTime()
        if speak || (usesCompanion && selected > 0) { readVietnamese(result) }
    }
    func stop() {
        request?.cancel(); request = nil; remote?.stop(); remote = nil
        recent.removeAll()
        session?.invalidateAndCancel(); session = nil
        empty = 0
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
                Text(live.text).font(.system(size:17*live.fontScale,weight:.semibold)).multilineTextAlignment(.center).lineLimit(4)
                    .accessibilityIdentifier("captions")
                    .padding(8).background(.black.opacity(0.75),in:RoundedRectangle(cornerRadius:8))
            }
        }.padding(.bottom,10).allowsHitTesting(false)
    }
}
