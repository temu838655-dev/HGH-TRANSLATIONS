import SwiftUI
import GameController
import Security

private enum DashboardPage: String, Identifiable {
    case guide, scan, settings, translation, voice, captions, recognition, profiles, catalog, tv, video, still
    var id: String { rawValue }
}

private let sun = Color(red: 0.145, green: 0.388, blue: 0.922)
private let sunLight = Color(red: 0.231, green: 0.510, blue: 0.965)
private let sunDeep = Color(red: 0.114, green: 0.306, blue: 0.847)
private let ink = Color.white
private let obsidian = Color(red: 0.894, green: 0.925, blue: 0.965)
private let primaryText = Color(red: 0.059, green: 0.090, blue: 0.165)
private let mutedText = Color(red: 0.200, green: 0.255, blue: 0.333)
private let microGold = Color(red: 0.114, green: 0.306, blue: 0.847)
private let goldSurface = LinearGradient(
    colors: [sunLight, sun, sunDeep],
    startPoint: .topLeading, endPoint: .bottomTrailing)
private let goldRim = LinearGradient(
    colors: [Color.white.opacity(0.95), sunLight.opacity(0.65), Color(red: 0.576, green: 0.773, blue: 0.992).opacity(0.8), Color.white.opacity(0.9)],
    startPoint: .topLeading, endPoint: .bottomTrailing)

private struct DarkMetal: ViewModifier {
    let radius: CGFloat
    let lit: Bool
    func body(content: Content) -> some View {
        let outline = RoundedRectangle(cornerRadius: radius, style: .continuous)
        let fill = LinearGradient(
            colors: lit
                ? [Color.white.opacity(0.96), Color(red: 0.945, green: 0.969, blue: 1.0).opacity(0.92), Color(red: 0.910, green: 0.945, blue: 0.988).opacity(0.94)]
                : [Color.white.opacity(0.94), Color(red: 0.961, green: 0.976, blue: 1.0).opacity(0.90), Color(red: 0.925, green: 0.953, blue: 0.988).opacity(0.92)],
            startPoint: .topLeading, endPoint: .bottomTrailing)
        let rim = LinearGradient(
            colors: lit
                ? [Color(red: 0.576, green: 0.773, blue: 0.992), Color(red: 0.749, green: 0.859, blue: 0.996), Color(red: 0.796, green: 0.835, blue: 0.882), Color(red: 0.576, green: 0.773, blue: 0.992).opacity(0.85)]
                : [Color(red: 0.796, green: 0.835, blue: 0.882), Color(red: 0.859, green: 0.918, blue: 0.996), Color(red: 0.796, green: 0.835, blue: 0.882), Color(red: 0.886, green: 0.910, blue: 0.941)],
            startPoint: .topLeading, endPoint: .bottomTrailing)
        content
            .background {
                ZStack(alignment: .top) {
                    outline.fill(.ultraThinMaterial)
                    outline.fill(fill)
                    outline.fill(LinearGradient(colors: [Color.white.opacity(lit ? 0.5 : 0.38), .clear], startPoint: .top, endPoint: .center))
                }
            }
            .overlay(outline.strokeBorder(rim, lineWidth: 1.15))
            .shadow(color: Color(red: 0.059, green: 0.14, blue: 0.28).opacity(lit ? 0.20 : 0.14), radius: lit ? 16 : 10, x: 0, y: lit ? 8 : 4)
    }
}

private struct PearlAmbient: View {
    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { context in
            let t = context.date.timeIntervalSinceReferenceDate
            Canvas { ctx, size in
                // Soft breathing glacial halo behind top header
                let pulse = 0.5 + 0.5 * sin(t * 0.9)
                let topRect = CGRect(x: size.width * 0.25, y: -40, width: size.width * 0.85, height: 280)
                ctx.fill(Path(ellipseIn: topRect), with: .color(Color(red: 0.376, green: 0.647, blue: 0.980).opacity(0.08 + 0.06 * pulse)))
                // Floating luminous pearl/ice motes
                for i in 0..<22 {
                    let seed = Double(i) * 1.73
                    let x = ((sin(seed * 2.1 + t * 0.16) * 0.5 + 0.5) * size.width)
                    let rawY = (seed * 73.0 - t * (10.0 + Double(i % 4) * 4.5)).truncatingRemainder(dividingBy: Double(max(1, size.height)))
                    let y = rawY < 0 ? rawY + Double(size.height) : rawY
                    let r = 1.6 + Double(i % 3) * 1.15
                    let a = 0.26 + 0.36 * (0.5 + 0.5 * sin(t * 1.4 + seed))
                    ctx.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)),
                             with: .color(i % 2 == 0 ? Color.white.opacity(a) : Color(red: 0.376, green: 0.647, blue: 0.980).opacity(a * 0.72)))
                }
            }
        }.allowsHitTesting(false)
    }
}

