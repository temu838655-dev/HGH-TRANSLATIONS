import SwiftUI
import GameController
import Security

private enum DashboardPage: String, Identifiable {
    case guide, scan, settings, translation, voice, captions, recognition, profiles, catalog, tv, video, still
    var id: String { rawValue }
}

private let sun = Color(red: 1, green: 0.79, blue: 0.41)
private let goldSurface = LinearGradient(
    colors: [Color(red: 1, green: 0.93, blue: 0.73), sun, Color(red: 0.95, green: 0.58, blue: 0.18)],
    startPoint: .topLeading, endPoint: .bottomTrailing)

private struct DarkMetal: ViewModifier {
    let radius: CGFloat
    let lit: Bool
    func body(content: Content) -> some View {
        let outline = RoundedRectangle(cornerRadius: radius, style: .continuous)
        let highlight = LinearGradient(
            stops: [.init(color: sun.opacity(lit ? 1 : 0.8), location: 0),
                    .init(color: .white.opacity(0.14), location: 0.31),
                    .init(color: .white.opacity(0.08), location: 0.65),
                    .init(color: sun.opacity(lit ? 0.93 : 0.5), location: 1)],
            startPoint: .topLeading, endPoint: .bottomTrailing)
        content
            .background {
                ZStack {
                    LinearGradient(colors: [Color(red:0.06,green:0.24,blue:0.43), Color(red:0.03,green:0.09,blue:0.19)],
                                   startPoint: .topLeading, endPoint: .bottomTrailing)
                    RadialGradient(colors: [sun.opacity(lit ? 0.23 : 0.13), .clear],
                                   center: .topLeading, startRadius: 0, endRadius: 112)
                    RadialGradient(colors: [sun.opacity(lit ? 0.14 : 0.06), .clear],
                                   center: .bottomTrailing, startRadius: 0, endRadius: 90)
                }.clipShape(outline)
            }
            .overlay(outline.strokeBorder(highlight, lineWidth: lit ? 1.4 : 1))
            .shadow(color: .black.opacity(0.45), radius: 7, y: 4)
            .shadow(color: sun.opacity(lit ? 0.14 : 0.04), radius: 10)
    }
}

private struct DashboardButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .contentShape(Rectangle())
            .scaleEffect(configuration.isPressed ? 0.973 : 1)
            .opacity(configuration.isPressed ? 0.8 : 1)
            .animation(.easeOut(duration: 0.14), value: configuration.isPressed)
    }
}

struct Home: View {
    @AppStorage("hgh.narrate") private var narrate = false
    @AppStorage("hgh.engine") private var engine = "local"
    @AppStorage("hgh.game") private var game = "default"
    @AppStorage("hgh.speed") private var speed = 1.0
    @AppStorage("hgh.ps5") private var ps5 = true
    @State private var sheet: DashboardPage?
    @State private var showPlay = false
    @State private var showXbox = false
    @State private var showConnect = false
    @State private var addresses: [String] = []
    @State private var ip = ""

    @AppStorage("hgh.nickname") private var nickname = ""
    @State private var draft = ""
    @State private var rename = false
    @State private var before = false
    @State private var nextPage: DashboardPage?
    @State private var openConnection = false
    @ObservedObject private var tv = TvSender.shared

