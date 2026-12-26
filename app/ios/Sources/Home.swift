import SwiftUI
import GameController
import Security

private enum DashboardPage: String, Identifiable {
    case player, journal, guide, scan, settings, translation, voice, captions, profiles, catalog, tv, video
    var id: String { rawValue }
}

private let sun = Color(red: 1, green: 0.776, blue: 0.50)
private let sunLight = Color(red: 1, green: 0.875, blue: 0.627)
private let sunDeep = Color(red: 0.94, green: 0.63, blue: 0.33)
private let ink = Color(red: 0.082, green: 0.063, blue: 0.031)
private let obsidian = Color(red: 0.031, green: 0.035, blue: 0.047)
private let primaryText = Color(red: 0.969, green: 0.957, blue: 0.933)
private let mutedText = Color(red: 0.706, green: 0.698, blue: 0.737)
private let microGold = Color(red: 0.831, green: 0.722, blue: 0.510)
private let goldSurface = LinearGradient(
    colors: [sunLight, sun, sunDeep],
    startPoint: .topLeading, endPoint: .bottomTrailing)
private let goldRim = LinearGradient(
    colors: [Color(red: 1.0, green: 0.96, blue: 0.88).opacity(0.80), sunLight.opacity(0.38), sunDeep.opacity(0.28), sunLight.opacity(0.55)],
    startPoint: .topLeading, endPoint: .bottomTrailing)

struct ConsoleBackdrop: View {
    var body: some View {
        GeometryReader { size in
            Image("HGHBackdrop").resizable().scaledToFill()
                .frame(width:size.size.width,height:size.size.height).clipped()
                .overlay(LinearGradient(colors:[.black.opacity(0.38),.black.opacity(0.8)],startPoint:.top,endPoint:.bottom))
        }.ignoresSafeArea().allowsHitTesting(false)
    }
}

struct DarkMetal: ViewModifier {
    let radius: CGFloat
    let lit: Bool
    func body(content: Content) -> some View {
        let outline = RoundedRectangle(cornerRadius: radius, style: .continuous)
        let fill = LinearGradient(
            colors: lit
                ? [Color(red: 0.22, green: 0.19, blue: 0.18).opacity(0.88), Color(red: 0.14, green: 0.13, blue: 0.145).opacity(0.86), Color(red: 0.1, green: 0.097, blue: 0.11).opacity(0.90)]
                : [Color(red: 0.19, green: 0.18, blue: 0.175).opacity(0.85), Color(red: 0.135, green: 0.13, blue: 0.145).opacity(0.83), Color(red: 0.094, green: 0.094, blue: 0.106).opacity(0.88)],
            startPoint: .topLeading, endPoint: .bottomTrailing)
        let rim = LinearGradient(
            colors: lit
                ? [sunLight.opacity(0.76), Color.white.opacity(0.26), Color.clear, sun.opacity(0.24)]
                : [sunLight.opacity(0.52), Color.white.opacity(0.16), Color.clear, sun.opacity(0.15)],
            startPoint: .topLeading, endPoint: .bottomTrailing)
        content
            .background {
                ZStack(alignment: .top) {
                    outline.fill(.ultraThinMaterial)
                    outline.fill(fill).opacity(0.62)
                    outline.strokeBorder(LinearGradient(colors:[.white.opacity(0.35),.clear,sun.opacity(0.12)],startPoint:.topLeading,endPoint:.bottomTrailing),lineWidth:1)
                    outline.fill(LinearGradient(colors: [Color.white.opacity(lit ? 0.09 : 0.06), .clear], startPoint: .top, endPoint: .center))
                }
            }
            .overlay(outline.strokeBorder(rim, lineWidth: 0.9))
            .shadow(color: .black.opacity(lit ? 0.55 : 0.40), radius: lit ? 16 : 9, x: 0, y: lit ? 8 : 5)
    }
}

