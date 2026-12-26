import SwiftUI
import AVFoundation
import Vision
import Translation
import Network

@MainActor private final class TranslationNetwork {
    static let shared = TranslationNetwork()
    private let monitor = NWPathMonitor()
    private(set) var offline = false
    private init() {
        monitor.pathUpdateHandler = { path in
            let unavailable = path.status == .unsatisfied
            Task { @MainActor in TranslationNetwork.shared.offline = unavailable }
        }
        monitor.start(queue:DispatchQueue(label:"hgh.translation.path"))
    }
}

@MainActor final class Live: ObservableObject {
    static let destinations = ["Tiếng Việt","Tiếng Ả Rập","Tiếng Thái","Tiếng Indonesia","Tiếng Hindi","Tiếng Trung (Giản thể)","Tiếng Trung (Phồn thể)","Tiếng Nhật","Tiếng Hàn"]
    var playStation = false
    private var preferredTarget = UserDefaults.standard.string(forKey:"hgh.psTarget") ?? "Tiếng Việt"
    private var destination: String {
        playStation && sendText && source != "vi" && Self.destinations.contains(preferredTarget) ? preferredTarget : "Tiếng Việt"
    }
    @Published var source = "off"
    @Published var band = 0 { didSet { if band != oldValue { resetScan() } } }
    @Published var videoAspect: CGFloat = 16.0 / 9.0
    var editingScan = false
    private var custom = OcrRegion.defaultBottom
    private let autoTracker = OcrRegion.AutoTracker()
    private var contentBounds = OcrRegion.fullFrame
    private var contentCheckTick = 0
    private var stableHudKey = ""
    private var stableHudSince = 0.0
    private var staticHudCooldown: [String: Double] = [:]
    var scanArea: CGRect {
        if band == 5 { return custom }
        if band < 3, let locked = autoTracker.lockedRegion { return locked }
        return OcrRegion.preset(band: band)
    }
    func confirmScan(_ area: CGRect) {
        custom = OcrRegion.sanitize(area)
        OcrRegion.save(custom, forGame: game)
        autoTracker.reset()
        band = 5
        resetScan()
    }
    func resetToDefaultRegion() {
        OcrRegion.clear(forGame: game)
        custom = OcrRegion.defaultBottom
        autoTracker.reset()
        band = 0
        resetScan()
    }
    func reloadGameRegion(_ gameId: String) {
        autoTracker.reset()
        staticHudCooldown.removeAll()
        stableHudKey = ""; stableHudSince = 0
        if let saved = OcrRegion.loadSaved(forGame: gameId) {
            custom = saved
            if band != 5 { band = 5 } else { resetScan() }
        } else if band == 5 {
            custom = OcrRegion.defaultBottom
            band = 0
        } else {
            resetScan()
        }
    }
    var detected: String { previous.isEmpty ? "Chưa nhận diện được chữ" : previous }
    private var expiry: Task<Void,Never>?
    func setSpeech(_ on:Bool) {
        UserDefaults.standard.set(on,forKey:"hgh.speak")
        speak = on
        if !on {
            waiting.removeAll(); voiceTask?.cancel(); voiceTask = nil
            remote?.stop(); voice.stopSpeaking(at:.immediate)
        }
    }
    func refreshDisplay() {
        let d = UserDefaults.standard
        bilingual = d.bool(forKey:"hgh.bilingual")
        fontScale = d.object(forKey:"hgh.size") as? Double ?? 1
        hold = d.object(forKey:"hgh.hold") as? Double ?? 3
        speed = d.object(forKey:"hgh.speed") as? Double ?? 1
        selected = max(0,min(names.count-1,d.integer(forKey:"hgh.voice")))
        fast = d.bool(forKey:"hgh.fast")
        interval = 1 / Double(max(1,min(10,d.object(forKey:"hgh.scan") as? Int ?? 3)))
        accelerate = d.bool(forKey:"hgh.accelerate")
        emotion = d.object(forKey:"hgh.emotion") as? Bool ?? true
        game = d.string(forKey:"hgh.game") ?? "default"
        preferredTarget = d.string(forKey:"hgh.psTarget") ?? "Tiếng Việt"
        contextSize = max(0, min(10, d.object(forKey:"hgh.context") as? Int ?? 4))
        personalKey = PersonalGemini.configured
        openAIKey = PersonalGemini.openAIConfigured
        groqKey = PersonalGemini.groqConfigured
        let engine = d.string(forKey:"hgh.engine") ?? "local"
        useGroq = engine == "groq"
        useOpenAI = engine == "openai"
        sendText = engine == "gemini" || engine == "openai" || engine == "groq"
        if d.object(forKey:"hgh.speak") != nil { setSpeech(d.bool(forKey:"hgh.speak")) }
    }
    @Published var speak = false
    @Published var text = ""
    @Published var pending = ""
    let sendAudio = false
    @Published var sendText = false
    @Published var useOpenAI = false
    @Published var useGroq = false
    @Published var openAIKey = PersonalGemini.openAIConfigured
    @Published var groqKey = PersonalGemini.groqConfigured
    @Published var bilingual = false
    @Published var game = "default" {
        didSet {
            if oldValue != game {
                reloadGameRegion(game)
                recent.removeAll(); answers.removeAll(); order.removeAll()
                GameDictionary.shared.preload(game: game)
            }
        }
    }
    @Published var personalKey = PersonalGemini.configured
    @Published var fontScale = 1.0
    private var recent: [String] = []
    private var answers = [[String]:String]()
    private var order = [[String]]()
    private var fast = false
    private var interval = 1.0/3.0
    @Published private(set) var older = ""
    private var lastTranslation = ""
    private var clearOlder: Task<Void,Never>?
    private var volume: Float { Float(UserDefaults.standard.object(forKey:"hgh.volume") as? Double ?? 1) }
    private var duration: Double {
        guard hold > 0, UserDefaults.standard.object(forKey:"hgh.adaptiveHold") as? Bool ?? true else { return hold }
        return max(hold,min(8,max(2.5,Double(lastTranslation.count)*0.065)))
    }
    private var hold = 3.0
    private var emotion = true
    private var accelerate = false
    private var quickUntil = 0.0
    private var candidate = ""
    private var reads = 0
    private var waiting = [(String,String)]()
    private var lastShown = 0.0
    private var contextSize = 4
    init() {
        let d = UserDefaults.standard
        game = d.string(forKey:"hgh.game") ?? "default"
        if let saved = OcrRegion.loadSaved(forGame: game) {
            custom = saved
            band = 5
        }
        GameDictionary.shared.preload(game: game)
        let narrate = d.bool(forKey:"hgh.narrate")
        let engine = d.string(forKey:"hgh.engine") ?? "local"
        useGroq = engine == "groq"
        useOpenAI = engine == "openai"
        sendText = engine == "gemini" || engine == "openai" || engine == "groq"
        source = narrate ? "vi" : "en"
        speak = narrate || (d.object(forKey:"hgh.speak") as? Bool ?? true)
        selected = speak ? min(names.count - 1, max(0, d.integer(forKey:"hgh.voice"))) : 0
        speed = d.object(forKey:"hgh.speed") as? Double ?? 1
        bilingual = d.bool(forKey:"hgh.bilingual")
        fontScale = d.object(forKey:"hgh.size") as? Double ?? 1
        fast = d.bool(forKey:"hgh.fast")
        interval = 1.0/Double(max(1,min(10,d.object(forKey:"hgh.scan") as? Int ?? 3)))
        emotion = d.object(forKey:"hgh.emotion") as? Bool ?? true
        accelerate = d.bool(forKey:"hgh.accelerate")
        hold = d.object(forKey:"hgh.hold") as? Double ?? 3
        contextSize = max(0,min(10,d.object(forKey:"hgh.context") as? Int ?? 4))
    }
    func resetScan() {
        if !text.isEmpty { TvSender.shared.send("") }
        seq += 1
        request?.cancel(); request = nil
        expiry?.cancel(); candidate = ""; reads = 0; quickUntil = 0; waiting.removeAll()
        autoTracker.reset(); contentBounds = OcrRegion.fullFrame; contentCheckTick = 0
        stableHudKey = ""; stableHudSince = 0
        voiceTask?.cancel(); voiceTask = nil; remote?.stop(); voice.stopSpeaking(at:.immediate)
        older = ""; lastTranslation = ""; previous = ""; pending = ""; text = ""
        epoch = UUID(); scansInFlight = 0
    }
    private func speechRate(_ tone:EmotionTone,queued:Bool) -> Float {
        var rate = speed
        if accelerate && (queued || voice.isSpeaking || remote?.isPlaying == true) { rate *= 1.2 }
        rate *= Double(tone.rateMul)
        let raw = Float(min(2,rate)) * AVSpeechUtteranceDefaultSpeechRate
        return max(AVSpeechUtteranceMinimumSpeechRate, min(AVSpeechUtteranceMaximumSpeechRate, raw))
    }
    private var lastSpokenNorm = ""
    private var lastSpokenAt = 0.0
    private var analyzingSince = 0.0
    private var lastNonEmptyAt = 0.0

