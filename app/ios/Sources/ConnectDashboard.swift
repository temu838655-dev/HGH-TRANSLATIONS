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
    @AppStorage("hgh.connect.brightness") private var brightness = 0
    @AppStorage("hgh.connect.sharpen") private var sharpen = false
    @AppStorage("hgh.connect.hardware") private var hardware = true
    @AppStorage("hgh.connect.rumble") private var rumble = 1
    @AppStorage("hgh.connect.buttonSize") private var buttonSize = 1
    @AppStorage("hgh.connect.buttonOpacity") private var buttonOpacity = 55.0
    @AppStorage("hgh.connect.player") private var playerName = "Người chơi 1"
    @State private var ip = ""
    @State private var paired = [String]()
    @State private var panel: Panel?
    @State private var play = false
    @State private var xbox = false
    @State private var advanced = false
    @State private var wan = ""
    @State private var vpn = ""
    @State private var translateNow = false
    private func scan() {
        guard playStation, !scanBusy else { return }
        scanBusy = true
        scanMessage = ""
        Task {
            scanMessage = await Task.detached { discover("") }.value
            scanBusy = false
        }
    }
    @State private var scanBusy = false
    @State private var scanMessage = ""

    private let gold = Color(red:1,green:0.79,blue:0.42)
    private enum Panel: String, Identifiable {
        case machines, phone, catalog, tv
        var id: String { rawValue }
    }
    private var console: String { playStation ? (ps5 ? "PS5" : "PS4") : "Xbox" }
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
        if !playStation { paired = []; ip = ""; return }
        let prefix = console + ":"
        paired = rows.compactMap {
            guard let name = $0[kSecAttrAccount as String] as? String,
                  name.hasPrefix(prefix) else { return nil }
            return String(name.dropFirst(prefix.count))
        }
        if !paired.contains(ip) { ip = paired.first ?? ip }
    }

    private func surface<Content:View>(@ViewBuilder _ content: () -> Content) -> some View {
        content()
            .padding(16)
            .frame(maxWidth:.infinity,alignment:.leading)
            .background(Color(white:0.15).opacity(0.96),in:RoundedRectangle(cornerRadius:23))
            .overlay(RoundedRectangle(cornerRadius:23).stroke(gold.opacity(0.17)))
    }
    private func line(_ title:String,_ subtitle:String,_ symbol:String,action:@escaping ()->Void) -> some View {
        Button(action:action) {
            HStack(spacing:14) {
                Image(systemName:symbol).font(.title2).foregroundStyle(gold)
                    .frame(width:44,height:44).background(gold.opacity(0.10),in:Circle())
                VStack(alignment:.leading,spacing:5) {
                    Text(title).font(.headline).foregroundStyle(.white)
                    Text(subtitle).font(.subheadline).foregroundStyle(.white.opacity(0.67)).lineLimit(2)
                }
                Spacer(minLength:0)
                Image(systemName:"chevron.right").foregroundStyle(.white.opacity(0.7))
            }.padding(16).frame(maxWidth:.infinity,alignment:.leading)
                .background(Color(white:0.14).opacity(0.96),in:RoundedRectangle(cornerRadius:22))
                .overlay(RoundedRectangle(cornerRadius:22).stroke(.white.opacity(0.13)))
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
    private var playerSheet: some View {
        VStack(alignment:.leading,spacing:15) {
            HStack {
                Text("Máy và người chơi").font(.largeTitle.bold())
                Spacer()
                Button { panel = nil } label: { Image(systemName:"xmark.circle.fill").font(.title).foregroundStyle(.gray) }
            }
            surface {
                VStack(alignment:.leading,spacing:14) {
                    Text("Máy").font(.headline)
                    HStack {
                        Image(systemName:"gamecontroller").foregroundStyle(gold)
                        Text(connectedRecord ? console + " · Đã ghép" : console + " · Chưa ghép")
                        Spacer()
                        if connectedRecord { Image(systemName:"checkmark").foregroundStyle(gold) }
                    }
                    TextField("Địa chỉ IPv4 của máy",text:$ip)
                        .keyboardType(.decimalPad).textInputAutocapitalization(.never)
                        .autocorrectionDisabled().padding(12)
                        .background(Color.black.opacity(0.25),in:RoundedRectangle(cornerRadius:12))
                    Button("Dò máy cùng Wi-Fi") {
                        scan()
                    }.disabled(scanBusy)
                    if scanBusy { ProgressView("Đang tìm PlayStation…") }
                    if !scanMessage.isEmpty {
                        Text(scanMessage).font(.footnote).foregroundStyle(.secondary)
                        ForEach(scanMessage.components(separatedBy:"\n"),id:\.self) { result in
                            let host = String(result.split(separator:" ").first ?? "")
                            if host.split(separator:".").count == 4 {
                                Button("Chọn " + host) { ip = host; panel = nil }
                            }
                        }
                    }
                    if !paired.isEmpty {
                        Text("Máy đã ghép").font(.subheadline.bold())
                        ForEach(paired,id:\.self) { host in
                            Button(host) { ip = host; panel = nil }
                        }
                    }
                    Text("PS4/PS5 không hỗ trợ cài ứng dụng tùy ý trực tiếp trên máy. HGH sử dụng Remote Play và ghép nối chính thức.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
            surface {
                VStack(alignment:.leading,spacing:12) {
                    HStack {
                        Text("Người chơi đã ghép nối").font(.headline)
                        Spacer()
                        Button("+ Thêm") { playerName = "Người chơi 2" }.foregroundStyle(gold)
                    }
                    Picker("Khi dịch",selection:$playerName) {
                        Text("Người chơi 1").tag("Người chơi 1")
                        Text("Người chơi 2").tag("Người chơi 2")
                    }
                    Picker("Khi chơi trên điện thoại",selection:$playerName) {
                        Text("Người chơi 1").tag("Người chơi 1")
                        Text("Người chơi 2").tag("Người chơi 2")
                    }
                    Text("Tên người chơi là tùy chọn hiển thị; ghép PSN thực hiện trong màn hình Remote Play.")
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }
    private var phoneSheet: some View {
        VStack(alignment:.leading,spacing:16) {
            HStack {
                Text("Chơi trên điện thoại").font(.largeTitle.bold())
                Spacer()
                Button { panel = nil } label: { Image(systemName:"xmark.circle.fill").font(.title).foregroundStyle(.gray) }
            }
            surface {
                VStack(alignment:.leading,spacing:12) {
                    Label("Bạn chơi ở đâu?",systemImage:"house").font(.headline).foregroundStyle(gold)
                    choice("Trong nhà","Cùng Wi-Fi với máy chơi game","house.fill","home")
                    choice("Ở xa, tự động","Ưu tiên đường truyền đã cấu hình","network","auto")
                    choice("Ở xa, tự nhập địa chỉ","IP công khai hoặc tên miền của bạn","globe","manual")
                    if location != "home" {
                        TextField("WAN / DDNS",text:$wan)
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                            .textFieldStyle(.roundedBorder)
                        TextField("Địa chỉ VPN riêng (nếu có)",text:$vpn)
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                            .textFieldStyle(.roundedBorder)
                        Text("Chế độ từ xa chỉ hoạt động khi đường truyền, NAT/VPN và Remote Play đã được cấu hình.")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    Divider()
                    HStack {
                        Text("Người chơi").foregroundStyle(.secondary)
                        Spacer()
                        Text(playerName).foregroundStyle(gold)
                    }
                }
            }
            DisclosureGroup(isExpanded:$advanced) {
                surface {
                    VStack(alignment:.leading,spacing:14) {
                        Label("Hình",systemImage:"tv").font(.title3.bold())
                        Picker("Độ phân giải",selection:$quality) {
                            Text("Tự động").tag(0)
                            Text("540p").tag(540)
                            Text("720p").tag(720)
                            Text("1080p").tag(1080)
                        }
                        Picker("Tốc độ hình",selection:$fps) {
                            Text("Tự động").tag(0)
                            Text("30 FPS").tag(30)
                            Text("60 FPS").tag(60)
                        }
                        Picker("Độ sáng",selection:$brightness) {
                            Text("Gốc").tag(0)
                            Text("Tối").tag(-1)
                            Text("Sáng").tag(1)
                        }
                        Toggle("Làm nét hình (tùy chọn giao diện)",isOn:$sharpen)
                        Toggle("Giải mã phần cứng",isOn:$hardware)
                        Text("Các tùy chọn chưa được hỗ trợ bởi bộ phát video sẽ không làm thay đổi hình ảnh.")
                            .font(.caption).foregroundStyle(.secondary)
                        Divider()
                        Label("Tay cầm",systemImage:"gamecontroller").font(.title3.bold())
                        Picker("Độ rung",selection:$rumble) {
                            Text("Tắt").tag(0)
                            Text("Thường").tag(1)
                            Text("Mạnh").tag(2)
                        }
                        NavigationLink("Gán phím và bố cục nút ảo") {
                            PadSettings(game:game)
                                .navigationTitle("Tay cầm")
                        }
                        Picker("Cỡ nút ảo",selection:$buttonSize) {
                            Text("Nhỏ").tag(0)
                            Text("Vừa").tag(1)
                            Text("Lớn").tag(2)
                        }
                        HStack {
                            Text("Độ rõ nút ảo")
                            Slider(value:$buttonOpacity,in:20...100,step:5)
                            Text("\(Int(buttonOpacity))%").monospacedDigit().frame(width:44)
                        }
                    }
                }
            } label: {
                HStack {
                    Label("Hình và tay cầm",systemImage:"slider.horizontal.3")
                    Spacer()
                    Text("Tự động").foregroundStyle(.secondary)
                }.padding(12).background(Color(white:0.15),in:RoundedRectangle(cornerRadius:17))
            }
            Button {
                UserDefaults.standard.set(wan,forKey:"hgh.connect.wan")
                UserDefaults.standard.set(vpn,forKey:"hgh.connect.vpn")
                panel = nil
                play = true
            } label: {
                Label("Chơi",systemImage:"gamecontroller.fill")
                    .font(.title2.bold()).foregroundStyle(.black)
                    .frame(maxWidth:.infinity,minHeight:56)
                    .background(LinearGradient(colors:[Color(red:1,green:0.88,blue:0.63),Color(red:0.97,green:0.62,blue:0.34)],startPoint:.leading,endPoint:.trailing),in:Capsule())
            }.buttonStyle(.plain)
        }
    }

    var body: some View {
        ZStack {
            Image("HGHBackdrop").resizable().scaledToFill().ignoresSafeArea()
            Color.black.opacity(0.47).ignoresSafeArea()
            VStack(spacing:0) {
                HStack {
                    Button { dismiss() } label: {
                        Image(systemName:"chevron.left").font(.title2.bold())
                            .frame(width:48,height:48)
                            .background(Color(white:0.19),in:Circle())
                    }
                    Spacer()
                    Text("Kết nối").font(.title3.bold())
                    Spacer()
                    Color.clear.frame(width:48,height:48)
                }.padding(.horizontal,18).padding(.top,8)
                Spacer(minLength:20)
                Image("HGHMark").resizable().scaledToFit()
                    .frame(width:140,height:140)
                    .clipShape(RoundedRectangle(cornerRadius:30))
                    .overlay(RoundedRectangle(cornerRadius:30).stroke(gold.opacity(0.9),lineWidth:1.5))
                    .shadow(color:gold.opacity(0.25),radius:18)
                HStack(spacing:3) {
                    Button { playStation = true; ip = ""; refresh(); scan() } label: {
                        Text("PS").font(.title3.bold()).foregroundStyle(playStation ? .black : .white)
                            .frame(maxWidth:.infinity,minHeight:47)
                            .background(playStation ? gold : Color.clear,in:Capsule())
                    }
                    Button { playStation = false; ip = ""; refresh() } label: {
                        Text("Xbox").font(.title3.bold()).foregroundStyle(!playStation ? .black : .white)
                            .frame(maxWidth:.infinity,minHeight:47)
                            .background(!playStation ? gold : Color.clear,in:Capsule())
                    }
                }
                .padding(4).background(Color(white:0.19),in:Capsule())
                .frame(width:230).padding(.top,18)
                if playStation {
                    if scanBusy { ProgressView("Đang tìm PlayStation…") }
                    else {
                        Button("Dò lại trên Wi-Fi", action:scan).foregroundStyle(gold)
                        Button(scanMessage) { panel = .machines }.foregroundStyle(.white)
                    }
                }
                VStack(spacing:11) {
                    line(connectedRecord ? console + " · Đã ghép" : console + " · Chưa kết nối",
                         ip.isEmpty ? "Chọn máy hoặc dò mạng nội bộ" : "Địa chỉ: " + ip,
                         "gamecontroller") { if playStation { panel = .machines } else { xbox = true } }
                    line("Hồ sơ game",GameProfiles.title(game),"gamecontroller.fill") { panel = .catalog }
                    HStack(spacing:10) {
                        Button {
                            if !playStation { xbox = true }
                            else if ip.isEmpty { panel = .machines }
                            else { translateNow = true; play = true }
                        } label: {
                            VStack(spacing:3) {
                                Label("Dịch khi chơi TV",systemImage:"captions.bubble.fill").font(.headline)
                                Text("Phụ đề hiện trên điện thoại").font(.subheadline)
                            }.foregroundStyle(.black).frame(maxWidth:.infinity,minHeight:67)
                                .background(gold,in:Capsule())
                        }
                        Button { panel = .tv } label: {
                            VStack(spacing:3) {
                                Image(systemName:"tv").font(.title2)
                                Text("Kết nối TV").font(.caption.bold())
                            }.foregroundStyle(gold).frame(width:90,height:67)
                                .background(Color.black.opacity(0.65),in:RoundedRectangle(cornerRadius:20))
                                .overlay(RoundedRectangle(cornerRadius:20).stroke(gold.opacity(0.6)))
                        }
                    }
                    Button { play = true } label: {
                        Label("Thiết lập chơi và kiểm tra H.264",systemImage:"wrench.and.screwdriver")
                            .font(.subheadline.bold()).foregroundStyle(gold)
                            .frame(maxWidth:.infinity,minHeight:44)
                    }
                    .accessibilityIdentifier("legacyPlaySettings")
                    Button { if playStation { panel = .phone } else { xbox = true } } label: {
                        Label("Chơi trên điện thoại",systemImage:"gamecontroller.fill")
                            .font(.title3).foregroundStyle(.white)
                            .frame(maxWidth:.infinity,minHeight:59)
                            .background(Color.black.opacity(0.65),in:Capsule())
                            .overlay(Capsule().stroke(.white.opacity(0.2)))
                    }
                }.padding(.horizontal,16).padding(.bottom,20)
            }
        }
        .preferredColorScheme(.dark).tint(gold)
        .onAppear { refresh(); scan() }
        .sheet(item:$panel) { page in
            NavigationStack {
                ScrollView {
                    Group {
                        switch page {
                        case .machines: playerSheet
                        case .phone: phoneSheet
                        case .catalog: HGHSettings(page:.catalog)
                        case .tv: HGHSettings(page:.tv)
                        }
                    }.padding(18)
                }
                .background(Color(white:0.075))
            }.presentationDetents([.large])
        }
        .fullScreenCover(isPresented:$play, onDismiss:{ translateNow = false; refresh() }) { PlayView(ip:ip, translateNow:translateNow && connectedRecord) }
        .fullScreenCover(isPresented:$xbox) { XboxView() }
    }
}