private struct PearlAmbient: View {
    @Environment(\.accessibilityReduceMotion) private var reduced
    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 24.0, paused: reduced)) { context in
            let t = context.date.timeIntervalSinceReferenceDate
            Canvas { ctx, size in
                let pulse = 0.5 + 0.5 * sin(t * 0.9)
                let topRect = CGRect(x: size.width * 0.25, y: -40, width: size.width * 0.85, height: 280)
                ctx.fill(Path(ellipseIn: topRect), with: .color(Color(red: 1, green: 0.776, blue: 0.50).opacity(0.06 + 0.05 * pulse)))
                for i in 0..<22 {
                    let seed = Double(i) * 1.73
                    let x = ((sin(seed * 2.1 + t * 0.16) * 0.5 + 0.5) * size.width)
                    let rawY = (seed * 73.0 - t * (10.0 + Double(i % 4) * 4.5)).truncatingRemainder(dividingBy: Double(max(1, size.height)))
                    let y = rawY < 0 ? rawY + Double(size.height) : rawY
                    let r = 1.4 + Double(i % 3) * 1.05
                    let a = 0.24 + 0.34 * (0.5 + 0.5 * sin(t * 1.4 + seed))
                    ctx.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)),
                             with: .color(i % 2 == 0 ? Color(red: 1, green: 0.875, blue: 0.627).opacity(a) : Color(red: 1, green: 0.776, blue: 0.50).opacity(a * 0.7)))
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
            .font(.system(size: size * 0.46, weight: .medium))
            .foregroundStyle(sunLight)
            .frame(width: size, height: size)
            .background(
                LinearGradient(colors: [Color(red: 0.15, green: 0.14, blue: 0.175), Color(red: 0.082, green: 0.078, blue: 0.10)],
                               startPoint: .topLeading, endPoint: .bottomTrailing),
                in: shape
            )
            .overlay(shape.strokeBorder(
                LinearGradient(colors: [sunLight.opacity(0.45), Color.white.opacity(0.1), sunDeep.opacity(0.2)],
                               startPoint: .topLeading, endPoint: .bottomTrailing),
                lineWidth: 0.9
            ))
            .shadow(color: .black.opacity(0.42), radius: 4, x: 0, y: 2)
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
    @AppStorage("player.refresh") private var revision = ""
    @State private var sheet: DashboardPage?
    @State private var showPlay = false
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
        if engine == "groq" { return PersonalGemini.groqConfigured ? "Groq · Có khóa" : "Groq · Thiếu khóa" }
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
        .modifier(DarkMetal(radius: 20, lit: false))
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
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Image("HGHMark").resizable().scaledToFill()
                    .frame(width: 46, height: 46)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(goldRim, lineWidth: 1))
                    .shadow(color: sun.opacity(0.28), radius: 12, x: 0, y: 6)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text("HGH Translator")
                        .font(.system(size:23,weight:.black,design:.rounded))
                        .tracking(-0.6)
                        .foregroundStyle(LinearGradient(stops:[
                            .init(color:.white,location:0),
                            .init(color:sunLight,location:0.34),
                            .init(color:Color(red:1,green:0.96,blue:0.85),location:0.48),
                            .init(color:sunDeep,location:0.54),
                            .init(color:sunLight,location:0.90)
                        ],startPoint:.top,endPoint:.bottom))
                        .shadow(color:Color(red:0.56,green:0.28,blue:0.09),radius:0,x:0.4,y:1.2)
                        .shadow(color:Color(red:0.22,green:0.10,blue:0.04),radius:0,x:0.5,y:1)
                        .shadow(color:.black.opacity(0.85),radius:3,y:3)
                        .lineLimit(1).minimumScaleFactor(0.65)
                    Text("Hiểu từng lời thoại").font(.caption).foregroundStyle(mutedText)
                        .lineLimit(1).minimumScaleFactor(0.75)
                }
            }.frame(maxWidth: .infinity, alignment: .leading).padding(.trailing, 70)
            HStack(spacing: 8) {
                roundAction("questionmark", "Hướng dẫn", .guide)
                Button { sheet = .player } label: {
                    HStack {
                        Image(systemName:"person.crop.circle.fill")
                        Text(nickname.isEmpty ? "Người chơi 1" : nickname).lineLimit(1)
                        Spacer(minLength:1)
                        Text("\(PlayerPoints.scores[PlayerPoints.name] ?? 0) đ")
                    }.font(.subheadline.bold()).foregroundStyle(PlayerPoints.tint(PlayerPoints.name))
                        .padding(.horizontal,14).frame(height:44).modifier(DarkMetal(radius:22,lit:true))
                }.id(revision).accessibilityLabel("Hồ sơ người chơi")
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
                        Capsule().fill(goldSurface)
                            .overlay(Capsule().strokeBorder(goldRim, lineWidth: 0.9))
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
            .background(LinearGradient(colors: [Color(red: 0.03, green: 0.03, blue: 0.045), Color(red: 0.06, green: 0.06, blue: 0.085)], startPoint: .top, endPoint: .bottom),
                        in: Capsule())
            .overlay(Capsule().strokeBorder(Color.white.opacity(0.10), lineWidth: 0.8))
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
                            Capsule().fill(goldSurface)
                            Capsule().fill(LinearGradient(colors: [Color.white.opacity(0.28), .clear], startPoint: .top, endPoint: .center))
                        }
                    }
                    .overlay(Capsule().strokeBorder(goldRim, lineWidth: 1))
                    .shadow(color: sun.opacity(0.36), radius: 14, x: 0, y: 7)
            }.accessibilityLabel("Ghép và chơi PS4 / PS5")
        }.padding(14).modifier(DarkMetal(radius: 20, lit: true))
    }

    private func strip(_ title: String, _ subtitle: String, _ symbol: String, _ page: DashboardPage) -> some View {
        Button { sheet = page } label: {
            HStack(spacing: 13) {
                if page == .profiles {
                    Medallion(symbol:symbol,size:38)
                } else {
                    Image(symbol).resizable().scaledToFit().frame(width:42,height:42)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.headline).foregroundStyle(primaryText)
                    Text(subtitle).font(.caption).foregroundStyle(mutedText)
                }.multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(sunLight.opacity(0.75))
            }.padding(.horizontal, 13).padding(.vertical, 11)
                .modifier(DarkMetal(radius: 20, lit: false))
        }.accessibilityLabel(title)
    }

    private func tile(_ title: String, _ detail: String, _ symbol: String, _ page: DashboardPage) -> some View {
        Button { sheet = page } label: {
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Image(symbol).resizable().scaledToFit().frame(width:40,height:40)
                    Spacer()
                    Image(systemName: "arrow.up.right").font(.caption.weight(.semibold)).foregroundStyle(mutedText)
                }.padding(.bottom, 3)
                Text(title).font(.headline).foregroundStyle(primaryText).minimumScaleFactor(0.78)
                Text(detail).font(.subheadline).foregroundStyle(sunLight)
            }.lineLimit(1).padding(13).frame(maxWidth:.infinity, alignment:.leading)
                .modifier(DarkMetal(radius: 20, lit: false))
        }.accessibilityLabel(title).accessibilityValue(detail)
    }

    @ViewBuilder private func page(_ page: DashboardPage) -> some View {
        switch page {
        case .player: LocalPlayer()
        case .journal: NavigationStack { IssueHistory().toolbar { Button("Xong"){sheet=nil} } }
        case .guide: QuickGuide()
        case .scan: FindConsole(ip: $ip, ps5: $ps5, addresses: addresses)
        case .settings: HGHSettings(page: .hub)
        case .translation: HGHSettings(page: .translation)
        case .voice: HGHSettings(page: .voice)
        case .captions: HGHSettings(page: .captions)
        case .profiles: HGHSettings(page: .profiles)
        case .catalog: HGHSettings(page: .catalog)
        case .tv: HGHSettings(page: .tv)
        case .video: WebVideoView()
        }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 10) {
                header
                console
                strip("Phụ đề trên TV", "Google TV · LG webOS · Samsung Tizen", "gem_tv", .tv)
                strip("Dịch video trên web", "Mở video có phụ đề", "gem_video", .video)
                sectionHeader("CÔNG CỤ & CẤU HÌNH")
                HStack(spacing: 10) {
                    tile("Cách dịch", narrate ? "Đọc tiếng Việt" : engine == "groq" ? "Groq" : engine == "openai" ? "OpenAI · PS" : engine == "gemini" ? "Gemini" : "Dịch máy", "gem_engine", .translation)
                    tile("Giọng đọc", String(format: "%.1f×", speed), "gem_voice", .voice)
                }
                HStack(spacing: 10) {
                    tile("Kho game", GameProfiles.title(game), "gem_games", .catalog)
                    tile("Phụ đề", "Kiểu hiển thị", "gem_captions", .captions)
                }
                strip("Hồ sơ game", "Quản lý tùy chọn theo trò chơi", "person.crop.rectangle", .profiles)
            }.padding(.horizontal, 16).padding(.bottom, 58)
                .frame(maxWidth: 560).frame(maxWidth: .infinity)
                .buttonStyle(DashboardButton())
        }
        .background {
            GeometryReader { geo in
                ZStack {
                    Image("HGHBackdrop").resizable()
                        .frame(width: geo.size.width, height: geo.size.height)
                        .opacity(0.92)
                        .overlay(LinearGradient(colors: [obsidian.opacity(0.24), obsidian.opacity(0.42), obsidian.opacity(0.18)],
                                                startPoint: .top, endPoint: .bottom))
                    PearlAmbient()
                }
            }.ignoresSafeArea(edges: .bottom)
        }
        .background(obsidian.ignoresSafeArea())
        .preferredColorScheme(.dark)
        .safeAreaInset(edge:.bottom) {
            HStack {
                Button("Hồ sơ"){sheet = .player}.frame(maxWidth:.infinity)
                Button("Game"){sheet = .profiles}.frame(maxWidth:.infinity)
                Button("TV"){sheet = .tv}.frame(maxWidth:.infinity)
                Button("Nhật ký"){sheet = .journal}.frame(maxWidth:.infinity)
            }.font(.subheadline.bold()).foregroundStyle(sunLight).frame(height:50)
             .modifier(DarkMetal(radius:25,lit:true)).padding(.horizontal,14).padding(.bottom,4)
        }
        .sheet(item: $sheet) { route in page(route).tint(sun) }
        .fullScreenCover(isPresented:$showPlay, onDismiss:reloadAddresses) { PlayView(ip:ip) }
        .fullScreenCover(isPresented:$showConnect, onDismiss:reloadAddresses) { ConnectDashboard(ip:$ip) }
        .onAppear(perform:reloadAddresses)
        .onAppear { GitHubDatasetSync.schedule(game,title:GameProfiles.title(game)) }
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
                    Text("Mở Ghép và chơi PS4 / PS5 rồi bấm biểu tượng thanh trượt ở góc trên bên phải. Chọn Thử H.264 và Vietsub để kiểm tra hình ảnh, nhận diện phụ đề và xoay màn hình.")
                }
            }
            .navigationTitle("Hướng dẫn")
            .toolbar { Button("Xong") { dismiss() } }
        }
    }
}

