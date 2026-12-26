import SwiftUI

private let libraryGold = Color(red:1, green:0.79, blue:0.43)

private struct CatalogGame: Identifiable, Decodable {
    let id: String
    let title: String
    let characters: String?
    let menu: [String:String]?
    let guide: String?

    var names: [String] { GameArtwork.library[id]?.names ?? [] }
    var alias: String {
        switch title {
        case "Grand Theft Auto VI": return "gta6 gtavi grandtheftauto6"
        case "Grand Theft Auto V": return "gta5 gtav grandtheftauto5"
        default: return ""
        }
    }

    static let bundled: [CatalogGame] = {
        guard let path = Bundle.main.url(forResource: "games", withExtension: "json"),
              let data = try? Data(contentsOf: path) else { return [] }
        return (try? JSONDecoder().decode([CatalogGame].self, from: data)) ?? []
    }()

    static let curated = Dictionary(uniqueKeysWithValues: bundled.map { ($0.id, $0) })

    static let byPlatform: [String: [CatalogGame]] = {
        guard let path = Bundle.main.url(forResource: "index", withExtension: "json"),
              let data = try? Data(contentsOf: path),
              let platforms = try? JSONDecoder().decode([String: [[String]]].self, from: data)
        else { return [:] }
        return platforms.mapValues { entries in
            var seen = Set<String>()
            var featured = [CatalogGame]()
            var withCast = [CatalogGame]()
            var games = [CatalogGame]()
            for pair in entries where pair.count == 2 && seen.insert(pair[0]).inserted {
                if let profile = curated[pair[0]] {
                    featured.append(profile)
                } else {
                    let entry = CatalogGame(id:pair[0], title:pair[1], characters:nil, menu:nil, guide:nil)
                    if entry.names.isEmpty { games.append(entry) }
                    else { withCast.append(entry) }
                }
            }
            return featured + withCast + games
        }
    }()
}

