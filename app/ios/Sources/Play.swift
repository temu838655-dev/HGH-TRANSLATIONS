import SwiftUI
import Security
import GameController
import Network

private enum Vault {
    static func query(_ name: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: "vn.hgh.remoteplay", kSecAttrAccount as String: name]
    }
    static func save(_ bytes: Data, for name: String) -> Bool {
        let key = query(name)
        let values: [String: Any] = [kSecValueData as String: bytes,
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly]
        let status = SecItemUpdate(key as CFDictionary, values as CFDictionary)
        if status == errSecItemNotFound {
            return SecItemAdd(key.merging(values) { _, v in v } as CFDictionary, nil) == errSecSuccess
        }
        return status == errSecSuccess
    }
    static func read(_ name: String) -> Data? {
        var key = query(name)
        key[kSecReturnData as String] = true
        var value: CFTypeRef?
        guard SecItemCopyMatching(key as CFDictionary, &value) == errSecSuccess else { return nil }
        return value as? Data
    }
}

private struct Monitor: UIViewRepresentable {
    let surface: HGHPlayback
    func makeUIView(context: Context) -> HGHPlayback { surface }
    func updateUIView(_ view: HGHPlayback, context: Context) {}
}

@MainActor final class PSPlayer: NSObject, ObservableObject {
    let surface = HGHPlayback(frame: .zero)
    let live: Live = {
        let instance = Live()
        instance.playStation = true
        let eng = UserDefaults.standard.string(forKey:"hgh.engine") ?? "local"
        instance.useGroq = eng == "groq"
        instance.useOpenAI = eng == "openai"
        if instance.useGroq || instance.useOpenAI || eng == "gemini" {
            instance.sendText = true
            instance.openAIKey = PersonalGemini.openAIConfigured
            instance.groqKey = PersonalGemini.groqConfigured
        }
        return instance
    }()
    @Published var message = "Bật Remote Play và chọn Liên kết thiết bị trên console."
    @Published var hasPicture = false
    @Published var active = false
    @Published var busy = false
    @Published private(set) var pairedAddress: String?
    var muted = false
    var padProfile = PadProfile()
    var touch: Int32 = 0
    var leftStick = CGPoint.zero
    var rightStick = CGPoint.zero
    private var link: CADisplayLink?
    private var handle: OpaquePointer?
    private var sample: Data?
    func preview() {
        guard let url = Bundle.main.url(forResource:"sample",withExtension:"h264"),
              let frame = try? Data(contentsOf:url) else { message = "Thiếu mẫu H.264"; return }
        sample = frame
        live.sendText = false
        live.source = "vi"
        live.band = 0
        live.attach(surface)
        active = true
        link?.invalidate()
        link = CADisplayLink(target:self,selector:#selector(tick))
        link?.preferredFramesPerSecond = 15
        link?.add(to:.main,forMode:.common)
    }
    private var ticket = UUID()
    private var picture = [UInt8](repeating: 0, count: 2097152)
    private var pcm = [UInt8](repeating: 0, count: 23040)
    private var lastFrame = Date()
    private let io = DispatchQueue(label: "vn.hgh.play")
    var routes: [String] = []
    var autoRetry = true
    private var attempt = 0
    private var retry: ((HGHProfile?) -> Void)?
    func wake(ip: String, ps5: Bool) {
        guard let key = Vault.read((ps5 ? "PS5:" : "PS4:") + ip),key.count == 32 else { message = "Hãy ghép máy trước"; return }
        io.async {
            let ok = hgh_wake(ip, ps5 ? 1 : 0, Array(key))
            DispatchQueue.main.async { self.message = ok == 1 ? "Đã gửi lệnh đánh thức" : "Không gửi được lệnh" }
        }
    }
    func resetRoute() { attempt = 0; retry = nil }
    private func disconnected() {
        let resume = retry
        let profile = handle.map { hgh_recommend($0) }
        stop()
        message = "Không nhận được hình từ PlayStation. Kiểm tra máy và kết nối mạng."
        guard let resume, autoRetry, attempt < 4 else { return }
        let seconds = 1 << attempt
        attempt += 1
        let id = ticket
        busy = true
        message = "Nối lại sau \(seconds) giây…"
        DispatchQueue.main.asyncAfter(deadline:.now() + .seconds(seconds)) {
            if self.ticket == id { self.busy = false; resume(profile) }
        }
    }
    func begin(ip: String, ps5: Bool, account: String, pin: String, pairing: Bool, height: Int, fps: Int, kbps: Int, previous: HGHProfile? = nil) {
        link?.invalidate()
        link = nil
        var addr = in_addr()
        guard inet_pton(AF_INET, ip, &addr) == 1 else { message = "Nhập IPv4 hợp lệ"; return }
        guard kbps == 0 || (1000...50000).contains(kbps) else { message = "Bitrate từ 1000 đến 50000"; return }
        let name = (ps5 ? "PS5:" : "PS4:") + ip
        let id = UUID()
        ticket = id
        let model: Int32 = ps5 ? 1 : 0
        if pairing {
            pairedAddress = nil
            guard let data = Data(base64Encoded: account), data.count == 8, pin.utf8.count == 8,
                  pin.utf8.allSatisfy({ (48...57).contains($0) }), let code = UInt32(pin)
            else { message = "Cần Account ID Base64 8 byte và PIN 8 số"; return }
            busy = true
            message = "Đang ghép…"
            io.async {
                var result = [UInt8](repeating: 0, count: 32)
                let ok = hgh_pair(ip, model, Array(data), code, &result)
                let bytes = Data(result)
                DispatchQueue.main.async {
                    guard self.ticket == id else { return }
                    self.busy = false
                    let saved = ok == 1 && Vault.save(bytes, for: name)
                    self.message = saved ? "Đã ghép máy" : "Ghép không thành công"
                    if saved { self.pairedAddress = ip }
                }
            }
        } else {
            if live.sendText && !["vi","off"].contains(live.source) {
                let hasKey = PersonalGemini.configured || PersonalGemini.openAIConfigured || PersonalGemini.groqConfigured
                if !hasKey || PersonalGemini.selectedModel(openAI: live.useOpenAI, groq: live.useGroq).isEmpty {
                    let providerName = live.useGroq ? "Groq" : live.useOpenAI ? "OpenAI" : "Gemini"
                    message = "Kiểm tra khóa và chọn model " + providerName
                    return
                }
            }
            guard let data = Vault.read(name), data.count == 32 else { message = "Hãy ghép máy trước"; return }
            let hosts = [ip] + routes.filter { !$0.isEmpty }
            guard hosts.allSatisfy({ $0.count <= 253 && $0.range(of:"^[a-zA-Z0-9.-]+$", options:.regularExpression) != nil }) else { message = "Địa chỉ phải là IPv4 hoặc tên miền"; return }
            let route = hosts[attempt % hosts.count]
            retry = { [weak self] profile in
                self?.begin(ip:ip,ps5:ps5,account:"",pin:"",pairing:false,height:height,fps:fps,kbps:kbps,previous:profile ?? previous)
            }
            let adaptive = kbps == 0 ? previous : nil
            let nextHeight = min(Int32(height), adaptive?.height ?? Int32(height))
            let nextFps = min(Int32(fps), adaptive?.fps ?? Int32(fps))
            let nextRate = adaptive?.kbps ?? Int32(kbps)
            busy = true
            message = "Đang kết nối…"
            io.async {
                let ptr = hgh_open(route, model, Array(data), nextHeight, nextFps, nextRate)
                DispatchQueue.main.async {
                    guard self.ticket == id else { self.io.async { hgh_close(ptr) }; return }
                    self.busy = false
                    guard let ptr else { self.disconnected(); return }
                    self.handle = ptr
                    self.live.attach(self.surface)
                    self.active = true
                    self.lastFrame = Date()
                    self.startPing(host: route)
                    self.link = CADisplayLink(target: self, selector: #selector(self.tick))
                    self.link?.add(to: .main, forMode: .common)
                }
            }
        }
    }
    @Published var pingMs: Int? = nil
    private var pingTimer: Timer?
    private var chordLatched = false

    private func startPing(host: String) {
        stopPing()
        let measure: () -> Void = { [weak self] in
            guard let self, self.active else { return }
            let start = Date()
            let conn = NWConnection(host: NWEndpoint.Host(host), port: NWEndpoint.Port(rawValue: 9295)!, using: .tcp)
            var done = false
            let finish: (Int?) -> Void = { ms in
                guard !done else { return }
                done = true
                conn.cancel()
                DispatchQueue.main.async { self.pingMs = ms }
            }
            conn.stateUpdateHandler = { state in
                switch state {
                case .ready:
                    finish(max(1, Int(Date().timeIntervalSince(start) * 1000)))
                case .failed(_):
                    let dt = Int(Date().timeIntervalSince(start) * 1000)
                    finish(dt < 900 ? max(1, dt) : nil)
                default: break
                }
            }
            conn.start(queue: self.io)
            self.io.asyncAfter(deadline: .now() + 1.2) { finish(nil) }
        }
        measure()
        pingTimer = Timer.scheduledTimer(withTimeInterval: 4.0, repeats: true) { _ in measure() }
    }
    private func stopPing() {
        pingTimer?.invalidate()
        pingTimer = nil
        pingMs = nil
    }
    @objc private func tick() {
        if let sample { surface.showFrame(sample); return }
        guard let ptr = handle else { return }
        var mask = touch
        var lx: Int32 = 0, ly: Int32 = 0, rx: Int32 = 0, ry: Int32 = 0, lt: Int32 = 0, rt: Int32 = 0
        if let g = GCController.controllers().first?.extendedGamepad {
            let chord = g.leftThumbstickButton?.isPressed == true && g.rightThumbstickButton?.isPressed == true
            if chord && !chordLatched {
                chordLatched = true
                live.band = (live.band == 3 ? 0 : 3)
            } else if !chord {
                chordLatched = false
            }
            var physical: Int32 = 0
            let pad = (g as? GCDualSenseGamepad)?.touchpadButton ?? (g as? GCDualShockGamepad)?.touchpadButton
            let controls: [GCControllerButtonInput?] = [g.buttonA,g.buttonB,g.buttonX,g.buttonY,
                g.dpad.left,g.dpad.right,g.dpad.up,g.dpad.down,g.leftShoulder,g.rightShoulder,
                g.leftThumbstickButton,g.rightThumbstickButton,g.buttonMenu,g.buttonOptions,pad,g.buttonHome]
            for (i,b) in controls.enumerated() where b?.isPressed == true { physical |= 1 << i }
            mask |= pad_buttons(physical,padProfile.mapping,padProfile.chords ? 1 : 0)
            lx = padProfile.axis(g.leftThumbstick.xAxis.value)
            ly = padProfile.axis(-g.leftThumbstick.yAxis.value)
            rx = padProfile.axis(g.rightThumbstick.xAxis.value)
            ry = padProfile.axis(-g.rightThumbstick.yAxis.value)
            lt = Int32(g.leftTrigger.value * 255)
            rt = Int32(g.rightTrigger.value * 255)
        }
        if leftStick != .zero { lx = Int32(leftStick.x*32767); ly = Int32(leftStick.y*32767) }
        if rightStick != .zero { rx = Int32(rightStick.x*32767); ry = Int32(rightStick.y*32767) }
        if touch & 65536 != 0 { lt = 255 }
        if touch & 131072 != 0 { rt = 255 }
        hgh_input(ptr,mask & 65535,lx,ly,rx,ry,lt,rt)
        live.poll()
        for _ in 0..<6 {
            let n = hgh_read(ptr,1,&pcm,23040)
            if n < 0 { disconnected(); return }
            if n == 0 { break }
            if !muted { surface.playPCM(Data(pcm.prefix(Int(n)))) }
        }
        for _ in 0..<3 {
            let n = hgh_read(ptr,0,&picture,2097152)
            if n < 0 { disconnected(); return }
            if n == 0 { break }
            lastFrame = Date()
            surface.showFrame(Data(picture.prefix(Int(n))))
            if !hasPicture { hasPicture = true }
        }
        if Date().timeIntervalSince(lastFrame) > 15 { disconnected() }
    }
    func stop() {
        stopPing()
        retry = nil
        sample = nil
        ticket = UUID()
        link?.invalidate(); link = nil
        if let ptr = handle {
            hgh_input(ptr,0,0,0,0,0,0,0)
            io.async { hgh_close(ptr) }
        }
        handle = nil
        live.stop()
        surface.halt()
        touch = 0
        leftStick = .zero; rightStick = .zero
        busy = false
        hasPicture = false
        active = false
        message = "Đã kết thúc phiên"
    }
}

struct PlayView: View {
    @Environment(\.dismiss) var dismiss
    @Environment(\.scenePhase) var phase
    @StateObject private var player = PSPlayer()
    @State var ip: String
    var translateNow = false
    var autoStart = false
    @State private var startedTranslation = false
    @AppStorage("hgh.ps5") private var ps5 = true
    @State private var account = ""
    @State private var code = ""
    @State private var quality = { let value = UserDefaults.standard.integer(forKey:"hgh.connect.quality"); return value == 0 ? 720 : value }()
    @State private var fps = { let value = UserDefaults.standard.integer(forKey:"hgh.connect.fps"); return value == 0 ? 30 : value }()
    @State private var showPad = true
    @State private var landscape = false
    @AppStorage("hgh.connect.padAlpha") private var padAlpha = 55.0
    @State private var bitrate = { let mbps = UserDefaults.standard.integer(forKey:"hgh.connect.bitrate"); return mbps > 0 ? String(mbps * 1000) : "" }()
    private static func savedRoute(_ key: String) -> String {
        let settings = UserDefaults.standard
        guard settings.string(forKey:"hgh.connect.location") != "home" else { return "" }
        return settings.string(forKey:"hgh.connect." + key) ?? ""
    }
    @State private var wan = PlayView.savedRoute("wan")
    @State private var mesh = PlayView.savedRoute("vpn")
    @State private var autoRetry = true
    func connect(_ pairing: Bool) {
        player.padProfile = PadProfile.load(player.live.game)
        player.resetRoute()
        player.routes = [wan,mesh]
        player.autoRetry = autoRetry
        player.begin(ip: ip, ps5: ps5, account: account, pin: code, pairing: pairing,
                     height: quality, fps: fps, kbps: bitrate.isEmpty ? 0 : Int(bitrate) ?? -1)
        code = ""
    }
    @State private var editingScan = false
    @State private var draft = CGRect.zero
    @State private var showCaptions = true
    @State private var zoom = false
    @State private var dim = false
    @State private var muted = false
    private func releasePad() {
        player.touch = 0
        player.leftStick = .zero
        player.rightStick = .zero
    }

    private func monitor(portrait: Bool) -> some View {
        ZStack {
            Monitor(surface:player.surface)
                .allowsHitTesting(false)
                .scaleEffect(zoom ? 1.25 : 1)
                .overlay(Color.black.opacity(dim ? 0.28 : 0).allowsHitTesting(false))
            LiveOutput(live:player.live)
                .padding(.horizontal,portrait || !showPad ? 8 : 115)
                .opacity(showCaptions ? 1 : 0)
        }
        .clipped()
    }

    private var tools: some View {
        GoldPlayBar(player:player,live:player.live,landscape:$landscape,showPad:$showPad,
                    showCaptions:$showCaptions,zoom:$zoom,dim:$dim,muted:$muted,release:releasePad,
                    editScan: {
                        releasePad()
                        draft = player.live.scanArea
                        player.live.editingScan = true
                        player.live.resetScan()
                        editingScan = true
                    })
            .frame(maxWidth:430)
    }

    private func upright(_ size: CGSize) -> some View {
        let height = min(size.width * 9 / 16, size.height * 0.4)
        return VStack(spacing:8) {
            monitor(portrait:true)
                .frame(height:height)
                .clipShape(RoundedRectangle(cornerRadius:18))
                .overlay(RoundedRectangle(cornerRadius:18).stroke(.orange.opacity(0.36)))
            tools.zIndex(2)
            if showPad {
                GoldPad(player:player,portrait:true)
                    .frame(maxWidth:540,maxHeight:495)
                    .padding(.vertical,6)
            }
        }
        .padding(.horizontal,8)
        .frame(width:size.width,height:size.height,alignment:showPad ? .top : .center)
        .background(RadialGradient(colors:[Color(red:0.14,green:0.10,blue:0.08),.black],
                                   center:.bottom,startRadius:0,endRadius:440))
    }

    @State private var toolbarCollapsed = false
    @State private var bubblePosition: CGPoint = .zero
    @State private var bubblePlaced = false
    @State private var bubbleDragging = false
    @State private var collapseWork: DispatchWorkItem?

    private func scheduleToolbarCollapse() {
        collapseWork?.cancel()
        let work = DispatchWorkItem {
            withAnimation(.spring(response: 0.28, dampingFraction: 0.8)) {
                toolbarCollapsed = true
            }
        }
        collapseWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 5.0, execute: work)
    }

    private func expandLandscapeToolbar() {
        withAnimation(.spring(response: 0.26, dampingFraction: 0.78)) {
            toolbarCollapsed = false
        }
        scheduleToolbarCollapse()
    }

    private var sideways: some View {
        GeometryReader { geo in
            ZStack(alignment:.top) {
                monitor(portrait:false)
                if showPad {
                    GoldPad(player:player,portrait:false)
                        .padding(.horizontal,6)
                        .padding(.top,52)
                        .padding(.bottom,5)
                        .opacity(max(0.15, min(1.0, padAlpha / 100.0)))
                }
                if !toolbarCollapsed {
                    VStack(spacing:6) {
                        tools
                        if showPad { GoldPad(player:player,portrait:false).utilityKeys }
                    }
                    .padding(.top,3)
                    .transition(.opacity.combined(with: .scale(scale: 0.92, anchor: .top)))
                    .simultaneousGesture(TapGesture().onEnded { scheduleToolbarCollapse() })
                } else {
                    Image("HGHMark").resizable().scaledToFill()
                        .frame(width:44,height:44)
                        .clipShape(Circle())
                        .padding(3)
                        .background(Color(red:0.04,green:0.04,blue:0.06).opacity(0.86),in:Circle())
                        .overlay(Circle().stroke(Color(red:0.91,green:0.80,blue:0.58),lineWidth:1.5))
                        .shadow(color:.black.opacity(0.5),radius:8,x:0,y:4)
                        .opacity(bubbleDragging ? 0.98 : 0.48)
                        .position(bubblePlaced ? bubblePosition : CGPoint(x: geo.size.width - 34, y: 84))
                        .gesture(
                            DragGesture(minimumDistance: 6)
                                .onChanged { value in
                                    bubbleDragging = true
                                    bubblePlaced = true
                                    let x = min(max(28, value.location.x), geo.size.width - 28)
                                    let y = min(max(36, value.location.y), geo.size.height - 36)
                                    bubblePosition = CGPoint(x: x, y: y)
                                }
                                .onEnded { value in
                                    bubbleDragging = false
                                    let snapX = value.location.x < geo.size.width / 2 ? 34 : geo.size.width - 34
                                    let clampedY = min(max(36, value.location.y), geo.size.height - 36)
                                    withAnimation(.spring(response: 0.3, dampingFraction: 0.78)) {
                                        bubblePosition = CGPoint(x: snapX, y: clampedY)
                                    }
                                }
                        )
                        .onTapGesture { expandLandscapeToolbar() }
                        .accessibilityLabel("Mở thanh công cụ")
                        .transition(.scale(scale: 0.6).combined(with: .opacity))
                }
            }
            .onAppear {
                toolbarCollapsed = false
                if !bubblePlaced {
                    bubblePosition = CGPoint(x: geo.size.width - 34, y: 84)
                    bubblePlaced = true
                }
                scheduleToolbarCollapse()
            }
            .onDisappear {
                collapseWork?.cancel()
                toolbarCollapsed = false
            }
        }
    }

    private var scanEditor: some View {
        VStack(spacing:4) {
            Monitor(surface:player.surface)
                .overlay { ScanEditor(draft:$draft,live:player.live) }
            HStack {
                Button("Đặt lại") { draft = OcrRegion.defaultBottom }
                Button("Hủy") { finishScan(false) }.buttonStyle(.bordered)
                Spacer()
                Text("Kéo khung để di chuyển, kéo góc vàng để đổi cỡ.")
                    .font(.caption).multilineTextAlignment(.center)
                Spacer()
                Button("Xong") { finishScan(true) }.buttonStyle(.borderedProminent)
            }.padding(.horizontal,8)
        }
    }

    private func finishScan(_ save: Bool) {
        if save { player.live.confirmScan(draft) }
        player.live.editingScan = false
        editingScan = false
    }

    @State private var panel: SettingsPage?
    @State private var darkScreen = false
    @State private var savedBrightness: CGFloat = 0.5
    private func restoreBrightness() {
        if darkScreen { UIScreen.main.brightness = savedBrightness; darkScreen = false }
    }
    private func key(_ title:String,_ symbol:String) -> some View {
        VStack(spacing:5) {
            Image(systemName:symbol).font(.title3)
            Text(title).font(.caption.bold()).lineLimit(1).minimumScaleFactor(0.75)
        }.frame(maxWidth:.infinity,minHeight:54).contentShape(Rectangle())
    }
    @State private var showingFrame = false
    @State private var tvTab = false
    @AppStorage("hgh.progressive") private var progressive = false
    @AppStorage(OcrRegion.prefAutoDetect) private var autoDetectRoi = true
    @AppStorage("hgh.game") private var currentGame = "default"
    @AppStorage("hgh.tv.size") private var tvScale = 1.0
    private var frameTools: some View {
        Button { showingFrame = true } label: { key("Khung","crop") }
            .sheet(isPresented:$showingFrame,onDismiss:{ player.live.refreshDisplay() }) {
                NavigationStack {
                    Form {
                        Picker("Chỉnh khung",selection:$tvTab) {
                            Text("Chỉnh khung").tag(false)
                            Text("Hiển thị trên TV").tag(true)
                        }.pickerStyle(.segmented)
                        if tvTab {
                            Section("Hiển thị trên TV") {
                                Text(TvSender.shared.approved ? "Đã ghép TV" : "Chưa ghép TV. Tùy chỉnh vẫn được lưu.")
                                Text("Cỡ chữ · \(Int((tvScale*100).rounded()))%")
                                Slider(value:$tvScale,in:0.5...2,step:0.05)
                                Button("Hiển thị thử") { TvSender.shared.send("HGH Translator · Xin chào, đây là phụ đề mẫu.") }
                                    .disabled(!TvSender.shared.approved)
                                NavigationLink("Cài đặt TV") { HGHSettings(page:.tv, embedded:true) }
                                NavigationLink("Kiểu phụ đề") { HGHSettings(page:.captions, embedded:true) }
                            }
                        } else {
                            Section("Vùng phụ đề") {
                                if !player.hasPicture { Text("Chưa có hình từ PlayStation.") }
                                Button("Kéo và thay đổi cỡ khung") {
                                    showingFrame = false
                                    draft = player.live.scanArea
                                    player.live.editingScan = true
                                    player.live.resetScan()
                                    editingScan = true
                                }.disabled(!player.hasPicture)
                                Button("Đặt lại vùng OCR mặc định (90% × 30%)") {
                                    player.live.resetToDefaultRegion()
                                }
                                Toggle("Tự động tìm vị trí phụ đề", isOn: $autoDetectRoi)
                                Text("Mặc định rộng 90%, cao 30% (cách đáy 5%), tự bù viền đen và lưu riêng theo từng game.").font(.footnote)
                            }
                            Section("Chữ đọc được trong khung") {
                                Text(player.live.detected)
                                Toggle("Chữ hiện dần",isOn:$progressive)
                                Text("Chờ hai lần đọc trùng nhau trước khi dịch.").font(.footnote)
                                NavigationLink("Nhận diện chữ") { HGHSettings(page:.recognition, embedded:true) }
                            }
                        }
                    }.scrollContentBackground(.hidden).background(Color(red:0.03,green:0.13,blue:0.25))
                    .navigationTitle("Chỉnh khung")
                    .toolbar { Button("Xong") { showingFrame = false } }
                }.tint(.yellow).presentationDetents([.large])
            }
    }
    private var voiceTools: some View {
        Menu {
            Button("Giọng nhân vật") { panel = .profiles }
            Button(player.muted ? "Bật tiếng game trên điện thoại" : "Tắt tiếng game trên điện thoại") {
                muted.toggle(); player.muted = muted
            }
            Text("Chưa hỗ trợ đọc trên loa TV")
            Button("Đọc trên điện thoại") { player.live.setSpeech(true) }
            Button("Tắt đọc") { player.live.setSpeech(false) }
            Button("Cài đặt giọng đọc") { panel = .voice }
        } label: { key("Giọng","speaker.wave.2") }
    }
    private var translationTools: some View {
        HStack(spacing:0) {
            frameTools
            Button { panel = .captions } label: { key("Chữ","textformat.size") }
            Button { panel = .tv } label: { key("TV","tv") }
            voiceTools
            Button {
                savedBrightness = UIScreen.main.brightness
                UIScreen.main.brightness = 0.01
                darkScreen = true
            } label: { key("Tắt màn","moon") }
            Button { panel = .hub } label: { key("Cài đặt","gearshape") }
        }.foregroundStyle(Color.yellow).padding(6)
            .background(Color(red:0.06,green:0.19,blue:0.34),in:RoundedRectangle(cornerRadius:22))
    }
    private var tvSession: some View {
        VStack(spacing:10) {
            HStack {
                Button { dismiss() } label: { Image(systemName:"chevron.left").frame(width:44,height:44) }
                Button(GameProfiles.title(currentGame)) { panel = .catalog }.lineLimit(1)
                Spacer()
                Menu("Vùng quét") {
                    Button("Khôi phục mặc định (90% × 30%)"){ player.live.resetToDefaultRegion() }
                    Button("Phụ đề dưới"){ player.live.band = 0 }
                    Button("Giữa"){ player.live.band = 1 }
                    Button("Trên"){ player.live.band = 2 }
                    Button("Toàn màn hình"){ player.live.band = 3 }
                    Button("Menu"){ player.live.band = 4 }
                }
                if let ms = player.pingMs {
                    Text("● \(ms)ms").font(.caption2.monospacedDigit().bold())
                        .foregroundStyle(ms <= 30 ? Color.green : ms <= 75 ? Color.yellow : Color.red)
                }
                Text((player.hasPicture ? "● " : "○ ") + (ps5 ? "PS5" : "PS4")).font(.caption.bold())
            }.padding(.trailing,10).foregroundStyle(.white)
            ZStack {
                if player.active { monitor(portrait:true).opacity(player.hasPicture ? 1 : 0) }
                if !player.hasPicture {
                    ScrollView {
                        VStack(spacing:14) {
                            Image("HGHMark").resizable().scaledToFill().frame(width:64,height:64)
                                .clipShape(RoundedRectangle(cornerRadius:16,style:.continuous))
                                .overlay(RoundedRectangle(cornerRadius:16,style:.continuous).stroke(Color(red:0.85,green:0.71,blue:0.46).opacity(0.38),lineWidth:0.8))
                            if player.busy || player.active {
                                ProgressView().tint(Color(red:0.85,green:0.71,blue:0.46))
                                Text(player.active ? "Đang chờ hình…" : player.message).font(.headline)
                            } else {
                                Text(player.message).font(.headline)
                                Text("Kiểm tra Wi-Fi, địa chỉ máy và quyền Mạng cục bộ.").font(.callout)
                                Button("Thử lại") { connect(false) }.buttonStyle(.borderedProminent)
                                Button("Đổi máy hoặc ghép nối") { dismiss() }
                            }
                        }.padding(20).frame(maxWidth:.infinity)
                            .background(.ultraThinMaterial,in:RoundedRectangle(cornerRadius:24))
                    }.frame(maxHeight:330).padding(.horizontal,18)
                }
            }.frame(maxWidth:.infinity,maxHeight:.infinity)
            if !player.hasPicture { Text("Đang đợi câu thoại…").padding(12) }
            translationTools
        }.padding(10).background(Color(red:0.02,green:0.08,blue:0.18).ignoresSafeArea())
        .overlay {
            if darkScreen {
                Color.black.ignoresSafeArea().onTapGesture { restoreBrightness() }.accessibilityLabel("Chạm để bật lại")
            }
        }
        .sheet(item:$panel,onDismiss:{ player.live.refreshDisplay() }) { item in HGHSettings(page:item) }
    }

    private var gameplay: some View {
        GeometryReader { proxy in
            let portrait = proxy.size.height > proxy.size.width
            Group {
                if editingScan { scanEditor }
                else if portrait { upright(proxy.size) }
                else { sideways }
            }
            .onChange(of:portrait) { _ in releasePad() }
        }
        .background(Color.black.ignoresSafeArea())
        .onAppear {
            muted = false
            player.muted = false
            showCaptions = true
            DisplayPolicy.apply(landscape:landscape)
        }
        .onDisappear { finishScan(false); releasePad(); DisplayPolicy.apply(landscape:false) }
    }

    var body: some View {
        ZStack {
            if translateNow {
                if editingScan { scanEditor }
                else { tvSession }
            } else if player.active {
                gameplay
            } else if autoStart {
                VStack(spacing:16) {
                    Image("HGHMark").resizable().scaledToFill().frame(width:64,height:64)
                        .clipShape(RoundedRectangle(cornerRadius:16,style:.continuous))
                        .overlay(RoundedRectangle(cornerRadius:16,style:.continuous).stroke(Color(red:0.85,green:0.71,blue:0.46).opacity(0.42),lineWidth:1))
                    if player.busy {
                        ProgressView().tint(Color(red:0.85,green:0.71,blue:0.46))
                    }
                    Text(player.busy ? "Đang kết nối tới \(ps5 ? "PS5" : "PS4")…" : player.message)
                        .font(.headline).foregroundStyle(.white).multilineTextAlignment(.center)
                        .padding(.horizontal,24)
                    HStack(spacing:12) {
                        if !player.busy {
                            Button("Thử lại") { connect(false) }.buttonStyle(.borderedProminent).foregroundStyle(.black)
                        }
                        Button("Quay lại") { dismiss() }.buttonStyle(.bordered)
                    }
                }
                .frame(maxWidth:.infinity,maxHeight:.infinity)
                .background(Color(red:0.035,green:0.035,blue:0.047).ignoresSafeArea())
            } else {
                NavigationStack {
                    Form {
                        Button("Thử H.264 và Vietsub") { landscape = false; player.preview() }
                        GameOrientation(landscape: $landscape)
                        Text(player.message).foregroundColor(.mint)
                        TextField("IPv4", text: $ip).keyboardType(.decimalPad)
                        Picker("Console",selection:$ps5) { Text("PS5").tag(true); Text("PS4").tag(false) }.pickerStyle(.segmented)
                        TextField("PSN Account ID · Base64", text:$account).textInputAutocapitalization(.never).autocorrectionDisabled()
                        SecureField("Mã liên kết 8 số",text:$code).keyboardType(.numberPad)
                        Button("Ghép và lưu vào Keychain") { connect(true) }
                        Button("Đánh thức qua LAN") { player.wake(ip:ip,ps5:ps5) }
                        TextField("WAN / DDNS của console đã ghép",text:$wan).textInputAutocapitalization(.never).autocorrectionDisabled()
                        TextField("Địa chỉ qua VPN riêng",text:$mesh).textInputAutocapitalization(.never).autocorrectionDisabled()
                        Toggle("Nối lại qua LAN → WAN → VPN",isOn:$autoRetry)
                        Picker("Độ phân giải",selection:$quality) { ForEach([540,720,1080],id:\.self) { Text("\($0)p").tag($0) } }
                        Picker("FPS",selection:$fps) { Text("30").tag(30);Text("60").tag(60) }
                        TextField("Bitrate kb/s · tự động",text:$bitrate).keyboardType(.numberPad)
                        LiveSettings(live: player.live)
                        Button("Bắt đầu chơi") { connect(false) }
                        Button("Quên máy đã ghép",role:.destructive) {
                            SecItemDelete(Vault.query((ps5 ? "PS5:" : "PS4:")+ip) as CFDictionary)
                            player.message = "Đã xóa thông tin ghép"
                        }
                    }.disabled(player.busy).scrollDismissesKeyboard(.immediately)
                    .navigationTitle("Remote Play").navigationBarTitleDisplayMode(.inline)
                    .toolbar { Button("Đóng") { dismiss() } }
                }
            }
        }.preferredColorScheme(.dark)
        .onAppear {
            if translateNow && !autoStart { player.message = "Chọn và ghép PlayStation trước khi dịch." }
            guard autoStart, !startedTranslation else { return }
            startedTranslation = true
            if player.live.source == "off" { player.live.source = "en" }
            showPad = !translateNow
            connect(false)
        }
        .onChange(of:player.active) { active in
            if !active {
                restoreBrightness(); finishScan(false)
                if autoStart && !translateNow && startedTranslation && !player.busy {
                    dismiss()
                }
            }
        }
        .onDisappear { restoreBrightness(); player.stop() }
        .onChange(of: phase) { value in if value == .background { restoreBrightness(); player.stop() } }
    }
}

private struct LiveSettings: View {
    @ObservedObject var live: Live
    var body: some View {
        Picker("Phụ đề trực tiếp",selection:$live.source) {
            Text("Tắt").tag("off")
            Text("Anh").tag("en")
            Text("Nhật").tag("ja")
            Text("Trung").tag("zh-Hans")
            Text("Hàn").tag("ko")
            Text("Việt").tag("vi")
        }
        Picker("Vùng chữ",selection:$live.band) {
            Text("Dưới").tag(0)
            Text("Giữa").tag(1)
            Text("Trên").tag(2)
            Text("Toàn màn hình").tag(3)
            Text("Menu").tag(4)
            Text("Tùy chỉnh").tag(5)
        }
        Toggle("Song ngữ", isOn: $live.bilingual)
        Picker("Bộ dịch",selection:Binding<String>(
            get:{ live.sendText ? (live.useGroq ? "groq" : live.useOpenAI ? "openai" : "gemini") : "local" },
            set:{ value in
                UserDefaults.standard.set(value, forKey: "hgh.engine")
                live.useGroq = value == "groq"
                live.useOpenAI = value == "openai"
                live.sendText = value != "local"
            })) {
            Text("Dịch máy").tag("local")
            Text("Gemini trực tiếp").tag("gemini")
            Text("OpenAI trực tiếp").tag("openai")
            Text("Groq siêu tốc").tag("groq")
        }
        if live.sendText {
            if live.useGroq {
                PersonalGeminiSettings(configured:$live.groqKey, groq:true)
            } else if live.useOpenAI {
                PersonalGeminiSettings(configured:$live.openAIKey,openAI:true)
            } else {
                PersonalGeminiSettings(configured:$live.personalKey)
            }
        }
        NavigationLink("Kho game · nhân vật, menu và hướng dẫn") { GamePicker(live: live).onDisappear { GameProfiles.save(live.game) } }.accessibilityIdentifier("gameCatalog")
        TextField("Mã game (a-z, 0-9, _ hoặc -)", text:$live.game)
                .textInputAutocapitalization(.never).autocorrectionDisabled()
        PadSettings(game:live.game)
        Toggle("Đọc phụ đề",isOn:$live.speak)
        if live.speak {
            Stepper(String(format: "Tốc độ đọc · %.1f×", live.speed), value: $live.speed, in: 0.8...2.0, step: 0.1)
            Picker("Giọng đọc",selection:$live.selected) {
                ForEach(live.names.indices,id:\.self) { i in Text(live.names[i]).tag(i) }
            }
            if live.selected > 0 { DirectVoiceFields() }
        }
    }
}