private struct Medallion: View {
    let symbol: String
    var size: CGFloat = 36
    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 11, style: .continuous)
        Image(systemName: symbol)
            .font(.system(size: size * 0.46, weight: .semibold))
            .foregroundStyle(sunDeep)
            .frame(width: size, height: size)
            .background(
                LinearGradient(colors: [Color.white.opacity(0.95), Color(red: 0.902, green: 0.945, blue: 0.992)],
                               startPoint: .topLeading, endPoint: .bottomTrailing),
                in: shape
            )
            .overlay(shape.strokeBorder(
                LinearGradient(colors: [Color.white, Color(red: 0.576, green: 0.773, blue: 0.992).opacity(0.6)],
                               startPoint: .topLeading, endPoint: .bottomTrailing),
                lineWidth: 0.9
            ))
            .shadow(color: sun.opacity(0.18), radius: 5, x: 0, y: 2)
    }
}

private struct DashboardButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .contentShape(Rectangle())
            .scaleEffect(configuration.isPressed ? 0.972 : 1)
            .brightness(configuration.isPressed ? 0.02 : 0)
            .animation(.spring(response: 0.24, dampingFraction: 0.68), value: configuration.isPressed)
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
    private var hero: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(nickname.isEmpty ? "Đặt tên của bạn" : nickname).font(.headline).foregroundStyle(primaryText)
                    Button(summary + "  ›") { before = true }.font(.caption).foregroundStyle(sun)
                }
                Spacer()
                Button("Sửa tên") { draft = nickname; rename = true }.font(.subheadline).foregroundStyle(mutedText).frame(minHeight: 38)
            }
            ProgressView(value: Double(2 - missing), total: 2).tint(sun)
        }
        .padding(.horizontal, 16).padding(.vertical, 12)
        .modifier(DarkMetal(radius: 16, lit: false))
        .contentShape(Rectangle())
        .onTapGesture { before = true }
        .padding(.vertical, 2)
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
                    Text(value).font(.subheadline.weight(.semibold)).foregroundStyle(primaryText)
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
                .frame(width: 46, height: 46)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(goldRim, lineWidth: 1))
                .shadow(color: sun.opacity(0.28), radius: 12, x: 0, y: 6)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text("HGH Translator")
                    .font(.system(size: 21, weight: .semibold))
                    .tracking(-0.3)
                    .foregroundStyle(primaryText)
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

    private func sectionHeader(_ title: String) -> some View {
        Text(title)
            .font(.system(size: 10, weight: .semibold))
            .tracking(1.6)
            .foregroundStyle(microGold)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 4)
            .padding(.top, 8)
    }

    private func mode(_ reading: Bool, _ label: String, _ icon: String) -> some View {
        let chosen = narrate == reading
        return Button { narrate = reading } label: {
            Label(label, systemImage: icon)
                .font(.subheadline.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.75)
                .foregroundStyle(chosen ? ink : mutedText)
                .frame(maxWidth: .infinity, minHeight: 40)
                .background {
                    if chosen {
                        RoundedRectangle(cornerRadius: 9, style: .continuous).fill(goldSurface)
                            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(goldRim, lineWidth: 0.9))
                            .shadow(color: sun.opacity(0.3), radius: 8, x: 0, y: 3)
                    }
                }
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
            .padding(3)
            .background(LinearGradient(colors: [Color(red: 0.878, green: 0.918, blue: 0.969).opacity(0.85), Color(red: 0.941, green: 0.965, blue: 0.992).opacity(0.88)], startPoint: .top, endPoint: .bottom),
                        in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(Color.white.opacity(0.85), lineWidth: 0.9))
            Button { sheet = .scan } label: {
                HStack(spacing: 12) {
                    Medallion(symbol: "gamecontroller", size: 38)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(model).font(.subheadline.weight(.semibold)).foregroundStyle(primaryText)
                        Text(connection).font(.caption).foregroundStyle(mutedText)
                            .lineLimit(1).minimumScaleFactor(0.8)
                    }
                    Spacer()
                    Image(systemName: "wifi").font(.subheadline).foregroundStyle(sunLight)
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
                    .frame(maxWidth: .infinity, minHeight: 50)
                    .background {
                        ZStack(alignment: .top) {
                            RoundedRectangle(cornerRadius: 14, style: .continuous).fill(goldSurface)
                            RoundedRectangle(cornerRadius: 14, style: .continuous).fill(LinearGradient(colors: [Color.white.opacity(0.28), .clear], startPoint: .top, endPoint: .center))
                        }
                    }
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(goldRim, lineWidth: 1))
                    .shadow(color: sun.opacity(0.36), radius: 14, x: 0, y: 7)
            }.accessibilityLabel("Ghép và chơi PS4 / PS5")
            Button { showXbox = true } label: {
                HStack(spacing: 12) {
                    Medallion(symbol: "xbox.logo", size: 34)
                    Text("Xbox One / Series X|S").font(.subheadline.weight(.semibold)).foregroundStyle(primaryText)
                    Spacer()
                    Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(sunLight.opacity(0.7))
                }.padding(.horizontal, 8).padding(.vertical, 4).frame(minHeight: 44)
                    .modifier(DarkMetal(radius: 14, lit: false))
            }.accessibilityLabel("Xbox One / Series X|S")
        }.padding(14).modifier(DarkMetal(radius: 20, lit: true))
    }

    private func strip(_ title: String, _ subtitle: String, _ symbol: String, _ page: DashboardPage) -> some View {
        Button { sheet = page } label: {
            HStack(spacing: 13) {
                Medallion(symbol: symbol, size: 38)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(primaryText)
                    Text(subtitle).font(.caption).foregroundStyle(mutedText)
                }.multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(sunLight.opacity(0.75))
            }.padding(.horizontal, 13).padding(.vertical, 11)
                .modifier(DarkMetal(radius: 16, lit: false))
        }.accessibilityLabel(title)
    }

    private func tile(_ title: String, _ detail: String, _ symbol: String, _ page: DashboardPage) -> some View {
        Button { sheet = page } label: {
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Medallion(symbol: symbol, size: 34)
                    Spacer()
                    Image(systemName: "arrow.up.right").font(.caption.weight(.semibold)).foregroundStyle(mutedText)
                }.padding(.bottom, 8)
                Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(primaryText).minimumScaleFactor(0.78)
                Text(detail).font(.caption).foregroundStyle(mutedText)
            }.lineLimit(1).padding(13).frame(maxWidth:.infinity, alignment:.leading)
                .modifier(DarkMetal(radius: 16, lit: false))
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
                sectionHeader("ĐIỀU KHIỂN CHÍNH")
                console
                sectionHeader("HIỂN THỊ & NỘI DUNG")
                strip("Phụ đề trên TV", "Google TV · LG webOS · Samsung Tizen", "tv", .tv)
                strip("Dịch video trên web", "Mở video có phụ đề", "play.rectangle.fill", .video)
                sectionHeader("CÔNG CỤ & CẤU HÌNH")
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
            }.padding(.horizontal, 16).padding(.bottom, 58)
                .frame(maxWidth: 560).frame(maxWidth: .infinity)
                .buttonStyle(DashboardButton())
        }
        .background {
            GeometryReader { geo in
                ZStack {
                    Image("HGHBackdrop").resizable().scaledToFill()
                        .frame(width: geo.size.width, height: geo.size.height)
                        .opacity(0.86)
                        .overlay(LinearGradient(colors: [obsidian.opacity(0.28), obsidian.opacity(0.46), obsidian.opacity(0.22)],
                                                startPoint: .top, endPoint: .bottom))
                    PearlAmbient()
                }
            }.ignoresSafeArea(edges: .bottom)
        }
        .background(obsidian.ignoresSafeArea())
        .preferredColorScheme(.light)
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