struct GamePicker: View {
    @ObservedObject var live: Live
    var onPlayNow: (() -> Void)? = nil
    @State private var query = ""
    @State private var platform = "ps5"
    @State private var localPage = 1
    @State private var matches: [CatalogGame] = []
    @State private var detail: CatalogGame?
    @State private var castOnly = false
    @State private var selected = false
    @State private var launchAfterDismiss = false
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        List {
            Section {
                VStack(spacing:14) {
                    HStack(spacing:12) {
                        Image("gem_games").resizable().scaledToFit().frame(width:42,height:42)
                        TextField("Tìm tên game", text: $query)
                            .accessibilityIdentifier("gameSearch")
                            .autocorrectionDisabled().textInputAutocapitalization(.never)
                            .submitLabel(.search)
                        if !query.isEmpty {
                            Button { query = "" } label: { Image(systemName:"xmark.circle.fill") }
                                .buttonStyle(.plain).accessibilityLabel("Xóa tìm kiếm")
                        } else { Image(systemName:"magnifyingglass").foregroundStyle(libraryGold) }
                    }
                    HStack {
                        Picker("Hệ máy", selection: $platform) {
                            Text("PS4").tag("ps4")
                            Text("PS5").tag("ps5")
                        }.pickerStyle(.segmented)
                        Button { castOnly.toggle(); filterGames() } label: {
                            HStack(spacing:5) {
                                Image(systemName:castOnly ? "checkmark" : "person.2")
                                Text("Có nhân vật").lineLimit(1)
                            }.font(.subheadline.bold()).padding(.horizontal,10).frame(minHeight:44)
                                .foregroundStyle(castOnly ? Color.black : libraryGold)
                                .background(castOnly ? libraryGold : Color.white.opacity(0.09),in:Capsule())
                        }.fixedSize().buttonStyle(.plain).accessibilityIdentifier("castFilter")
                    }
                }.padding(14).modifier(DarkMetal(radius:22,lit:true))
            }.listRowBackground(Color.clear).listRowInsets(EdgeInsets(top:4,leading:6,bottom:4,trailing:6))
            offlineResults
            if let url = Bundle.main.url(forResource:"SOURCES", withExtension:"md"),
               let sources = try? String(contentsOf:url, encoding:.utf8) {
                DisclosureGroup("Nguồn dữ liệu và ảnh bìa") {
                    Text(sources).font(.footnote).textSelection(.enabled)
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(ConsoleBackdrop())
        .preferredColorScheme(.dark).tint(libraryGold)
        .scrollDismissesKeyboard(.immediately)
        .sheet(item:$detail, onDismiss:{
            if selected {
                let goPlay = launchAfterDismiss
                launchAfterDismiss = false
                if goPlay, let onPlayNow {
                    onPlayNow()
                } else {
                    dismiss()
                }
            }
        }) { game in
            GameDetail(game:game, platform:platform, canPlayNow: onPlayNow != nil) { playNow in
                live.game = game.id
                GameProfiles.save(game.id)
                selected = true
                launchAfterDismiss = playNow
                detail = nil
            }
        }
        .onAppear { filterGames() }
        .navigationTitle("Kho game")
        .onChange(of: query) { _ in filterGames() }
        .onChange(of: platform) { _ in filterGames() }
    }

    private func filterGames() {
        localPage = 1
        let entries = CatalogGame.byPlatform[platform] ?? []
        let games = castOnly ? entries.filter { !$0.names.isEmpty || !GameProfiles.catalogCast($0.id).isEmpty } : entries
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        let compact = term.lowercased().filter { !$0.isWhitespace }
        matches = term.isEmpty ? games : games.filter {
            $0.title.localizedStandardContains(term) || $0.id.localizedStandardContains(term)
                || $0.alias.split(separator:" ").contains { $0 == compact }
        }
    }

    private var offlineResults: some View {
        let offset = (localPage - 1) * 30
        let visible = Array(matches.dropFirst(offset).prefix(30))
        return Section("Kho có sẵn · \(matches.count) game") {
            if visible.isEmpty { Text("Không có kết quả") }
            if matches.count > 30 {
                HStack {
                    Button("Trước") { localPage -= 1 }.disabled(localPage == 1)
                    Spacer()
                    Text("Trang \(localPage) / \((matches.count + 29) / 30)")
                    Spacer()
                    Button("Sau") { localPage += 1 }.disabled(offset + 30 >= matches.count)
                }.buttonStyle(.borderless)
            }
            if !query.isEmpty, let first = visible.first {
                Text("Kết quả đầu tiên · " + first.title)
                    .font(.footnote).foregroundStyle(.secondary)
                    .accessibilityIdentifier("firstGameMatch")
            }
            ForEach(visible) { game in row(game) }
        }
    }

    private func row(_ game: CatalogGame) -> some View {
        let names = GameProfiles.catalogCast(game.id)
        let hasData = GameDictionary.shared.hasDedicatedDataset(gameId: game.id, title: game.title)
        let systemTag = platform == "ps4" ? "PS4" : "PS5"
        return Button {
            detail = game
        } label: {
            HStack(spacing:10) {
                GameCover(id:game.id, title:game.title, width:80, cornerRadius:10)
                    .overlay(alignment:.leading) {
                        LinearGradient(colors:[.black.opacity(0.7),.white.opacity(0.48),.black.opacity(0.5),.clear],startPoint:.leading,endPoint:.trailing)
                            .frame(width:9)
                    }
                    .clipShape(RoundedRectangle(cornerRadius:10))
                    .background {
                        RoundedRectangle(cornerRadius:10)
                            .fill(LinearGradient(colors:[.white,.indigo,.black,.gray],startPoint:.top,endPoint:.bottom))
                            .offset(x:5,y:3)
                    }
                    .rotation3DEffect(.degrees(-14),axis:(x:0,y:1,z:0),perspective:0.45)
                    .shadow(color:.black.opacity(0.65),radius:6,x:5,y:6)
                VStack(alignment:.leading,spacing:8) {
                    Text(game.title)
                        .font(.system(size:19, weight:.semibold, design:.rounded))
                        .foregroundStyle(Color(red:0.98,green:0.97,blue:0.95))
                        .lineSpacing(3)
                        .lineLimit(2)
                    if !names.isEmpty {
                        Text((game.names.isEmpty ? names.keys.sorted() : game.names).prefix(3).joined(separator:" · "))
                            .font(.subheadline)
                            .foregroundStyle(.white.opacity(0.70))
                            .lineLimit(2)
                    } else if let characters = game.characters {
                        Text(characters)
                            .font(.subheadline)
                            .foregroundStyle(.white.opacity(0.70))
                            .lineLimit(2)
                    } else {
                        Text("Chạm để xem nhân vật và tự áp giọng đọc")
                            .font(.caption)
                            .foregroundStyle(.white.opacity(0.55))
                            .lineLimit(2)
                    }
                    HStack(spacing:6) {
                        Text("● " + systemTag)
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(libraryGold)
                            .padding(.horizontal,8).padding(.vertical,3)
                            .background(libraryGold.opacity(0.16), in:Capsule())
                            .overlay(Capsule().stroke(libraryGold.opacity(0.32), lineWidth:0.6))
                        if !names.isEmpty {
                            Text("\(names.count) nhân vật")
                                .font(.caption2.weight(.medium))
                                .foregroundStyle(.white.opacity(0.86))
                                .padding(.horizontal,8).padding(.vertical,3)
                                .background(.white.opacity(0.10), in:Capsule())
                        }
                    }
                    if hasData {
                        Text("✦ Có dữ liệu dịch")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.green)
                            .padding(.horizontal,8).padding(.vertical,3)
                            .background(Color.green.opacity(0.15), in:Capsule())
                            .overlay(Capsule().stroke(Color.green.opacity(0.35), lineWidth:0.6))
                    }
                }
                Spacer(minLength:2)
                Image(systemName:live.game == game.id ? "checkmark.circle.fill" : "chevron.right")
                    .foregroundStyle(libraryGold.opacity(live.game == game.id ? 1 : 0.72))
                    .font(.body.weight(.semibold))
            }
            .padding(14)
            .modifier(DarkMetal(radius:22,lit:live.game == game.id))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(game.title)
        .accessibilityIdentifier("catalogRow." + game.id)
        .listRowSeparator(.hidden)
        .listRowBackground(Color.clear)
        .listRowInsets(EdgeInsets(top:6, leading:12, bottom:6, trailing:12))
    }
}

private struct GameDetail: View {
    let game: CatalogGame
    let platform: String
    let canPlayNow: Bool
    let choose: (Bool) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var cast: [String:String]
    @State private var timbres: [String:CharacterTimbre]
    @State private var draft = ""
    @State private var suggestions: [String] = []
    @State private var lookup = false
    @State private var note = ""

    init(game:CatalogGame,platform:String,canPlayNow:Bool = false,choose:@escaping (Bool) -> Void) {
        self.game = game
        self.platform = platform
        self.canPlayNow = canPlayNow
        self.choose = choose
        _cast = State(initialValue:GameProfiles.catalogCast(game.id))
        _timbres = State(initialValue:CharacterTimbre.all(game.id))
    }

    private var orderedNames: [String] {
        var names = Set<String>()
        let original = game.names.filter { cast[$0] != nil && names.insert($0).inserted }
        return original + cast.keys.filter { !names.contains($0) }.sorted()
    }

    private var systemName: String {
        platform == "ps4" ? "PS4" : "PS5"
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    hero
                }.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
                Section {
                    if cast.isEmpty {
                        Text("Chưa có danh sách nhân vật cho game này. Thêm tên từ phụ đề hoặc tra bằng Gemini.")
                            .font(.subheadline).foregroundStyle(.secondary)
                    }
                    ForEach(orderedNames,id:\.self) { name in actor(name) }
                    addActor
                } header: {
                    Text("Nhân vật & giọng tự áp · \(cast.count)").foregroundStyle(libraryGold)
                } footer: {
                    Text("Tự áp giọng riêng cho từng nhân vật khi chọn game. Chạm vào tên nếu muốn tùy chỉnh lại giọng.")
                }
                GameDatasetSection(gameId: game.id, gameTitle: game.title)
                lookupSection
                if let text = game.characters, !text.isEmpty {
                    Section("Bối cảnh") { Text(text) }
                }
                if let menu = game.menu, !menu.isEmpty {
                    Section("Menu") {
                        ForEach(menu.keys.sorted(), id:\.self) { key in
                            LabeledContent(key, value:menu[key] ?? "")
                        }
                    }
                }
                if let guide = game.guide, !guide.isEmpty {
                    Section("Hướng dẫn chơi") { Text(guide) }
                }
            }
            .scrollContentBackground(.hidden)
            .scrollDismissesKeyboard(.immediately)
            .background(LinearGradient(colors:[Color(red:0.16,green:0.125,blue:0.10),Color(red:0.06,green:0.06,blue:0.08)],
                                       startPoint:.topLeading,endPoint:.center))
            .navigationTitle("Tùy chỉnh game").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement:.cancellationAction) { Button("Quay lại") { dismiss() } }
            }
            .task(id:lookup) {
                if lookup { await findNames() }
            }
        }.preferredColorScheme(.dark).tint(libraryGold)
    }

    private var hero: some View {
        HStack(alignment:.center, spacing:18) {
            GameCover(id:game.id,title:game.title,width:128,cornerRadius:18)
                .shadow(color:.black.opacity(0.55),radius:12,y:6)
            VStack(alignment:.leading,spacing:10) {
                HStack(spacing:6) {
                    Text(systemName)
                        .font(.caption.bold()).foregroundStyle(libraryGold)
                        .padding(.horizontal,9).padding(.vertical,3)
                        .background(libraryGold.opacity(0.18), in:Capsule())
                    if GameDictionary.shared.hasDedicatedDataset(gameId: game.id, title: game.title) {
                        Text("✦ Dữ liệu dịch")
                            .font(.caption.weight(.semibold)).foregroundStyle(.green)
                            .padding(.horizontal,9).padding(.vertical,3)
                            .background(Color.green.opacity(0.16), in:Capsule())
                    }
                }
                Text(game.title)
                    .font(.system(size:23, weight:.bold, design:.rounded))
                    .foregroundStyle(.white)
                    .lineSpacing(2)
                    .fixedSize(horizontal:false, vertical:true)
                if canPlayNow {
                    Button(action:{ save(); choose(true) }) {
                        Label("Chọn & Chơi ngay",systemImage:"play.fill").font(.subheadline.bold())
                            .frame(maxWidth:.infinity,minHeight:34)
                    }.buttonStyle(.borderedProminent).foregroundStyle(.black)
                    Button(action:{ save(); choose(false) }) {
                        Text("Chỉ chọn game").font(.caption.weight(.semibold))
                            .frame(maxWidth:.infinity,minHeight:26)
                    }.buttonStyle(.bordered)
                } else {
                    Button(action:{ save(); choose(false) }) {
                        Text("Chọn game này").font(.subheadline.bold())
                            .frame(maxWidth:.infinity,minHeight:32)
                    }.buttonStyle(.borderedProminent).foregroundStyle(.black)
                }
            }
        }.padding(.vertical,10).padding(.horizontal,4)
    }

    private func save() {
        UserDefaults.standard.set(cast,forKey:"hgh.cast."+game.id)
        CharacterTimbre.save(timbres,game:game.id)
        if let story = game.characters?.trimmingCharacters(in:.whitespacesAndNewlines), !story.isEmpty {
            let promptKey = "hgh.prompt." + game.id
            if (UserDefaults.standard.string(forKey:promptKey) ?? "").trimmingCharacters(in:.whitespacesAndNewlines).isEmpty {
                UserDefaults.standard.set(story, forKey:promptKey)
            }
        }
    }

    private func actor(_ name:String) -> some View {
        NavigationLink {
            CharacterEditor(name:name,choices:Array(DirectVoice.names.dropFirst()),
                serverVoice:Binding(get:{ cast[name] ?? "Minh Quân" }, set:{ cast[name]=$0; save() }),
                local:Binding(get:{ timbres[name] ?? CharacterTimbre() }, set:{ timbres[name]=$0; save() }))
        } label:{
            HStack(spacing:12) {
                Text(String(name.prefix(1)).uppercased())
                    .font(.headline.bold()).foregroundStyle(libraryGold)
                    .frame(width:34,height:34).background(libraryGold.opacity(0.13),in:Circle())
                VStack(alignment:.leading,spacing:2) {
                    Text(name).font(.body.weight(.medium))
                    if let assigned = cast[name], !assigned.isEmpty {
                        Text(assigned).font(.caption).foregroundStyle(libraryGold.opacity(0.85))
                    }
                }
                Spacer()
                Image(systemName:"waveform").foregroundStyle(libraryGold)
            }.padding(.vertical,3)
        }.accessibilityLabel(name).accessibilityIdentifier("cast." + name)
    }

    private func add(_ name:String) {
        guard !name.isEmpty, cast.count < 128,
              !cast.keys.contains(where:{ $0.caseInsensitiveCompare(name) == .orderedSame }) else {
            note = "Tên đã có hoặc danh sách đã đầy."
            return
        }
        cast[name] = GameProfiles.nextVoice(cast.count, for: name)
        suggestions.removeAll { $0 == name }
        draft = ""
        note = ""
        save()
    }

    private var addActor: some View {
        HStack {
            TextField("Tên nhân vật", text:$draft).autocorrectionDisabled()
                .onChange(of:draft) { value in
                    if value.count > 48 { draft = String(value.prefix(48)) }
                }
            Button("Thêm") { add(draft.trimmingCharacters(in:.whitespacesAndNewlines)) }
                .buttonStyle(.borderless)
                .disabled(cast.count >= 128 || draft.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)
        }
    }

    private var lookupSection: some View {
        Section {
            Button {
                lookup = true
            } label: {
                if lookup { ProgressView("Đang tra cứu…") }
                else { Label("Tìm nhân vật bằng Gemini",systemImage:"sparkles") }
            }.disabled(lookup)
            if !note.isEmpty { Text(note).font(.footnote).foregroundStyle(.secondary) }
            if !suggestions.isEmpty {
                Text("Gợi ý của AI có thể sai. Kiểm tra rồi chạm tên muốn thêm.").font(.footnote)
                ForEach(suggestions,id:\.self) { name in
                    Button { add(name) } label: { Label(name,systemImage:"plus.circle") }
                }
            }
        } footer: {
            Text("Khi tra cứu, tên game và hệ máy được gửi tới Google bằng khóa Gemini cá nhân. Có thể phát sinh phí.")
        }
    }

    private func findNames() async {
        defer { lookup = false }
        guard PersonalGemini.configured else {
            note = "Thêm khóa Gemini trong Cách dịch để tra cứu."
            return
        }
        note = ""
        do {
            let found = try await PersonalGemini.characterSuggestions(title:game.title, platform:systemName)
            guard !Task.isCancelled else { return }
            suggestions = found.filter { item in
                !cast.keys.contains { $0.caseInsensitiveCompare(item) == .orderedSame }
            }
            if suggestions.isEmpty { note = "Không tìm thấy tên mới. Bạn có thể nhập tên từ phụ đề." }
        } catch {
            note = "Chưa tra cứu được. Kiểm tra mạng, khóa và hạn mức Gemini."
        }
    }
}