    private static func normalizeForSpeech(_ text:String) -> String {
        text.lowercased().components(separatedBy: CharacterSet.alphanumerics.inverted).filter { !$0.isEmpty }.joined(separator: " ")
    }

    private func configureAudioSession() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .spokenAudio, options: [.mixWithOthers, .duckOthers])
        try? session.setActive(true, options: [])
    }

    private func readVietnamese(_ line:String) {
        let now = CACurrentMediaTime()
        let norm = Self.normalizeForSpeech(line)
        if !norm.isEmpty && norm == lastSpokenNorm && now - lastSpokenAt < 6.0 {
            return
        }
        lastSpokenNorm = norm
        lastSpokenAt = now
        let interrupt = UserDefaults.standard.object(forKey:"hgh.interruptSpeech") as? Bool ?? true
        if !interrupt && voiceTask != nil {
            if waiting.count == 2 { waiting.removeFirst() }
            waiting.append((line,previous))
            return
        }
        waiting.removeAll()
        voiceTask?.cancel()
        playLine(line,original:previous,queued:false)
    }
    private func playLine(_ line:String,original:String,queued:Bool) {
        configureAudioSession()
        let (speech,timbre,overrideVoice) = CharacterTimbre.dialogue(line,source:original,game:game)
        let tone = emotion ? EmotionTone.detect(speech,original:original) : .neutral
        let rate = speechRate(tone,queued:queued)
        voice.stopSpeaking(at:.immediate)
        remote?.stop()
        voiceTask = Task { [weak self] in
            guard let self else { return }
            let audio = await DirectVoice.shared.render(speech,index:self.selected,override:overrideVoice,
                                                        speed:Double(rate/AVSpeechUtteranceDefaultSpeechRate),
                                                        emotion:tone.code,
                                                        gain:Double(self.volume * tone.volumeMul))
            guard !Task.isCancelled else { return }
            audio?.volume = EmotionTone.clamp(self.volume * tone.volumeMul, min:0, max:1)
            if let audio, audio.play() { self.remote = audio }
            else { self.systemSpeech(speech,timbre:timbre,rate:rate,tone:tone) }
            repeat {
                do { try await Task.sleep(nanoseconds:100_000_000) } catch { return }
            } while self.voice.isSpeaking || self.remote?.isPlaying == true
            self.voiceTask = nil
            if self.speak && !self.waiting.isEmpty {
                let next = self.waiting.removeFirst()
                self.playLine(next.0,original:next.1,queued:true)
            }
        }
    }
    private func systemSpeech(_ speech:String, timbre:CharacterTimbre, rate:Float, tone:EmotionTone) {
        let vi = timbre.voice ?? AVSpeechSynthesisVoice(language:"vi-VN") ?? AVSpeechSynthesisVoice()
        let utterance = AVSpeechUtterance(string:speech)
        utterance.voice = vi
        utterance.rate = rate
        utterance.volume = EmotionTone.clamp(volume * tone.volumeMul, min:0, max:1)
        utterance.pitchMultiplier = EmotionTone.clamp(Float(timbre.pitch) * tone.pitchMul, min:0.65, max:1.65)
        remote?.stop()
        voice.stopSpeaking(at:.immediate)
        voice.speak(utterance)
    }
    @Published var selected = 0
    @Published var speed = 1.0
    let names = DirectVoice.names
    private var remote: AVAudioPlayer?
    private var request: Task<Void,Never>?
    private var recentOCR = OCRWindow()
    private var seq = 0
    private var voiceTask: Task<Void,Never>?
    func poll() {
        view?.duck = remote?.isPlaying == true || voice.isSpeaking
    }
    private var last = 0.0
    // Keep OCR retries independent of the translation/session epoch. A slow
    // Vision pass can still finish before its retry, especially on cold start.
    private var scansInFlight = 0
    private var scanSequence = 0
    private var lastDeliveredScan = 0
    private var previous = ""
    private var empty = 0
    private var epoch = UUID()
    var currentEpoch: UUID { epoch }
    private let voice = AVSpeechSynthesizer()
    private weak var view: HGHPlayback?
    func attach(_ output: HGHPlayback) {
        guard source != "off" else { return }
        view = output
        output.frameHandler = { [weak self] buffer in self?.frame(buffer) }
    }
    nonisolated static func detectPixelBufferBounds(_ image: CVPixelBuffer) -> CGRect {
        CVPixelBufferLockBaseAddress(image, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(image, .readOnly) }
        if CVPixelBufferIsPlanar(image) {
            let w = CVPixelBufferGetWidthOfPlane(image, 0)
            let h = CVPixelBufferGetHeightOfPlane(image, 0)
            let stride = CVPixelBufferGetBytesPerRowOfPlane(image, 0)
            guard w >= 32, h >= 32, let base = CVPixelBufferGetBaseAddressOfPlane(image, 0) else { return OcrRegion.fullFrame }
            let bytes = base.assumingMemoryBound(to: UInt8.self)
            return OcrRegion.detectContentBounds(width: w, height: h) { x, y in
                Int(bytes[y * stride + x])
            }
        }
        let w = CVPixelBufferGetWidth(image)
        let h = CVPixelBufferGetHeight(image)
        let stride = CVPixelBufferGetBytesPerRow(image)
        guard w >= 32, h >= 32, stride >= w * 4, let base = CVPixelBufferGetBaseAddress(image) else { return OcrRegion.fullFrame }
        let bytes = base.assumingMemoryBound(to: UInt8.self)
        return OcrRegion.detectContentBounds(width: w, height: h) { x, y in
            let off = y * stride + x * 4
            let b = Int(bytes[off]), g = Int(bytes[off + 1]), r = Int(bytes[off + 2])
            return (r * 77 + g * 150 + b * 29) >> 8
        }
    }
    func frame(_ image: CVPixelBuffer) {
        view?.duck = remote?.isPlaying == true || voice.isSpeaking
        let now = CACurrentMediaTime()
        let tvIdle = TvSender.shared.approved && lastNonEmptyAt > 0 && now - lastNonEmptyAt > 15.0
        let effectiveInterval = tvIdle ? max(interval, 0.65) : interval
        // At most one speculative retry. Do not queue a fresh pixel buffer
        // every few seconds if Vision itself is blocked.
        guard now - last >= effectiveInterval,
              scansInFlight == 0 || (scansInFlight == 1 && now - analyzingSince > 4.5)
        else { return }
        last = now
        let h = CVPixelBufferGetHeight(image)
        guard h > 0 else { return }
        let aspect = CGFloat(CVPixelBufferGetWidth(image)) / CGFloat(h)
        if videoAspect != aspect { videoAspect = aspect }
        guard !editingScan else { return }
        scansInFlight += 1
        scanSequence += 1
        let scanID = scanSequence
        analyzingSince = now
        let isFullOrMenu = (band == 3 || band == 4)
        let userCustom = (band == 5)
        let autoOn = OcrRegion.isAutoDetectEnabled()
        let baseBox = userCustom ? custom : OcrRegion.preset(band: band)
        let scanBox = (!isFullOrMenu && !userCustom)
            ? autoTracker.nextScanBox(autoEnabled: autoOn, userHasCustom: false, baseBox: baseBox)
            : baseBox
        let probing = (!isFullOrMenu && !userCustom && autoTracker.isProbing)
        let checkBounds = (!isFullOrMenu && !userCustom && contentCheckTick % 25 == 0)
        contentCheckTick += 1
        let fallbackBounds = (isFullOrMenu || userCustom) ? OcrRegion.fullFrame : contentBounds
        let quick = fast
        let code = source
        let tag = epoch
        DispatchQueue.global(qos: .userInitiated).async {
            let effectiveBounds = checkBounds ? Self.detectPixelBufferBounds(image) : fallbackBounds
            let mapped = (isFullOrMenu || userCustom) ? scanBox : OcrRegion.mapRect(scanBox, intoContentBounds: effectiveBounds)
            let rect = OcrRegion.toVisionRegionOfInterest(mapped)
            let ocr = VNRecognizeTextRequest()
            ocr.recognitionLevel = quick ? .fast : .accurate
            ocr.regionOfInterest = rect
            if let languages = try? ocr.supportedRecognitionLanguages(),
               let language = languages.first(where: { $0.hasPrefix(code) }) { ocr.recognitionLanguages = [language] }
            do { try VNImageRequestHandler(cvPixelBuffer: image, options: [:]).perform([ocr]) }
            catch { IssueLog.record(.ocr) }
            var blocks: [OcrRegion.DetectedBlock] = []
            for obs in ocr.results ?? [] {
                guard let txt = obs.topCandidates(1).first?.string.trimmingCharacters(in: .whitespacesAndNewlines),
                      !txt.isEmpty else { continue }
                let bb = obs.boundingBox
                let topLeft = CGRect(x: bb.minX, y: max(0, 1 - bb.maxY), width: bb.width, height: bb.height)
                blocks.append(OcrRegion.DetectedBlock(text: txt, rect: topLeft))
            }
            let dlg = OcrRegion.extractDialogue(blocks: blocks, probeMode: probing)
            DispatchQueue.main.async {
                guard tag == self.epoch else { return }
                self.scansInFlight -= 1
                guard scanID > self.lastDeliveredScan else { return }
                self.lastDeliveredScan = scanID
                if checkBounds { self.contentBounds = effectiveBounds }
                if scanID == self.scanSequence && !isFullOrMenu && !userCustom && autoOn {
                    if dlg.text.isEmpty { self.autoTracker.onEmptyFrame() }
                    else { self.autoTracker.onDialogueFound(scannedBox: scanBox, relTop: dlg.minTop, relBottom: dlg.maxBottom) }
                }
                self.update(dlg.text)
            }
        }
    }
    private static func isStaticHudCandidate(_ line: String) -> Bool {
        line.count <= 22 && !line.contains("\n") && !line.contains(".") && !line.contains("?") && !line.contains("!") && !line.contains(":")
    }
    private func trackStaticHud(_ line: String, now: Double) {
        guard band < 3, Self.isStaticHudCandidate(line) else { stableHudKey = ""; stableHudSince = 0; return }
        let key = line.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty else { return }
        if key != stableHudKey { stableHudKey = key; stableHudSince = now; return }
        if now - stableHudSince >= 12.0 {
            if staticHudCooldown.count >= 32, let oldest = staticHudCooldown.min(by: { $0.value < $1.value })?.key {
                staticHudCooldown.removeValue(forKey: oldest)
            }
            staticHudCooldown[key] = now + 45.0
        }
    }
    func update(_ raw: String) {
        let line = OcrRegion.filterHudLines(raw)
        if !line.isEmpty { lastNonEmptyAt = CACurrentMediaTime() }
        if line.isEmpty {
            stableHudKey = ""; stableHudSince = 0
            candidate = ""; reads = 0
            empty += 1
            if empty >= 2 && text.isEmpty && request == nil && pending.isEmpty { previous = "" }
            if !UserDefaults.standard.bool(forKey:"hgh.fixed") && !previous.isEmpty && empty >= 2 && CACurrentMediaTime() >= quickUntil && CACurrentMediaTime() - lastShown >= duration {
                TvSender.shared.send("")
                seq += 1
                request?.cancel()
                request = nil
                older = ""; lastTranslation = ""; text = ""; pending = ""; previous = ""
            }
            return
        }
        let now = CACurrentMediaTime()
        if band < 3 && Self.isStaticHudCandidate(line) {
            let key = line.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
            if let until = staticHudCooldown[key] {
                if now < until { return }
                staticHudCooldown.removeValue(forKey: key)
            }
        }
        empty = 0
        if UserDefaults.standard.bool(forKey:"hgh.progressive") && OCRWindow.normalized(candidate) != OCRWindow.normalized(line) {
            candidate = line
            return
        }
        if OCRWindow.normalized(previous) == OCRWindow.normalized(line) {
            trackStaticHud(line, now: now)
            if reads == 1 && UserDefaults.standard.bool(forKey:"hgh.quickLine") {
                quickUntil = now + 2
            }
            reads = 2
            return
        }
        trackStaticHud(line, now: now)
        reads = 1; quickUntil = 0
        previous = line
        pending = ""
        if hold == 0 { text = "" }
        if source != "vi" && destination == "Tiếng Việt" && GameDictionary.isEnabled {
            request?.cancel()
            let id = game
            seq += 1
            let ticket = seq
            let tag = epoch
            request = Task {
                let hit = await Task.detached(priority:.userInitiated) {
                    GameDictionary.shared.lookup(game:id,text:line)
                }.value
                guard !Task.isCancelled, ticket == seq, tag == epoch, id == game else { return }
                request=nil
                if hit.fullHit {
                    recent.append(String(hit.text.prefix(200)))
                    recent=Array(recent.suffix(contextSize))
                    publish(hit.text)
                } else if sendText && (personalKey || openAIKey || groqKey) {
                    direct(line,partial:hit.partialHit ? hit : nil)
                } else { translateLocally(line) }
            }
            return
        }
        if sendText && (personalKey || openAIKey || groqKey) {
            if source == "vi" { publish(line) } else { direct(line, partial: nil) }
        }
        else { translateLocally(line) }
    }
    private func direct(_ line: String, partial: GameDictionary.LookupResult? = nil) {
        request?.cancel()
        seq += 1
        if destination == "Tiếng Việt" && TranslationNetwork.shared.offline {
            translateLocally(line)
            return
        }
        let id = seq
        let tag = epoch
        let openAI = useOpenAI
        let groq = useGroq
        request = Task {
            guard id == seq, tag == epoch, !Task.isCancelled else { return }
            defer { if tag == epoch && id == seq { request = nil } }
            do {
                let history = Array(recent.suffix(contextSize))
                let model = PersonalGemini.selectedModel(openAI:openAI, groq:groq)
                let key = [groq ? "groq" : openAI ? "openai" : "gemini",game,source,destination,model,DialogueStyle.instruction(game),OCRWindow.normalized(line)]
                let answer: String
                if let stored = answers[key] {
                    answer = stored
                } else {
                    try await Task.sleep(nanoseconds: 90_000_000)
                    guard id == seq, tag == epoch, !Task.isCancelled else { return }
                    let token = key.joined(separator:"\u{1f}")
                    guard recentOCR.reserve(token,at:CACurrentMediaTime()) else {
                        translateLocally(line)
                        return
                    }
                    if let p = partial, p.partialHit {
                        let missingAI = try await PersonalGemini.translate(p.missingTextForAI, source:source, game:game, recent:history, openAI:openAI, groq:groq, destination:destination)
                        if let merged = p.mergeAILines(missingAI) {
                            answer = merged
                            let aiParts = missingAI.components(separatedBy: .newlines)
                            for (i, idx) in p.missingIndices.enumerated() where i < aiParts.count {
                                GameDictionary.shared.learn(game: game, source: p.originalLines[idx], translation: aiParts[i])
                            }
                        } else {
                            throw URLError(.cannotParseResponse)
                        }
                    } else {
                        answer = try await PersonalGemini.translate(line, source:source, game:game, recent:history, openAI:openAI, groq:groq, destination:destination)
                    }
                    guard id == seq, tag == epoch, !Task.isCancelled else { return }
                    recentOCR.success()
                    if order.count >= 64 { answers.removeValue(forKey:order.removeFirst()) }
                    answers[key] = answer
                    order.append(key)
                    if destination == "Tiếng Việt" {
                        GameDictionary.shared.learn(game: game, source: line, translation: answer)
                    }
                }
                guard id == seq, tag == epoch, !Task.isCancelled else { return }
                recent.append(String(answer.prefix(200)))
                recent = Array(recent.suffix(contextSize))
                publish(answer)
            } catch {
                guard id == seq, tag == epoch, !Task.isCancelled else { return }
                recentOCR.failed(at:CACurrentMediaTime())
                IssueLog.record(.ai)
                translateLocally(line)
            }
        }
    }
    private func translateLocally(_ line: String) {
        if destination != "Tiếng Việt" {
            older = ""; lastTranslation = ""; lastShown = CACurrentMediaTime()
            text = line
            TvSender.shared.send("")
        } else if source == "vi" { publish(line) } else { pending = line }
    }
    private func caption(_ result: String) -> String {
        if bilingual && source != "vi" && previous != result {
            return previous + "\n" + result
        }
        return result
    }
    func publish(_ result: String) {
        quickUntil = 0
        clearOlder?.cancel()
        older = UserDefaults.standard.bool(forKey:"hgh.historyLine") && lastTranslation != result ? lastTranslation : ""
        lastTranslation = result
        pending = ""
        text = caption(result)
        expiry?.cancel()
        if UserDefaults.standard.bool(forKey:"hgh.fixed") {
            let seconds = max(2,min(8,hold))
            expiry = Task { [weak self] in
                do { try await Task.sleep(nanoseconds:UInt64(seconds*1e9)) } catch { return }
                guard let self else { return }
                self.text = ""; self.older = ""; self.lastTranslation = ""
                if self.empty >= 2 { self.previous = "" }
                TvSender.shared.send("")
            }
        }
        TvSender.shared.send(text,previous:older)
        if !older.isEmpty {
            clearOlder = Task { [weak self] in
                try? await Task.sleep(nanoseconds:3_000_000_000)
                if !Task.isCancelled { self?.older = "" }
            }
        }
        lastShown = CACurrentMediaTime()
        if speak && destination == "Tiếng Việt" { readVietnamese(result) }
    }
    func stop() {
        if !text.isEmpty { TvSender.shared.send("") }
        request?.cancel(); request = nil; remote?.stop(); remote = nil
        recent.removeAll()
        answers.removeAll(); order.removeAll()
        expiry?.cancel(); candidate = ""; reads = 0; quickUntil = 0; waiting.removeAll()
        voiceTask?.cancel(); voiceTask = nil
        empty = 0
        epoch = UUID()
        view?.frameHandler = nil
        view?.duck = false
        voice.stopSpeaking(at:.immediate)
        older = ""; lastTranslation = ""; text = ""; pending = ""; previous = ""; scansInFlight = 0
    }
}

