import Combine
import Darwin
import SwiftUI
import GameController
import Security

// Connection dashboard. All machine status comes from the existing pairing store;
// this screen does not claim a console is online before a real connection succeeds.
struct ConnectDashboard: View {
    @Environment(\.dismiss) private var dismiss
    @AppStorage("hgh.ps5") private var ps5 = true
    @State private var playStation = true
    @AppStorage("hgh.game") private var game = "default"
    @AppStorage("hgh.connect.location") private var location = "home"
    @AppStorage("hgh.connect.quality") private var quality = 0
    @AppStorage("hgh.connect.fps") private var fps = 0
    @AppStorage("hgh.connect.bitrate") private var bitrate = 0
    @AppStorage("hgh.connect.padAlpha") private var padAlpha = 55.0
    @Binding var ip: String
    @State private var paired = [String]()
    @State private var panel: Panel?
    @State private var startAfterSheet = false
    @State private var phoneNow = false
    @State private var play = false
    @State private var advanced = false
    @AppStorage("hgh.pad.size") private var padSize = 1.0
    @AppStorage("hgh.connect.wan") private var wan = ""
    @AppStorage("hgh.connect.vpn") private var vpn = ""
    @State private var translateNow = false
    private func scan() {
        guard !scanBusy else { return }
        scanBusy = true
        scanMessage = ""
        Task {
            scanMessage = await Task.detached { discover("") }.value
            scanBusy = false
        }
    }
    @State private var scanBusy = false
    @State private var scanMessage = ""

