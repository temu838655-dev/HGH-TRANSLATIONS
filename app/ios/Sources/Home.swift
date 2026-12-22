import SwiftUI
import GameController
import Security

private enum DashboardPage: String, Identifiable {
    case guide, scan, settings, translation, voice, captions, recognition, profiles, catalog, tv, video, still
    var id: String { rawValue }
}

private let sun = Color(red: 0.85, green: 0.71, blue: 0.46)
private let ink = Color(red: 0.086, green: 0.071, blue: 0.043)
private let surface = Color(red: 0.078, green: 0.078, blue: 0.098)
private let obsidian = Color(red: 0.035, green: 0.035, blue: 0.047)
private let mutedText = Color(red: 0.61, green: 0.60, blue: 0.62)
private let goldSurface = LinearGradient(
    colors: [Color(red: 0.91, green: 0.80, blue: 0.58), sun, Color(red: 0.76, green: 0.61, blue: 0.35)],
    startPoint: .topLeading, endPoint: .bottomTrailing)

private struct DarkMetal: ViewModifier {
    let radius: CGFloat
    let lit: Bool
    func body(content: Content) -> some View {
        let outline = RoundedRectangle(cornerRadius: radius, style: .continuous)
        content
            .background(surface.opacity(lit ? 0.94 : 0.88), in: outline)
            .overlay(outline.strokeBorder(lit ? sun.opacity(0.32) : Color.white.opacity(0.11), lineWidth: 0.8))
    }
}