struct LiveOutput: View {
    @ObservedObject var live: Live
    @AppStorage("hgh.position") private var position = 2
    @AppStorage("hgh.caption.bg") private var bg = 0
    @AppStorage("hgh.caption.opacity") private var opacity = 0.75
    var pinTop = false
    var body: some View {
        VStack(spacing: 6) {
            if !pinTop && position != 0 { Spacer(minLength:0) }
            content
            if pinTop || position != 2 { Spacer(minLength:0) }
        }
        .padding(pinTop ? .top : .bottom, 10)
        .allowsHitTesting(false)
    }
    @ViewBuilder private var content: some View {
        if !live.pending.isEmpty {
            if #available(iOS 18.0, *) {
                let line = live.pending
                let expectedEpoch = live.currentEpoch
                Color.clear.frame(height: 1).id("\(expectedEpoch.uuidString)-\(line)")
                    .translationTask(source: Locale.Language(identifier:live.source),target:Locale.Language(identifier:"vi")) { session in
                        do {
                            let availability = LanguageAvailability()
                            let status = await availability.status(from:Locale.Language(identifier:live.source),to:Locale.Language(identifier:"vi"))
                            guard live.currentEpoch == expectedEpoch && live.pending == line else { return }
                            guard case .installed = status else {
                                IssueLog.record(.local)
                                live.pending = ""
                                live.text = line
                                return
                            }
                            let answer = try await session.translate(line)
                            if live.currentEpoch == expectedEpoch && live.pending == line { live.publish(answer.targetText) }
                        } catch {
                            if live.currentEpoch == expectedEpoch && live.pending == line {
                                live.pending = ""
                                IssueLog.record(.local)
                                live.text = line
                            }
                        }
                    }
            } else { CaptionText(line:live.pending,scale:live.fontScale).background(.black.opacity(0.75)) }
        }
        if !live.text.isEmpty {
            VStack(spacing:4) {
                if !live.older.isEmpty { CaptionText(line:live.older,scale:live.fontScale*0.75) }
                CaptionText(line:live.text,scale:live.fontScale).accessibilityIdentifier("captions")
            }
                .padding(8).background(Color(uiColor(bg)).opacity(opacity),in:RoundedRectangle(cornerRadius:8))
        }
    }
}