    private var missing: Int { (addresses.isEmpty ? 1 : 0) + (game == "default" ? 1 : 0) }
    private var summary: String { missing == 0 ? "Xem thiết lập trước khi chơi" : "Còn \(missing) bước trước khi chơi" }
    private var method: String {
        if engine == "openai" { return PersonalGemini.openAIConfigured ? "OpenAI · Có khóa" : "OpenAI · Thiếu khóa" }
        if engine == "gemini" { return PersonalGemini.configured ? "Gemini · Có khóa" : "Gemini · Thiếu khóa" }
        return "Dịch trên máy"
    }
    private func shortcut(_ title:String,_ symbol:String,_ route:DashboardPage) -> some View {
        Button { sheet = route } label: {
            VStack {
                Image(systemName:symbol).font(.title2).frame(width:54,height:54)
                    .background(Color(red:0.04,green:0.21,blue:0.39),in:Circle())
                    .overlay(Circle().stroke(.cyan.opacity(0.65)))
                Text(title).font(.subheadline.bold())
            }.frame(maxWidth:.infinity).foregroundStyle(.white)
        }
    }
    private var hero: some View {
        VStack(spacing:12) {
            VStack {
                HStack {
                    Text(nickname.isEmpty ? "Đặt tên của bạn" : nickname).font(.title3.bold())
                    Spacer()
                    Button("Sửa tên") { draft = nickname; rename = true }.foregroundStyle(sun).frame(minHeight:44)
                }
                ProgressView(value:Double(2-missing),total:2).tint(.cyan)
            }.padding(16).modifier(DarkMetal(radius:22,lit:false))
            Button(summary + "  ›") { before = true }.foregroundStyle(sun).frame(minHeight:44)
            ZStack {
                Ellipse().stroke(.cyan.opacity(0.7)).frame(height:84)
                HStack(spacing:0) {
                    shortcut("Phụ đề TV","tv",.tv)
                    Button { before = true } label: {
                        Image("PocketPad").resizable().scaledToFit().frame(maxWidth:156).shadow(color:.cyan.opacity(0.5),radius:16)
                    }.accessibilityLabel("Bắt đầu dịch")
                    shortcut("Dịch video","play.rectangle.fill",.video)
                }
            }
            Button("Bắt đầu dịch") { before = true }.font(.largeTitle.bold()).foregroundStyle(.white)
            Text("Dịch và thuyết minh tiếng Việt").foregroundStyle(.cyan)
        }.padding(.vertical,10)
        .alert("Tên người chơi",isPresented:$rename) {
            TextField("Tên của bạn",text:$draft)
            Button("Lưu") { nickname = String(draft.trimmingCharacters(in:.whitespacesAndNewlines).prefix(26)) }
            Button("Hủy",role:.cancel) {}
        }
        .sheet(isPresented:$before,onDismiss:{
            if openConnection { openConnection = false; showConnect = true }
            else { sheet = nextPage; nextPage = nil }
        }) { checklist }
    }
    private func checkRow(_ title:String,_ value:String,_ action:String,_ route:DashboardPage?) -> some View {
        Button {
            nextPage = route
            openConnection = route == nil
            before = false
        } label: {
            HStack {
                VStack(alignment:.leading,spacing:5) {
                    Text(title).font(.subheadline).foregroundStyle(.cyan)
                    Text(value).font(.headline).foregroundStyle(.white)
                }
                Spacer()
                Text(action).font(.subheadline.bold()).foregroundStyle(.black).padding(.horizontal,15)
                    .frame(minHeight:44).background(goldSurface,in:Capsule())
            }.padding(14).modifier(DarkMetal(radius:18,lit:false))
        }.buttonStyle(.plain)
    }
    private var checklist: some View {
        ScrollView {
            VStack(alignment:.leading,spacing:14) {
                HStack {
                    Text("Trước khi chơi").font(.largeTitle.bold())
                    Spacer()
                    Button { before = false } label: { Image(systemName:"xmark.circle.fill").font(.largeTitle) }
                        .accessibilityLabel("Đóng")
                }
                Text(summary).foregroundStyle(sun)
                checkRow("Máy chơi game",addresses.isEmpty ? "Chưa ghép nối" : "Đã ghép \(addresses.count) máy","Ghép nối",nil)
                checkRow("Game",game == "default" ? "Chưa chọn game" : GameProfiles.title(game),"Chọn",.catalog)
                checkRow("Cách dịch",method,"Sửa",.translation)
                checkRow("Phụ đề trên TV",tv.approved ? "Đã ghép TV" : "TV tùy chọn","Nối",.tv)
                Button { openConnection = true; before = false } label: {
                    Text("Vẫn vào chơi").font(.headline).foregroundStyle(.black).frame(maxWidth:.infinity,minHeight:56)
                        .background(goldSurface,in:Capsule())
                }
            }.padding(20)
        }.background(Color(red:0.03,green:0.11,blue:0.22)).presentationDetents([.fraction(0.77),.large])
            .presentationDragIndicator(.visible)
    }

    private var model: String { ps5 ? "PS5" : "PS4" }
    private var paired: Bool { addresses.contains(ip) }
    private var connection: String {
        if ip.isEmpty { return "Chưa ghép nối" }
        return (paired ? "Đã ghép · " : "Địa chỉ · ") + ip
    }