private struct DashboardButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .contentShape(Rectangle())
            .scaleEffect(configuration.isPressed ? 0.98 : 1)
            .opacity(configuration.isPressed ? 0.85 : 1)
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
            HStack(spacing: 8) {
                Image(systemName: symbol).font(.subheadline.weight(.medium)).foregroundStyle(sun)
                Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(.white)
            }
            .frame(maxWidth: .infinity, minHeight: 44)
            .modifier(DarkMetal(radius: 12, lit: false))
        }
    }
    private var hero: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Image("HGHMark").resizable().scaledToFill()
                    .frame(width: 40, height: 40)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(sun.opacity(0.38), lineWidth: 0.8))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(nickname.isEmpty ? "Đặt tên của bạn" : nickname).font(.headline).foregroundStyle(.white)
                    Button(summary + "  ›") { before = true }.font(.caption).foregroundStyle(sun)
                }
                Spacer()
                Button("Sửa tên") { draft = nickname; rename = true }.font(.subheadline).foregroundStyle(mutedText).frame(minHeight: 40)
            }
            ProgressView(value: Double(2 - missing), total: 2).tint(sun)
            Button { before = true } label: {
                Text("Bắt đầu dịch").font(.headline).foregroundStyle(ink)
                    .frame(maxWidth: .infinity, minHeight: 46)
                    .background(goldSurface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            HStack(spacing: 10) {
                shortcut("Phụ đề TV", "tv", .tv)
                shortcut("Dịch video", "play.rectangle.fill", .video)
            }
        }
        .padding(16)
        .modifier(DarkMetal(radius: 16, lit: false))
        .padding(.vertical, 4)
        .alert("Tên người chơi", isPresented: $rename) {
            TextField("Tên của bạn", text: $draft)
            Button("Lưu") { nickname = String(draft.trimmingCharacters(in: .whitespacesAndNewlines).prefix(26)) }
            Button("Hủy", role: .cancel) {}
        }
        .sheet(isPresented: $before, onDismiss: {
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
                VStack(alignment:.leading,spacing:3) {
                    Text(title).font(.caption).foregroundStyle(mutedText)
                    Text(value).font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                }
                Spacer()
                Text(action).font(.subheadline.weight(.semibold)).foregroundStyle(ink).padding(.horizontal,14)
                    .frame(minHeight:36).background(goldSurface,in:RoundedRectangle(cornerRadius:10,style:.continuous))
            }.padding(14).modifier(DarkMetal(radius:14,lit:false))
        }.buttonStyle(.plain)
    }
    private var checklist: some View {
        ScrollView {
            VStack(alignment:.leading,spacing:12) {
                HStack {
                    Text("Trước khi chơi").font(.title2.weight(.semibold))
                    Spacer()
                    Button { before = false } label: { Image(systemName:"xmark").font(.subheadline.weight(.semibold)).foregroundStyle(mutedText).frame(width:36,height:36).modifier(DarkMetal(radius:10,lit:false)) }
                        .accessibilityLabel("Đóng")
                }
                Text(summary).font(.subheadline).foregroundStyle(sun)
                checkRow("Máy chơi game",addresses.isEmpty ? "Chưa ghép nối" : "Đã ghép \(addresses.count) máy","Ghép nối",nil)
                checkRow("Game",game == "default" ? "Chưa chọn game" : GameProfiles.title(game),"Chọn",.catalog)
                checkRow("Cách dịch",method,"Sửa",.translation)
                checkRow("Phụ đề trên TV",tv.approved ? "Đã ghép TV" : "TV tùy chọn","Nối",.tv)
                Button { openConnection = true; before = false } label: {
                    Text("Vẫn vào chơi").font(.headline).foregroundStyle(ink).frame(maxWidth:.infinity,minHeight:48)
                        .background(goldSurface,in:RoundedRectangle(cornerRadius:12,style:.continuous))
                }.padding(.top, 4)
            }.padding(20)
        }.background(obsidian).presentationDetents([.fraction(0.74),.large])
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
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(sun)
                .frame(width: 40, height: 40)
                .modifier(DarkMetal(radius: 12, lit: false))
        }.accessibilityLabel(label)
    }

    private var header: some View {
        HStack(alignment: .center, spacing: 12) {
            Image("HGHMark").resizable().scaledToFill()
                .frame(width: 44, height: 44)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(sun.opacity(0.38), lineWidth: 0.8))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text("HGH Translator")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(.white)
                    .lineLimit(1).minimumScaleFactor(0.75)
                Text("Tiếng Việt trong từng màn chơi").font(.caption).foregroundStyle(mutedText)
                    .lineLimit(1).minimumScaleFactor(0.75)
            }
            Spacer(minLength: 4)
            HStack(spacing: 8) {
                roundAction("questionmark", "Hướng dẫn", .guide)
                roundAction("gearshape", "Cài đặt", .settings)
            }
        }.padding(.top, 8).padding(.bottom, 4)
    }

    private func mode(_ reading: Bool, _ label: String, _ icon: String) -> some View {
        let chosen = narrate == reading
        return Button { narrate = reading } label: {
            Label(label, systemImage: icon)
                .font(.subheadline.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.75)
                .foregroundStyle(chosen ? ink : mutedText)
                .frame(maxWidth: .infinity, minHeight: 38)
                .background { if chosen { RoundedRectangle(cornerRadius: 8, style: .continuous).fill(goldSurface) } }
        }
        .accessibilityLabel(label)
        .accessibilityAddTraits(chosen ? [.isSelected] : [])
    }

    private var console: some View {
        VStack(spacing: 12) {
            HStack(spacing: 3) {
                mode(false, "Dịch", "character.book.closed")
                mode(true, "Thuyết minh", "waveform")
            }
            .padding(3).background(Color(red: 0.05, green: 0.05, blue: 0.067), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(.white.opacity(0.09), lineWidth: 0.8))
            Button { sheet = .scan } label: {
                HStack(spacing: 12) {
                    Image(systemName: "gamecontroller").font(.system(size: 22, weight: .medium))
                        .foregroundStyle(sun).frame(width: 36, height: 36)
                        .background(sun.opacity(0.10), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(model).font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                        Text(connection).font(.caption).foregroundStyle(mutedText)
                            .lineLimit(1).minimumScaleFactor(0.8)
                    }
                    Spacer()
                    Image(systemName: "wifi").font(.subheadline).foregroundStyle(sun)
                    Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(mutedText)
                }.padding(.horizontal, 4)
            }.accessibilityLabel("Tìm PlayStation")
            Button { showConnect = true } label: {
                HStack(spacing: 8) {
                    Image(systemName: paired ? "play.fill" : "link")
                    Text(paired ? "Chơi trên \(model)" : "Ghép và chơi PS4 / PS5")
                    Spacer(minLength: 0)
                    Image(systemName: "arrow.right").font(.subheadline.weight(.semibold))
                }.font(.subheadline.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.78)
                    .foregroundStyle(ink).padding(.horizontal, 16)
                    .frame(maxWidth: .infinity, minHeight: 46)
                    .background(goldSurface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }.accessibilityLabel("Ghép và chơi PS4 / PS5")
            Button { showXbox = true } label: {
                HStack {
                    Image(systemName: "xbox.logo").foregroundStyle(sun)
                    Text("Xbox One / Series X|S").font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                    Spacer()
                    Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(mutedText)
                }.padding(.horizontal, 8).frame(minHeight: 38)
            }.accessibilityLabel("Xbox One / Series X|S")
        }.padding(14).modifier(DarkMetal(radius: 16, lit: true))
    }

    private func strip(_ title: String, _ subtitle: String, _ symbol: String, _ page: DashboardPage) -> some View {
        Button { sheet = page } label: {
            HStack(spacing: 12) {
                Image(systemName: symbol).font(.system(size: 18, weight: .medium))
                    .foregroundStyle(sun).frame(width: 28)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                    Text(subtitle).font(.caption).foregroundStyle(mutedText)
                }.multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(mutedText)
            }.padding(.horizontal, 14).padding(.vertical, 12)
                .modifier(DarkMetal(radius: 14, lit: false))
        }.accessibilityLabel(title)
    }

    private func tile(_ title: String, _ detail: String, _ symbol: String, _ page: DashboardPage) -> some View {
        Button { sheet = page } label: {
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Image(systemName: symbol).font(.system(size: 18, weight: .medium)).foregroundStyle(sun)
                    Spacer()
                    Image(systemName: "arrow.up.right").font(.caption.weight(.semibold)).foregroundStyle(mutedText)
                }.frame(height: 22).padding(.bottom, 6)
                Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(.white).minimumScaleFactor(0.78)
                Text(detail).font(.caption).foregroundStyle(mutedText)
            }.lineLimit(1).padding(14).frame(maxWidth:.infinity, alignment:.leading)
                .modifier(DarkMetal(radius: 14, lit: false))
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
            VStack(spacing: 10) {
                header
                hero
                console
                strip("Phụ đề trên TV", "Samsung · LG · Android TV · Trình duyệt", "tv", .tv)
                strip("Dịch video trên web", "Mở video có phụ đề", "play.rectangle.fill", .video)
                HStack(spacing: 10) {
                    tile("Cách dịch", narrate ? "Đọc tiếng Việt" : engine == "openai" ? "OpenAI · PS" : engine == "gemini" ? "Gemini" : "Dịch máy", "character.bubble", .translation)
                    tile("Giọng đọc", String(format: "%.1f×", speed), "waveform", .voice)
                }
                HStack(spacing: 10) {
                    tile("Kho game", GameProfiles.title(game), "folder", .catalog)
                    tile("Phụ đề", "Kiểu hiển thị", "captions.bubble", .captions)
                }
                strip("Nhận diện/OCR", "Tốc độ và cách đọc văn bản", "viewfinder", .recognition)
                strip("Dịch phụ đề từ ảnh hoặc văn bản", "Mở thư viện ảnh hoặc nhập câu", "text.viewfinder", .still)
                strip("Hồ sơ game", "Quản lý tùy chọn theo trò chơi", "person.crop.rectangle", .profiles)
            }.padding(.horizontal, 16).padding(.bottom, 56)
                .frame(maxWidth: 560).frame(maxWidth: .infinity)
                .buttonStyle(DashboardButton())
        }
        .background {
            GeometryReader { geo in
                Image("HGHBackdrop").resizable().scaledToFill()
                    .frame(width: geo.size.width, height: geo.size.height)
                    .opacity(0.55)
                    .overlay(LinearGradient(colors: [obsidian.opacity(0.85), obsidian.opacity(0.72), obsidian.opacity(0.95)],
                                            startPoint: .top, endPoint: .bottom))
            }.ignoresSafeArea(edges: .bottom)
        }
        .background(obsidian.ignoresSafeArea())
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
