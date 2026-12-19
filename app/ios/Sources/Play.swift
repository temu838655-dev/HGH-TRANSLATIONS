import SwiftUI
import Security
import GameController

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
    let live = Live()
    @Published var message = "Bật Remote Play và chọn Liên kết thiết bị trên console."
    @Published var active = false
    @Published var busy = false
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
        live.sendAudio = false
        live.sendText = false
        live.source = "vi"
        live.band = 0
        live.attach(surface)
        active = true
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
        var addr = in_addr()
        guard inet_pton(AF_INET, ip, &addr) == 1 else { message = "Nhập IPv4 hợp lệ"; return }
        guard kbps == 0 || (1000...50000).contains(kbps) else { message = "Bitrate từ 1000 đến 50000"; return }
        let name = (ps5 ? "PS5:" : "PS4:") + ip
        let id = UUID()
        ticket = id
        let model: Int32 = ps5 ? 1 : 0
        if pairing {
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
                    self.message = ok == 1 && Vault.save(bytes, for: name) ? "Đã ghép máy" : "Ghép không thành công"
                }
            }
        } else {
            if live.usesCompanion && live.endpoint == nil { message = "Kiểm tra ngôn ngữ, HTTPS, mã Companion và mã game"; return }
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
            message = "Đang mở phiên…"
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
                    self.link = CADisplayLink(target: self, selector: #selector(self.tick))
                    self.link?.add(to: .main, forMode: .common)
                }
            }
        }
    }
    @objc private func tick() {
        if let sample { surface.showFrame(sample); return }
        guard let ptr = handle else { return }
        var mask = touch
        var lx: Int32 = 0, ly: Int32 = 0, rx: Int32 = 0, ry: Int32 = 0, lt: Int32 = 0, rt: Int32 = 0
        if let g = GCController.controllers().first?.extendedGamepad {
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
        live.poll(ptr)
        for _ in 0..<6 {
            let n = hgh_read(ptr,1,&pcm,23040)
            if n < 0 { disconnected(); return }
            if n == 0 { break }
            surface.playPCM(Data(pcm.prefix(Int(n))))
        }
        for _ in 0..<3 {
            let n = hgh_read(ptr,0,&picture,2097152)
            if n < 0 { disconnected(); return }
            if n == 0 { break }
            lastFrame = Date()
            surface.showFrame(Data(picture.prefix(Int(n))))
        }
        if Date().timeIntervalSince(lastFrame) > 15 { disconnected() }
    }
    func stop() {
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
        active = false
        message = "Đã kết thúc phiên"
    }
}

struct PlayView: View {
    @Environment(\.dismiss) var dismiss
    @Environment(\.scenePhase) var phase
    @StateObject private var player = PSPlayer()
    @State var ip: String
    @State private var ps5 = true
    @State private var account = ""
    @State private var code = ""
    @State private var quality = 720
    @State private var fps = 30
    @State private var showPad = true
    @State private var landscape = false
    @State private var bitrate = ""
    @State private var wan = ""
    @State private var mesh = ""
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
    func pad(_ names: [String], _ ids: [Int]) -> some View {
        LazyVGrid(columns: [GridItem(.fixed(48)),GridItem(.fixed(48))], spacing: 8) {
            ForEach(names.indices, id: \.self) { i in
                Text(names[i]).font(.callout.bold()).frame(width: 48,height: 44)
                    .background(.black.opacity(0.55), in: Capsule())
                    .gesture(DragGesture(minimumDistance: 0)
                        .onChanged { _ in player.touch |= 1 << ids[i] }
                        .onEnded { _ in player.touch &= ~(1 << ids[i]) })
            }
        }.frame(width: 110)
    }
    private func releasePad() {
        player.touch = 0
        player.leftStick = .zero
        player.rightStick = .zero
    }

    private var playToolbar: some View {
        HStack(spacing: 8) {
            GameRotationButton(landscape: $landscape)
            Button(showPad ? "Ẩn nút" : "Hiện nút") {
                showPad.toggle()
                releasePad()
            }
            Button("Kết thúc") { player.stop() }.buttonStyle(.borderedProminent)
        }.buttonStyle(.bordered).font(.subheadline)
    }