    // Query only names and dates; pairing keys stay in the playback layer.
    private func reloadAddresses() {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "vn.hgh.remoteplay",
            kSecMatchLimit as String: kSecMatchLimitAll,
            kSecReturnAttributes as String: true
        ]
        var records: CFTypeRef?
        let result = SecItemCopyMatching(query as CFDictionary, &records)
        guard result == errSecSuccess, let rows = records as? [[String:Any]] else {
            addresses = []
            return
        }
        let dateKey = kSecAttrModificationDate as String
        let recent = rows.sorted {
            ($0[dateKey] as? Date ?? .distantPast) > ($1[dateKey] as? Date ?? .distantPast)
        }
        let prefix = model + ":"
        addresses = recent.compactMap { row in
            guard let name = row[kSecAttrAccount as String] as? String, name.hasPrefix(prefix) else { return nil }
            return String(name.dropFirst(prefix.count))
        }
        if ip.isEmpty, let newest = addresses.first { ip = newest }
    }

    private func roundAction(_ symbol: String, _ label: String, _ page: DashboardPage) -> some View {
        Button { sheet = page } label: {
            Image(systemName: symbol)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(goldSurface)
                .frame(width: 44, height: 44)
                .modifier(DarkMetal(radius: 22, lit: false))
        }.accessibilityLabel(label)
    }

    private var header: some View {
        HStack(alignment: .top, spacing: 9) {
            Image("HGHMark").resizable().scaledToFill()
                .frame(width: 50, height: 50)
                .clipShape(RoundedRectangle(cornerRadius: 14))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(sun.opacity(0.7)))
                .shadow(color: sun.opacity(0.28), radius: 9)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 3) {
                Text("HGH Translator")
                    .font(.system(size: 24, weight: .heavy, design: .rounded))
                    .lineLimit(1).minimumScaleFactor(0.66)
                Text("Tiếng Việt trong từng màn chơi").font(.subheadline).foregroundStyle(.white.opacity(0.8))
                    .lineLimit(1).minimumScaleFactor(0.7)
            }
            Spacer(minLength: 0)
            HStack(spacing: 6) {
                roundAction("questionmark", "Hướng dẫn", .guide)
                roundAction("gearshape.fill", "Cài đặt", .settings)
            }.padding(.top, 52)
        }.padding(.top, 7)
    }

    private func mode(_ reading: Bool, _ label: String, _ icon: String) -> some View {
        let chosen = narrate == reading
        return Button { narrate = reading } label: {
            Label(label, systemImage: icon)
                .font(.subheadline.bold()).lineLimit(1).minimumScaleFactor(0.75)
                .foregroundStyle(chosen ? Color.black : Color.white.opacity(0.76))
                .frame(maxWidth: .infinity, minHeight: 40)
                .background { if chosen { Capsule().fill(goldSurface) } }
        }
        .accessibilityLabel(label)
        .accessibilityAddTraits(chosen ? [.isSelected] : [])
    }

    private var console: some View {
        VStack(spacing: 12) {
            HStack(spacing: 4) {
                mode(false, "Dịch", "character.book.closed")
                mode(true, "Thuyết minh", "waveform")
            }
            .padding(4).background(.black.opacity(0.55), in: Capsule())
            .overlay(Capsule().stroke(.white.opacity(0.13)))
            Button { sheet = .scan } label: {
                HStack(spacing: 13) {
                    Image(systemName: "gamecontroller.fill").font(.system(size: 36))
                        .foregroundStyle(goldSurface).shadow(color: sun.opacity(0.3), radius: 8)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(model).font(.headline.bold())
                        Text(connection).font(.subheadline).foregroundStyle(.secondary)
                            .lineLimit(1).minimumScaleFactor(0.8)
                    }
                    Spacer()
                    Image(systemName: "wifi").foregroundStyle(sun)
                    Image(systemName: "chevron.right").font(.caption.bold()).foregroundStyle(.secondary)
                }.padding(.horizontal, 5)
            }.accessibilityLabel("Tìm PlayStation")
            Button { showConnect = true } label: {
                HStack(spacing: 9) {
                    Image(systemName: paired ? "play.fill" : "link")
                    Text(paired ? "Chơi trên \(model)" : "Ghép và chơi PS4 / PS5")
                    Spacer(minLength: 0)
                    Image(systemName: "arrow.right")
                }.font(.headline).lineLimit(1).minimumScaleFactor(0.78)
                    .foregroundStyle(.black).padding(.horizontal, 18)
                    .frame(maxWidth: .infinity, minHeight: 49)
                    .background(goldSurface, in: Capsule())
                    .overlay(Capsule().stroke(.white.opacity(0.4)))
                    .shadow(color: .orange.opacity(0.30), radius: 11, y: 2)
            }.accessibilityLabel("Ghép và chơi PS4 / PS5")
            Button { showXbox = true } label: {
                HStack {
                    Image(systemName: "xbox.logo").foregroundStyle(sun)
                    Text("Xbox One / Series X|S").font(.subheadline.bold())
                    Spacer()
                    Image(systemName: "chevron.right").font(.caption.bold()).foregroundStyle(.secondary)
                }.padding(.horizontal, 7).frame(minHeight: 34)
            }.accessibilityLabel("Xbox One / Series X|S")
        }.padding(14).modifier(DarkMetal(radius: 26, lit: true))
    }

    private func strip(_ title: String, _ subtitle: String, _ symbol: String, _ page: DashboardPage) -> some View {
        Button { sheet = page } label: {
            HStack(spacing: 13) {
                Image(systemName: symbol).font(.system(size: 23, weight: .medium))
                    .foregroundStyle(goldSurface).frame(width: 36)
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).font(.headline)
                    Text(subtitle).font(.caption).foregroundStyle(.white.opacity(0.72))
                }.multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.caption.bold()).foregroundStyle(.secondary)
            }.padding(.horizontal, 14).padding(.vertical, 11)
                .modifier(DarkMetal(radius: 20, lit: false))
        }.accessibilityLabel(title)
    }

    private func tile(_ title: String, _ detail: String, _ symbol: String, _ page: DashboardPage) -> some View {
        Button { sheet = page } label: {
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Image(systemName: symbol).font(.system(size: 22, weight: .semibold)).foregroundStyle(goldSurface)
                    Spacer()
                    Image(systemName: "arrow.up.right").font(.caption.bold()).foregroundStyle(.secondary)
                }.frame(height: 25).padding(.bottom, 3)
                Text(title).font(.headline).minimumScaleFactor(0.78)
                Text(detail).font(.subheadline).foregroundStyle(sun)
            }.lineLimit(1).padding(13).frame(maxWidth:.infinity, alignment:.leading)
                .modifier(DarkMetal(radius: 20, lit: false))
        }.accessibilityLabel(title).accessibilityValue(detail)
    }

    @ViewBuilder private func page(_ page: DashboardPage) -> some View {
        switch page {
        case .guide: QuickGuide()
        case .scan: FindConsole(ip: $ip, ps5: $ps5, addresses: addresses)
        case .settings: HGHSettings(page: .hub)
        case .translation: HGHSettings(page: .translation)
        case .voice: HGHSettings(page: .voice)
        case .recognition: HGHSettings(page:.recognition)
        case .captions: HGHSettings(page: .captions)
        case .profiles: HGHSettings(page: .profiles)
        case .catalog: HGHSettings(page: .catalog)
        case .tv: HGHSettings(page: .tv)
        case .video: WebVideoView()
        case .still: Subtitles()
        }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 11) {
                header
                hero
                console
                strip("Phụ đề trên TV", "Samsung · LG · Android TV · Trình duyệt", "tv", .tv)
                strip("Dịch video trên web", "Mở video có phụ đề", "play.rectangle.fill", .video)
                HStack(spacing: 11) {
                    tile("Cách dịch", narrate ? "Đọc tiếng Việt" : engine == "openai" ? "OpenAI · PS" : engine == "gemini" ? "Gemini" : "Dịch máy", "character.bubble", .translation)
                    tile("Giọng đọc", String(format: "%.1f×", speed), "waveform", .voice)
                }
                HStack(spacing: 11) {
                    tile("Kho game", GameProfiles.title(game), "folder.fill", .catalog)
                    tile("Phụ đề", "Kiểu hiển thị", "captions.bubble.fill", .captions)
                }
                strip("Nhận diện/OCR", "Tốc độ và cách đọc văn bản", "viewfinder", .recognition)
                strip("Dịch phụ đề từ ảnh hoặc văn bản", "Mở thư viện ảnh hoặc nhập câu", "text.viewfinder", .still)
                strip("Hồ sơ game", "Quản lý tùy chọn theo trò chơi", "person.crop.rectangle", .profiles)
            }.padding(.horizontal, 15).padding(.bottom, 86)
                .frame(maxWidth: 590).frame(maxWidth: .infinity)
                .buttonStyle(DashboardButton())
        }
        .background {
            GeometryReader { geo in
                Image("HGHBackdrop").resizable()
                    .frame(width:geo.size.width,height:geo.size.height)
                    .overlay(LinearGradient(colors:[Color.blue.opacity(0.23), .black.opacity(0.7), .blue.opacity(0.15)],
                                            startPoint:.top,endPoint:.bottom))
            }.ignoresSafeArea(edges: .bottom)
        }
        .background(Color.black.ignoresSafeArea())
        .preferredColorScheme(.dark)
        .sheet(item: $sheet) { route in page(route).tint(sun) }
        .fullScreenCover(isPresented:$showPlay, onDismiss:reloadAddresses) { PlayView(ip:ip) }
        .fullScreenCover(isPresented:$showConnect, onDismiss:reloadAddresses) { ConnectDashboard(ip:$ip) }
        .fullScreenCover(isPresented:$showXbox) { XboxView() }
        .onAppear(perform:reloadAddresses)
        .onChange(of: ps5) { _ in ip = ""; reloadAddresses() }
    }
}