    private let gold = Color(red: 1, green: 0.776, blue: 0.50)
    private let goldLight = Color(red: 1, green: 0.875, blue: 0.627)
    private let goldDeep = Color(red: 0.94, green: 0.63, blue: 0.33)
    private let ink = Color(red: 0.082, green: 0.063, blue: 0.031)
    private let obsidian = Color(red: 0.024, green: 0.024, blue: 0.035)
    private var goldFill: LinearGradient {
        LinearGradient(colors: [goldLight, gold, goldDeep], startPoint: .topLeading, endPoint: .bottomTrailing)
    }
    private var goldRim: LinearGradient {
        LinearGradient(colors: [Color(red: 1.0, green: 0.96, blue: 0.88).opacity(0.75), goldLight.opacity(0.35), goldDeep.opacity(0.25), goldLight.opacity(0.5)],
                       startPoint: .topLeading, endPoint: .bottomTrailing)
    }
    private func glassSurface(_ radius: CGFloat, lit: Bool = false) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        return ZStack(alignment: .top) {
            shape.fill(LinearGradient(
                colors: lit
                    ? [Color(red: 0.22, green: 0.19, blue: 0.18).opacity(0.88), Color(red: 0.14, green: 0.13, blue: 0.145).opacity(0.86), Color(red: 0.1, green: 0.097, blue: 0.11).opacity(0.90)]
                    : [Color(red: 0.19, green: 0.18, blue: 0.175).opacity(0.85), Color(red: 0.135, green: 0.13, blue: 0.145).opacity(0.83), Color(red: 0.094, green: 0.094, blue: 0.106).opacity(0.88)],
                startPoint: .topLeading, endPoint: .bottomTrailing))
            shape.fill(LinearGradient(colors: [Color.white.opacity(lit ? 0.09 : 0.06), .clear], startPoint: .top, endPoint: .center))
        }
        .overlay(shape.strokeBorder(LinearGradient(
            colors: lit
                ? [goldLight.opacity(0.76), Color.white.opacity(0.26), .clear, gold.opacity(0.24)]
                : [goldLight.opacity(0.52), Color.white.opacity(0.16), .clear, gold.opacity(0.15)],
            startPoint: .topLeading, endPoint: .bottomTrailing), lineWidth: 0.9))
        .shadow(color: .black.opacity(lit ? 0.55 : 0.40), radius: lit ? 16 : 9, x: 0, y: lit ? 8 : 5)
    }
    private enum Panel: String, Identifiable {
        case machines, phone, catalog, tv
        var id: String { rawValue }
    }
    private var console: String { ps5 ? "PS5" : "PS4" }
    private var connectedRecord: Bool { paired.contains(ip) && !ip.isEmpty }

    private func refresh() {
        let query: [String:Any] = [
            kSecClass as String:kSecClassGenericPassword,
            kSecAttrService as String:"vn.hgh.remoteplay",
            kSecMatchLimit as String:kSecMatchLimitAll,
            kSecReturnAttributes as String:true
        ]
        var records: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary,&records) == errSecSuccess,
              let rows = records as? [[String:Any]] else { paired = []; return }
        if !playStation { paired = []; return }
        let prefix = console + ":"
        paired = rows.compactMap {
            guard let name = $0[kSecAttrAccount as String] as? String,
                  name.hasPrefix(prefix) else { return nil }
            return String(name.dropFirst(prefix.count))
        }
        if ip.isEmpty { ip = paired.first ?? "" }
    }

    private func surface<Content:View>(@ViewBuilder _ content: () -> Content) -> some View {
        content()
            .padding(16)
            .frame(maxWidth:.infinity,alignment:.leading)
            .background { glassSurface(18, lit: true) }
    }
    private func line(_ title:String,_ subtitle:String,_ symbol:String,action:@escaping ()->Void) -> some View {
        Button(action:action) {
            HStack(spacing:12) {
                Image(systemName:symbol).font(.system(size:17,weight:.medium)).foregroundStyle(goldLight)
                    .frame(width:38,height:38)
                    .background(LinearGradient(colors:[Color(red:0.15,green:0.14,blue:0.175),Color(red:0.082,green:0.078,blue:0.10)],startPoint:.topLeading,endPoint:.bottomTrailing),in:RoundedRectangle(cornerRadius:11,style:.continuous))
                    .overlay(RoundedRectangle(cornerRadius:11,style:.continuous).strokeBorder(LinearGradient(colors:[goldLight.opacity(0.42),Color.white.opacity(0.1),goldDeep.opacity(0.2)],startPoint:.topLeading,endPoint:.bottomTrailing),lineWidth:0.9))
                VStack(alignment:.leading,spacing:3) {
                    Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                    Text(subtitle).font(.caption).foregroundStyle(.white.opacity(0.62)).lineLimit(2)
                }
                Spacer(minLength:0)
                Image(systemName:"chevron.right").font(.caption.weight(.semibold)).foregroundStyle(goldLight.opacity(0.75))
            }.padding(13).frame(maxWidth:.infinity,alignment:.leading)
                .background { glassSurface(16) }
        }.buttonStyle(.plain)
    }
    private func choice(_ title:String,_ detail:String,_ symbol:String,_ value:String) -> some View {
        Button { location = value } label: {
            HStack(spacing:12) {
                Image(systemName:symbol).foregroundStyle(gold).frame(width:28)
                VStack(alignment:.leading,spacing:4) {
                    Text(title).font(.headline).foregroundStyle(.white)
                    Text(detail).font(.caption).foregroundStyle(.white.opacity(0.6))
                }
                Spacer(minLength:0)
                Image(systemName:location == value ? "largecircle.fill.circle" : "circle")
                    .foregroundStyle(location == value ? gold : Color.gray).font(.title3)
            }.padding(.vertical,8)
        }.buttonStyle(.plain)
    }
    @StateObject private var registration = PSPlayer()
    @State private var welcomed = false
    @State private var pendingWelcome = false
    @State private var step = 1
    @State private var manual = false
    @State private var account = ""
    @State private var pin = ""
    @State private var editingHost: String? = nil
    @State private var editingNewIp = ""

    private func migrateConsoleIP(oldHost:String, newHost:String) {
        let trimmed = newHost.trimmingCharacters(in:.whitespacesAndNewlines)
        var addr = in_addr()
        guard inet_pton(AF_INET, trimmed, &addr) == 1, trimmed != oldHost else { return }
        let oldKey = console + ":" + oldHost
        let newKey = console + ":" + trimmed
        let query: [String:Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "vn.hgh.remoteplay",
            kSecAttrAccount as String: oldKey
        ]
        let attrs: [String:Any] = [kSecAttrAccount as String: newKey]
        if SecItemUpdate(query as CFDictionary, attrs as CFDictionary) == errSecSuccess {
            if ip == oldHost { ip = trimmed }
            refresh()
        }
    }

    private func deleteConsole(_ host:String) {
        let key = console + ":" + host
        let query: [String:Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "vn.hgh.remoteplay",
            kSecAttrAccount as String: key
        ]
        SecItemDelete(query as CFDictionary)
        if ip == host { ip = "" }
        refresh()
    }

    private var findConsole: some View {
        VStack(alignment:.leading,spacing:16) {
            Text("Bước 1 · Tìm máy chơi game").font(.title2.bold())
            Text("Bật Remote Play và kết nối điện thoại cùng mạng Wi-Fi với máy.")
            Button("Tìm máy",action:scan).buttonStyle(.borderedProminent).foregroundStyle(.black).disabled(scanBusy)
            Picker("Loại máy",selection:$ps5) {
                Text("PS5").tag(true)
                Text("PS4").tag(false)
            }.pickerStyle(.segmented).onChange(of:ps5) { _ in ip = ""; refresh() }
            if scanBusy { ProgressView("Đang tìm máy…") }
            ForEach(scanMessage.components(separatedBy:"\n"),id:\.self) { result in
                let host = String(result.split(separator:" ").first ?? "")
                var addr = in_addr()
                if inet_pton(AF_INET, host, &addr) == 1 {
                    Button(result) { ip = host; step = 2 }
                } else if !result.isEmpty { Text(result).font(.footnote) }
            }
            ForEach(paired,id:\.self) { host in
                VStack(alignment:.leading,spacing:6) {
                    HStack(spacing:8) {
                        Button("Đã ghép · " + host) { ip = host; panel = nil }
                        Spacer()
                        Button("Đổi IP") {
                            editingHost = (editingHost == host ? nil : host)
                            editingNewIp = host
                        }.font(.caption.bold()).foregroundStyle(goldLight)
                        Button("Xóa",role:.destructive) { deleteConsole(host) }.font(.caption.bold())
                    }
                    if editingHost == host {
                        HStack(spacing:8) {
                            TextField("IP mới (không cần ghép lại)",text:$editingNewIp)
                                .keyboardType(.decimalPad).textFieldStyle(.roundedBorder)
                            Button("Lưu") {
                                migrateConsoleIP(oldHost: host, newHost: editingNewIp)
                                editingHost = nil
                            }.buttonStyle(.borderedProminent).foregroundStyle(.black)
                        }
                    }
                }
            }
            DisclosureGroup("Nhập địa chỉ bằng tay",isExpanded:$manual) {
                VStack(alignment:.leading,spacing:14) {
                    TextField("IPv4 của PlayStation",text:$ip).keyboardType(.decimalPad).textFieldStyle(.roundedBorder)
                    Text("Cài đặt → Mạng → Xem trạng thái kết nối. Nhập địa chỉ IPv4 của máy.").font(.footnote)
                    Button("Tiếp tục") { step = 2 }.disabled(!validIP)
                }.padding(.top,12)
            }
        }
    }
    private var validIP: Bool {
        var addr = in_addr()
        return inet_pton(AF_INET, ip, &addr) == 1
    }
    private var playerSheet: some View {
        VStack(alignment:.leading,spacing:18) {
            HStack {
                Text("Ghép nối máy").font(.largeTitle.bold())
                Spacer()
                Button { panel = nil } label: { Image(systemName:"xmark.circle.fill").font(.title) }
            }
            Text("① Tìm máy    ② Mã nick    ③ Mã trên máy").font(.subheadline.bold()).foregroundStyle(.cyan)
            surface {
                VStack(alignment:.leading,spacing:16) {
                    if step == 1 { findConsole }
                    else {
                        Button("‹ Quay lại") { step -= 1; pin = "" }
                        Text(console + " · " + ip).foregroundStyle(.cyan)
                        if step == 2 {
                            Text("Bước 2 · Tài khoản PSN").font(.title2.bold())
                            Text("Nhập PSN Account ID dạng Base64 của người chơi. Không nhập mật khẩu.")
                            TextField("Account ID",text:$account).textInputAutocapitalization(.never)
                                .autocorrectionDisabled().textFieldStyle(.roundedBorder)
                            Button("Tiếp tục") { step = 3; registration.message = "" }
                                .disabled(Data(base64Encoded:account)?.count != 8)
                        } else {
                            Text("Bước 3 · Mã trên máy").font(.title2.bold())
                            Text(ps5 ? "Cài đặt → Hệ thống → Remote Play → Liên kết thiết bị" : "Cài đặt → Cài đặt kết nối Remote Play → Thêm thiết bị")
                            SecureField("Mã liên kết 8 số",text:$pin).keyboardType(.numberPad).textFieldStyle(.roundedBorder)
                            Button("Ghép và lưu trên máy") {
                                registration.begin(ip:ip,ps5:ps5,account:account,pin:pin,pairing:true,height:720,fps:30,kbps:0)
                                pin = ""
                            }.buttonStyle(.borderedProminent).foregroundStyle(.black)
                            Text(registration.message)
                        }
                    }
                }
            }
        }.disabled(registration.busy).interactiveDismissDisabled(registration.busy)
            .onAppear { step = 1; manual = !ip.isEmpty; scan() }
            .onDisappear { account = ""; pin = "" }
            .onReceive(registration.$pairedAddress.dropFirst()) { address in
                if let address = address { ip = address; refresh(); pendingWelcome = true; panel = nil }
            }
    }
    private var phoneSheet: some View {
        let resLabel = quality == 0 ? "Tự động" : "\(quality)p"
        let netLabel = bitrate == 0 ? "tự động" : "\(bitrate) Mbps"
        return VStack(alignment:.leading,spacing:14) {
            HStack {
                Text("Chơi trên điện thoại").font(.title2.bold()).foregroundStyle(.white)
                Spacer()
                Button { panel = nil } label: {
                    Image(systemName:"xmark").font(.subheadline.weight(.semibold)).foregroundStyle(.white.opacity(0.75))
                        .frame(width:36,height:36).background { glassSurface(18, lit: true) }
                }
            }
            surface {
                VStack(alignment:.leading,spacing:10) {
                    Label("Bạn chơi ở đâu?",systemImage:"house").font(.headline).foregroundStyle(goldLight)
                    choice("Trong nhà","Cùng Wi-Fi với máy chơi game","house.fill","home")
                    choice("Ở xa (5G / VPN)","Dùng IP công khai, DDNS hoặc VPN riêng (Tailscale)","globe","manual")
                    if location != "home" {
                        TextField("WAN / DDNS",text:$wan)
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                            .textFieldStyle(.roundedBorder)
                        TextField("Địa chỉ VPN riêng (nếu có)",text:$vpn)
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                            .textFieldStyle(.roundedBorder)
                    }
                }
            }
            DisclosureGroup(isExpanded:$advanced) {
                VStack(spacing:12) {
                    surface {
                        VStack(alignment:.leading,spacing:10) {
                            Label("Hình",systemImage:"tv").font(.headline).foregroundStyle(goldLight)
                            HStack {
                                Text("Độ phân giải").foregroundStyle(.white)
                                Spacer()
                                Picker("Độ phân giải",selection:$quality) {
                                    Text("Tự động").tag(0)
                                    Text("540p").tag(540)
                                    Text("720p").tag(720)
                                    Text("1080p").tag(1080)
                                }.tint(goldLight)
                            }
                            HStack {
                                Text("Tốc độ hình").foregroundStyle(.white)
                                Spacer()
                                Picker("Tốc độ hình",selection:$fps) {
                                    Text("Mặc định").tag(0)
                                    Text("30 FPS").tag(30)
                                    Text("60 FPS").tag(60)
                                }.tint(goldLight)
                            }
                            HStack {
                                Text("Tốc độ mạng").foregroundStyle(.white)
                                Spacer()
                                Picker("Tốc độ mạng",selection:$bitrate) {
                                    Text("Tự động").tag(0)
                                    Text("3 Mbps").tag(3)
                                    Text("6 Mbps").tag(6)
                                    Text("10 Mbps").tag(10)
                                    Text("15 Mbps").tag(15)
                                }.tint(goldLight)
                            }
                            Text("Hình vỡ, giật: giảm Tốc độ mạng. Remote Play gốc hỗ trợ tối đa 1080p.")
                                .font(.caption).foregroundStyle(.white.opacity(0.6))
                        }
                    }
                    surface {
                        VStack(alignment:.leading,spacing:10) {
                            Label("Tay cầm",systemImage:"gamecontroller").font(.headline).foregroundStyle(goldLight)
                            NavigationLink {
                                PadSettings(game:game).navigationTitle("Gán phím")
                            } label: {
                                HStack {
                                    Text("Gán phím").foregroundStyle(.white)
                                    Spacer()
                                    Text("Tùy chỉnh").foregroundStyle(.white.opacity(0.6))
                                    Image(systemName:"chevron.right").font(.caption).foregroundStyle(.white.opacity(0.5))
                                }
                            }
                            Picker("Cỡ nút ảo",selection:$padSize) {
                                Text("Nhỏ").tag(0.8)
                                Text("Vừa").tag(0.9)
                                Text("Lớn").tag(1.0)
                            }.tint(goldLight)
                            VStack(alignment:.leading,spacing:4) {
                                HStack {
                                    Text("Độ rõ nút ảo").foregroundStyle(.white)
                                    Spacer()
                                    Text("\(Int(padAlpha.rounded()))%").foregroundStyle(goldLight)
                                }
                                Slider(value:$padAlpha,in:15...100,step:5).tint(goldLight)
                            }
                        }
                    }
                }.padding(.top,8)
            } label: {
                HStack {
                    Label("Hình và tay cầm",systemImage:"slider.horizontal.3").foregroundStyle(.white)
                    Spacer()
                    Text("\(resLabel) · mạng \(netLabel)").font(.caption).foregroundStyle(.white.opacity(0.62))
                }.padding(13).background { glassSurface(14, lit: true) }
            }
        }
    }

    private var playAction: some View {
            Button {
                startAfterSheet = true
                panel = nil
            } label: {
                Label("Chơi",systemImage:"gamecontroller.fill")
                    .font(.headline.bold()).foregroundStyle(ink)
                    .frame(maxWidth:.infinity,minHeight:52)
                    .background {
                        ZStack(alignment:.top) {
                            Capsule().fill(goldFill)
                            Capsule().fill(LinearGradient(colors:[Color.white.opacity(0.28),.clear],startPoint:.top,endPoint:.center))
                        }
                    }
                    .overlay(Capsule().strokeBorder(goldRim,lineWidth:1))
                    .shadow(color:gold.opacity(0.36),radius:14,x:0,y:7)
            }.buttonStyle(.plain)
    }

    var body: some View {
        ZStack {
            Image("HGHBackdrop").resizable().scaledToFill().opacity(0.88).ignoresSafeArea()
            LinearGradient(colors: [obsidian.opacity(0.26), obsidian.opacity(0.46), obsidian.opacity(0.20)],
                           startPoint: .top, endPoint: .bottom).ignoresSafeArea()
            TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { context in
                let t = context.date.timeIntervalSinceReferenceDate
                Canvas { ctx, size in
                    for i in 0..<18 {
                        let seed = Double(i) * 1.91
                        let x = (sin(seed * 2.0 + t * 0.16) * 0.5 + 0.5) * size.width
                        let rawY = (seed * 81.0 - t * (10.0 + Double(i % 4) * 4.0)).truncatingRemainder(dividingBy: Double(max(1, size.height)))
                        let y = rawY < 0 ? rawY + Double(size.height) : rawY
                        let r = 1.4 + Double(i % 3) * 0.95
                        let a = 0.20 + 0.30 * (0.5 + 0.5 * sin(t * 1.3 + seed))
                        ctx.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)),
                                 with: .color(i % 2 == 0 ? goldLight.opacity(a) : gold.opacity(a * 0.7)))
                    }
                }
            }.allowsHitTesting(false).ignoresSafeArea()
            ScrollView {
            VStack(spacing:0) {
                HStack {
                    Button { dismiss() } label: {
                        Image(systemName:"chevron.left").font(.headline)
                            .foregroundStyle(.white)
                            .frame(width:42,height:42)
                            .background { glassSurface(21, lit: true) }
                    }
                    Spacer()
                    HStack(spacing:10) {
                        Image("HGHMark").resizable().scaledToFill()
                            .frame(width:32,height:32)
                            .clipShape(RoundedRectangle(cornerRadius:16,style:.continuous))
                            .overlay(RoundedRectangle(cornerRadius:16,style:.continuous).strokeBorder(goldRim,lineWidth:0.9))
                        Text("Kết nối").font(.headline).foregroundStyle(.white)
                    }
                    Spacer()
                    Button {
                        translateNow = false
                        phoneNow = false
                        play = true
                    } label: {
                        Image(systemName:"slider.horizontal.3").foregroundStyle(goldLight)
                            .frame(width:44,height:44).background { glassSurface(22) }
                    }.accessibilityLabel("Thiết lập và thử video")
                        .accessibilityIdentifier("legacyPlaySettings")
                }.padding(.horizontal,16).padding(.top,8)
                Text("PS4 / PS5").font(.subheadline.weight(.semibold)).foregroundStyle(ink)
                    .frame(maxWidth:.infinity,minHeight:42)
                    .background {
                        RoundedRectangle(cornerRadius:18,style:.continuous).fill(goldFill)
                            .overlay(RoundedRectangle(cornerRadius:18,style:.continuous).strokeBorder(goldRim,lineWidth:0.9))
                            .shadow(color:gold.opacity(0.28),radius:8,x:0,y:3)
                    }
                    .padding(.horizontal,16).padding(.top,22)
                Button(action:scan) {
                    HStack(spacing:12) {
                        if scanBusy {
                            TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { context in
                                let t = context.date.timeIntervalSinceReferenceDate
                                ZStack {
                                    ForEach(0..<2, id:\.self) { i in
                                        let ph = (t * 0.85 + Double(i) * 0.5).truncatingRemainder(dividingBy: 1.0)
                                        Circle().stroke(gold.opacity(1.0 - ph), lineWidth: 1.8)
                                            .frame(width: 30 * ph, height: 30 * ph)
                                    }
                                    Circle().fill(goldLight).frame(width: 7, height: 7)
                                }.frame(width: 34, height: 34)
                            }
                        } else {
                            Image(systemName:"dot.radiowaves.left.and.right").font(.system(size:16,weight:.medium)).foregroundStyle(goldLight)
                                .frame(width:34,height:34)
                                .background(Color.white.opacity(0.06),in:Circle())
                        }
                        Text(scanBusy ? "Đang tìm PlayStation…" : "Dò lại trên Wi-Fi").font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                        Spacer()
                        Image(systemName:"chevron.right").font(.caption.weight(.semibold)).foregroundStyle(goldLight.opacity(0.75))
                    }.padding(.horizontal,14).padding(.vertical,11)
                        .background { glassSurface(22, lit: true) }
                }.buttonStyle(.plain).padding(.horizontal,16).padding(.top,16)
                if !scanBusy && !scanMessage.isEmpty {
                    Button(scanMessage) { panel = .machines }.font(.caption).foregroundStyle(.white.opacity(0.7)).padding(.top,6)
                }
                VStack(spacing:12) {
                    line("Ghép nối máy",
                         ip.isEmpty ? "Chọn máy hoặc dò mạng nội bộ" : (connectedRecord ? "Đã ghép · " : "Địa chỉ · ") + ip,
                         "gamecontroller") { panel = .machines }
                    let castCount = GameProfiles.cast(game).count
                    line("Game đang chơi",GameProfiles.title(game) + (castCount > 0 ? " · \(castCount) giọng nhân vật" : ""),"folder") { panel = .catalog }
                    HStack(spacing:10) {
                        Button {
                            translateNow = true; play = true
                        } label: {
                            VStack(spacing:2) {
                                Label("Dịch khi chơi TV",systemImage:"captions.bubble.fill").font(.subheadline.weight(.semibold))
                                Text("Phụ đề hiện trên điện thoại").font(.caption)
                            }.foregroundStyle(ink).frame(maxWidth:.infinity,minHeight:62)
                                .background {
                                    ZStack(alignment:.top) {
                                        RoundedRectangle(cornerRadius:22,style:.continuous).fill(goldFill)
                                        RoundedRectangle(cornerRadius:22,style:.continuous).fill(LinearGradient(colors:[Color.white.opacity(0.28),.clear],startPoint:.top,endPoint:.center))
                                    }
                                }
                                .overlay(RoundedRectangle(cornerRadius:22,style:.continuous).strokeBorder(goldRim,lineWidth:1))
                                .shadow(color:gold.opacity(0.36),radius:14,x:0,y:7)
                        }
                        Button { panel = .tv } label: {
                            VStack(spacing:3) {
                                Image(systemName:"tv").font(.title3)
                                Text("Kết nối TV").font(.caption.weight(.semibold))
                            }.foregroundStyle(goldLight).frame(width:98,height:62)
                                .background { glassSurface(22, lit: true) }
                        }
                    }
                    Button { panel = .phone } label: {
                        Label("Chơi trên điện thoại",systemImage:"gamecontroller")
                            .font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                            .frame(maxWidth:.infinity,minHeight:54)
                            .background { glassSurface(22) }
                    }
                }.padding(.horizontal,16).padding(.top,16).padding(.bottom,28)
            }
            }
        }
        .preferredColorScheme(.dark).tint(gold)
        .onAppear { refresh(); scan() }
        .overlay { if welcomed { PairWelcome { welcomed = false } } }
        .sheet(item:$panel, onDismiss:{
            if pendingWelcome { pendingWelcome = false; welcomed = true }
            if startAfterSheet {
                startAfterSheet = false
                if connectedRecord {
                    phoneNow = true
                    play = true
                } else {
                    panel = .machines
                }
            }
        }) { page in
            Group {
                switch page {
                case .catalog:
                    HGHSettings(page:.catalog, onPlayNow: {
                        startAfterSheet = true
                        panel = nil
                    })
                case .tv:
                    HGHSettings(page:.tv)
                case .machines:
                    NavigationStack {
                        ScrollView { playerSheet.padding(18) }.background(Color(white:0.075))
                    }
                case .phone:
                    NavigationStack {
                        ScrollView { phoneSheet.padding(18) }
                            .safeAreaInset(edge: .bottom) {
                                playAction.padding(.horizontal,18).padding(.vertical,10)
                                    .background(.ultraThinMaterial)
                            }
                            .background(LinearGradient(colors:[Color(white:0.155), Color(white:0.064)],startPoint:.top,endPoint:.bottom))
                    }
                }
            }.presentationDetents([.large])
        }
        .fullScreenCover(isPresented:$play, onDismiss:{ translateNow = false; phoneNow = false; refresh() }) { PlayView(ip:ip, translateNow:translateNow, autoStart:(translateNow || phoneNow) && connectedRecord) }
    }
}