enum PlayerPoints {
    static let prefs = UserDefaults.standard
    static var name:String {
        let n = prefs.string(forKey:"hgh.nickname") ?? ""
        return n.isEmpty ? "Người chơi 1" : n
    }
    static var day:String { String(Int(Calendar.current.startOfDay(for:Date()).timeIntervalSince1970)) }
    static var scores:[String:Int] { prefs.dictionary(forKey:"local.scores") as? [String:Int] ?? [:] }
    static var count:Int { prefs.string(forKey:"local.date."+name)==day ? prefs.integer(forKey:"local.n."+name) : 0 }
    static func done(_ key:String)->Bool { prefs.string(forKey:"local."+key+"."+name)==day }
    static func tint(_ player:String)->Color {
        let colors:[Color] = [sunLight,.cyan,.pink,.mint]
        return colors[min(3,max(0,prefs.integer(forKey:"local.color."+player)))]
    }
    static func award(_ action:String) {
        guard !done(action) else { return }
        if action=="lines" {
            let n=count+1
            prefs.set(day,forKey:"local.date."+name)
            prefs.set(n,forKey:"local.n."+name)
            if n<10 { return }
        }
        prefs.set(day,forKey:"local."+action+"."+name)
        var ranking=scores
        ranking[name,default:0] += action=="check" ? 5 : action=="play" ? 10 : 15
        prefs.set(ranking,forKey:"local.scores")
        prefs.set(UUID().uuidString,forKey:"player.refresh")
    }
}
private struct LocalPlayer:View {
    @Environment(\.dismiss) private var dismiss
    @AppStorage("hgh.nickname") private var nickname = ""
    @AppStorage("player.refresh") private var revision = ""
    @State private var draft = ""
    var body:some View {
        NavigationStack {
            List {
                Section("Hồ sơ trên máy") {
                    Text(PlayerPoints.name).font(.title2.bold()).foregroundStyle(PlayerPoints.tint(PlayerPoints.name))
                    TextField("Tên người chơi",text:$draft)
                    Button("Chọn hoặc thêm người chơi"){
                        nickname=String(draft.trimmingCharacters(in:.whitespacesAndNewlines).prefix(26))
                    }.disabled(draft.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)
                    Menu("Đổi màu tên") {
                        ForEach(Array(["Vàng","Xanh biển","Hồng","Xanh lá"].enumerated()),id:\.offset){ index,title in
                            Button(title){
                                UserDefaults.standard.set(index,forKey:"local.color."+PlayerPoints.name)
                                revision=UUID().uuidString
                            }
                        }
                    }
                }
                Section("Nhiệm vụ hôm nay") {
                    if PlayerPoints.done("check") { Text("✓ Đã điểm danh   +5") }
                    else { Button("Điểm danh   +5"){PlayerPoints.award("check")} }
                    Text(PlayerPoints.done("play") ? "✓ Đã chơi   +10" : "○ Bắt đầu chơi   +10")
                    Text("\(PlayerPoints.count)/10 câu phụ đề   +15")
                }
                Section("Bảng xếp hạng trên máy") {
                    if PlayerPoints.scores.isEmpty { Text("Điểm danh hoặc chơi game để ghi điểm.") }
                    ForEach(PlayerPoints.scores.keys.sorted { a,b in
                        let x=PlayerPoints.scores[a] ?? 0, y=PlayerPoints.scores[b] ?? 0
                        return x==y ? a < b : x > y
                    },id:\.self){ player in
                        Button { nickname=player } label:{
                            HStack {
                                Text(player).foregroundStyle(PlayerPoints.tint(player))
                                Spacer()
                                Text("\(PlayerPoints.scores[player] ?? 0) đ")
                            }
                        }
                    }
                }
            }.id(revision).navigationTitle("Người chơi")
            .toolbar { Button("Xong"){dismiss()} }
        }
    }
}