private struct FindConsole: View {
    @Binding var ip: String
    @Binding var ps5: Bool
    let addresses: [String]
    @Environment(\.dismiss) private var dismiss
    @State private var busy = false
    @State private var result = ""
    @State private var padName = ""

    var body: some View {
        NavigationStack {
            Form {
                Section("Máy chơi game") {
                    Picker("Hệ máy", selection: $ps5) {
                        Text("PS5").tag(true)
                        Text("PS4").tag(false)
                    }.pickerStyle(.segmented)
                    TextField("IPv4 hoặc để trống để tự dò", text: $ip).keyboardType(.decimalPad)
                    Button {
                        busy = true
                        result = ""
                        let target = ip
                        Task {
                            result = await Task.detached { discover(target) }.value
                            busy = false
                        }
                    } label: {
                        HStack {
                            Label(busy ? "Đang tìm máy…" : "Dò trong mạng", systemImage: "wifi")
                            if busy { Spacer(); ProgressView() }
                        }
                    }.disabled(busy)
                }
                if !result.isEmpty {
                    Section("Kết quả") {
                        ForEach(result.components(separatedBy:"\n"), id:\.self) { line in
                            let parts = line.components(separatedBy:" · ")
                            if parts.count == 2 {
                                Button(line) { ip = parts[0]; dismiss() }
                            } else { Text(line) }
                        }
                    }
                }
                if !addresses.isEmpty {
                    Section("Máy đã ghép") {
                        ForEach(addresses, id:\.self) { host in
                            Button(host) { ip = host; dismiss() }
                        }
                    }
                }
                Section("Tay cầm") {
                    Button("Kiểm tra tay cầm") {
                        padName = GCController.controllers().first?.vendorName ?? "Chưa kết nối tay cầm"
                    }
                    if !padName.isEmpty { Text(padName) }
                }
                Text("Kết nối điện thoại và PlayStation cùng Wi-Fi, bật Remote Play và cấp quyền mạng cục bộ. Nếu không tìm thấy máy, nhập địa chỉ IPv4 hiển thị trong cài đặt mạng của máy.")
            }
            .navigationTitle("Tìm PlayStation")
            .toolbar { Button("Xong") { dismiss() } }
        }
    }
}

private struct QuickGuide: View {
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            List {
                Section("Bắt đầu") {
                    Label("Chọn dòng PS5 hoặc PS4 để tìm máy trong cùng mạng Wi-Fi. Sau đó bấm Ghép và chơi, nhập Account ID và mã liên kết.", systemImage:"gamecontroller")
                    Label("Trong Kho game, chọn đúng hệ máy và trò chơi. Tùy chỉnh cách dịch và giọng đọc trước khi chơi.", systemImage:"folder")
                    Label("Chọn Dịch để chuyển lời thoại sang tiếng Việt. Chọn Thuyết minh khi nội dung trên màn hình đã là tiếng Việt.", systemImage:"waveform")
                }
                Section("Thử trước khi ghép") {
                    Text("Mở Ghép và chơi PS4 / PS5 rồi chọn Thử H.264 và Vietsub để kiểm tra hình ảnh, nhận diện phụ đề và xoay màn hình.")
                }
                Section("Xbox") {
                    Text("Mở Xbox One / Series X|S để xem hướng dẫn thiết lập cho tài khoản Microsoft và chế độ chơi từ xa.")
                }
            }
            .navigationTitle("Hướng dẫn")
            .toolbar { Button("Xong") { dismiss() } }
        }
    }
}