    private func controls(portrait: Bool) -> some View {
        let left = pad(["L1","L3","↑","↓","←","→","PS","Pad"],[8,10,6,7,4,5,15,14])
        let right = pad(["R1","R3","△","□","×","○","☰","Share"],[9,11,3,2,0,1,12,13])
        return HStack {
            if portrait {
                VStack { trigger("L2",16); left; AnalogStick { player.leftStick = $0 } }
                Spacer()
                VStack { trigger("R2",17); right; AnalogStick { player.rightStick = $0 } }
            } else {
                left
                AnalogStick { player.leftStick = $0 }
                Spacer()
                AnalogStick { player.rightStick = $0 }
                right
            }
        }.padding(.horizontal, portrait ? 22 : 4)
    }

    private var gameplay: some View {
        GeometryReader { proxy in
            let portrait = proxy.size.height > proxy.size.width
            let availableHeight = showPad ? max(100, proxy.size.height - 404) : proxy.size.height
            let videoHeight = portrait ? min(proxy.size.width * 9 / 16, availableHeight) : proxy.size.height
            ZStack(alignment: portrait && showPad ? .top : .center) {
                ZStack {
                    Monitor(surface: player.surface)
                    LiveOutput(live: player.live).padding(.horizontal, portrait || !showPad ? 8 : 115)
                }
                .frame(width: proxy.size.width, height: videoHeight)
                VStack(spacing: 4) {
                    if portrait && showPad { Color.clear.frame(height: videoHeight).allowsHitTesting(false) }
                    HStack {
                        if !portrait && showPad { trigger("L2",16) }
                        Spacer()
                        playToolbar
                        Spacer()
                        if !portrait && showPad { trigger("R2",17) }
                    }
                    Spacer(minLength: 0)
                    if showPad { controls(portrait: portrait) }
                }
                .frame(width: proxy.size.width, height: proxy.size.height)
            }
            .onChange(of: portrait) { _ in releasePad() }
        }
        .background(Color.black.ignoresSafeArea())
        .onAppear { DisplayPolicy.apply(landscape: landscape) }
        .onDisappear { DisplayPolicy.apply(landscape: false) }
    }

    var body: some View {
        ZStack {
            if player.active {
                gameplay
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
        .onDisappear { player.stop() }
        .onChange(of: phase) { value in if value == .background { player.stop() } }
    }
    func trigger(_ label:String,_ bit:Int) -> some View {
        Text(label).frame(width:70,height:40).background(.black.opacity(0.5),in:Capsule())
            .gesture(DragGesture(minimumDistance:0).onChanged { _ in player.touch |= 1 << bit }
                .onEnded { _ in player.touch &= ~(1 << bit) })
    }
}

private struct AnalogStick: View {
    let update: (CGPoint) -> Void
    @State private var point = CGPoint.zero
    var body: some View {
        Circle().fill(.black.opacity(0.35)).frame(width:82,height:82)
            .overlay(Circle().fill(.mint.opacity(0.75)).frame(width:28,height:28).offset(x:point.x*26,y:point.y*26))
            .gesture(DragGesture(minimumDistance:0).onChanged { e in
                let x = e.location.x-41, y = e.location.y-41
                let length = max(41,hypot(x,y))
                point = CGPoint(x:x/length,y:y/length); update(point)
            }.onEnded { _ in point = .zero; update(.zero) })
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
        }
        Toggle("Thay OCR bằng gửi âm thanh game đến Companion",isOn:$live.sendAudio)
        if !live.sendAudio {
            Toggle("Song ngữ", isOn: $live.bilingual)
            Toggle("Gửi chữ OCR đến Companion · Gemini", isOn: $live.sendText)
        }
        NavigationLink("Kho game · nhân vật, menu và hướng dẫn") { GamePicker(live: live) }.accessibilityIdentifier("gameCatalog")
        TextField("Mã game (a-z, 0-9, _ hoặc -)", text:$live.game)
                .textInputAutocapitalization(.never).autocorrectionDisabled()
        PadSettings(game:live.game)
        if live.usesCompanion {
            Text("Máy chủ có thể chuyển lời thoại đến dịch vụ AI đã cấu hình.").font(.footnote).foregroundColor(.secondary)
            TextField("https://máy-chủ-companion",text:$live.server).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
            SecureField("Mã Companion",text:$live.token)
            if live.selected > 0 {
                Stepper(String(format: "Tốc độ đọc · %.1f×", live.speed), value: $live.speed, in: 0.8...1.5, step: 0.1)
            }
            Picker("Giọng máy chủ",selection:$live.selected) {
                ForEach(live.names.indices,id:\.self) { i in Text(live.names[i]).tag(i) }
            }
        } else {
            Toggle("Đọc phụ đề",isOn:$live.speak)
        }
    }
}
