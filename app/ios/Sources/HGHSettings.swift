import Translation
import SwiftUI
import AVFoundation

enum GameProfiles {
    private struct Record: Decodable { let id: String; let cast: [String:String] }
    private static let featured: [Record] = {
        guard let url = Bundle.main.url(forResource:"games",withExtension:"json"),
              let data = try? Data(contentsOf:url) else { return [] }
        return (try? JSONDecoder().decode([Record].self,from:data)) ?? []
    }()
    private static let titles: [String:String] = {
        guard let url = Bundle.main.url(forResource:"index",withExtension:"json"),
              let data = try? Data(contentsOf:url),
              let lists = try? JSONDecoder().decode([String:[[String]]].self,from:data) else { return [:] }
        var names = [String:String]()
        for list in lists.values {
            for pair in list where pair.count == 2 { names[pair[0]] = pair[1] }
        }
        return names
    }()
    static func title(_ id:String) -> String {
        id == "default" ? "Mặc định" : titles[id] ?? UserDefaults.standard.string(forKey:"hgh.title."+id) ?? id
    }
    static func cast(_ id:String) -> [String:String] {
        UserDefaults.standard.dictionary(forKey:"hgh.cast."+id) as? [String:String]
            ?? catalogCast(id)
    }
    private static let maleVoices = ["Minh Quân","Quang Sơn","Adam","Anh Khôi","Minh Đức","Mạnh Dũng","Phạm Tuyên","Thanh Bình","Xuân Vĩnh","Minh Triết","Thái Sơn","Đức Trí"]
    private static let femaleVoices = ["Mai Anh","Ngọc Trân","Kim Thanh","Ngọc Huyền","Ngọc Linh","Quỳnh Anh","Trúc Ly","Đoan Trang","Mỹ Duyên","Thùy Dung","Thục Đoan"]
    private static let femaleHints: Set<String> = [
        "lucia","ellie","tess","melina","ranni","malenia","freya","yuna","aloy","lara","tifa","aerith","yuffie",
        "ada","claire","jill","rebecca","ashley","grace","rose","mia","elena","chloe","nadine","sadie","abigail",
        "mary","molly","karen","tilly","susan","ciri","yennefer","triss","keira","shani","ves","panam","judy",
        "evelyn","alt","songbird","rogue","meredith","kassandra","eivor","naoe","bayonetta","jeanne","samus",
        "zelda","midna","peach","daisy","rosalina","pauline","2b","a2","kaine","devola","popola","makoto","ann",
        "futaba","haru","kasumi","yukari","mitsuru","aigis","chie","yukiko","rise","naoto","chun-li","cammy",
        "juri","sakura","mai","kitana","mileena","sonya","jade","sindel","gwen","mj","selina","harley","kara",
        "north","alice","max","rachel","amanda","senua","hornet","maelle","lune","sciel","hinako","atsu","eve",
        "lily","clementine","cortana","kait","anya","jaina","sylvanas","mercy","tracer","kiriko","nami","robin"
    ]
    static func isLikelyFemale(_ name:String) -> Bool {
        let clean = name.trimmingCharacters(in:.whitespacesAndNewlines).lowercased()
        if clean.isEmpty { return false }
        if femaleHints.contains(clean) { return true }
        let first = clean.split(whereSeparator:{ $0 == " " || $0 == "." || $0 == "_" || $0 == "-" }).first.map(String.init) ?? ""
        return femaleHints.contains(first)
    }
    static func nextVoice(_ index:Int, for name:String = "") -> String {
        if !name.isEmpty {
            let pool = isLikelyFemale(name) ? femaleVoices : maleVoices
            return pool[abs(index) % pool.count]
        }
        let voice = DirectVoice.names[1 + index % (DirectVoice.names.count - 1)]
        return voice.components(separatedBy:" · ").last ?? "Minh Quân"
    }
    // Reopen a catalog entry with its complete roster, retaining the player's
    // existing assignments. A profile's own deletions persist until reselected.
    static func catalogCast(_ id:String) -> [String:String] {
        var cast = UserDefaults.standard.dictionary(forKey:"hgh.cast."+id) as? [String:String] ?? [:]
        var seen = Set(cast.keys.map { $0.lowercased() })
        let featuredCast = featured.first { $0.id == id }?.cast ?? [:]
        let names = (GameArtwork.library[id]?.names ?? []) + featuredCast.keys.sorted()
        var maleSlot = 0
        var femaleSlot = 0
        for name in names where cast.count < 128 && seen.insert(name.lowercased()).inserted {
            if let preset = featuredCast[name] {
                cast[name] = preset
            } else if isLikelyFemale(name) {
                cast[name] = femaleVoices[femaleSlot % femaleVoices.count]
                femaleSlot += 1
            } else {
                cast[name] = maleVoices[maleSlot % maleVoices.count]
                maleSlot += 1
            }
        }
        return cast
    }
    static func style(_ id:String) -> String {
        UserDefaults.standard.string(forKey:"hgh.style."+id) ?? "natural"
    }
    static func save(_ id:String) {
        guard id.range(of:"^[a-zA-Z0-9_-]{1,64}$",options:.regularExpression) != nil else { return }
        let d = UserDefaults.standard
        d.set(id, forKey:"hgh.game")
        GitHubDatasetSync.schedule(id,title:title(id))
        var list = d.stringArray(forKey:"hgh.profiles") ?? []
        if id != "default" && !list.contains(id) {
            list.append(id)
            d.set(list,forKey:"hgh.profiles")
        }
    }
}

enum SettingsPage: String, CaseIterable, Identifiable {
    var id: String { rawValue }
    case hub = "Cài đặt", translation = "Cách dịch", voice = "Giọng đọc"
    case recognition = "Nhận diện/OCR"
    case captions = "Phụ đề", profiles = "Tùy chỉnh game", catalog = "Kho game", tv = "Phụ đề trên TV"
}

@MainActor struct HGHSettings: View {
    let page: SettingsPage
    var embedded = false
    var onPlayNow: (() -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    @StateObject private var live = Live()
    @AppStorage("hgh.narrate") private var narrate = false
    @AppStorage("hgh.psTarget") private var destination = "Tiếng Việt"
    @AppStorage("hgh.engine") private var engine = "local"
    @AppStorage("hgh.context") private var context = 4
    @AppStorage("hgh.bilingual") private var bilingual = false
    @AppStorage("hgh.position") private var position = 2
    @AppStorage("hgh.fixed") private var fixed = false
    @AppStorage("hgh.hold") private var hold = 3.0
    @AppStorage("hgh.size") private var scale = 1.0
    @AppStorage("hgh.scan") private var scan = 3
    @AppStorage("hgh.fast") private var fast = false
    @AppStorage("hgh.speed") private var speed = 1.0
    @AppStorage("hgh.voice") private var voice = 0
    @AppStorage("hgh.speak") private var speak = false
    @AppStorage("hgh.emotion") private var emotion = true
    @AppStorage("hgh.accelerate") private var accelerate = false
    @AppStorage("hgh.game") private var game = "default"
    @AppStorage("hgh.interruptSpeech") private var interruptSpeech = true
    @AppStorage("hgh.quickLine") private var quickLine = false
    @AppStorage("hgh.volume") private var volume = 1.0
    @AppStorage("hgh.localVoice") private var localVoice = ""
    @AppStorage("hgh.historyLine") private var historyLine = false
    @AppStorage("hgh.adaptiveHold") private var adaptiveHold = true
    @AppStorage(OcrRegion.prefAutoDetect) private var autoDetectRoi = true
    @State private var adding = false
    @State private var newName = ""
    @State private var installed = AVSpeechSynthesisVoice.speechVoices().filter { $0.language.hasPrefix("vi") }
    @AppStorage("hgh.voice.lastAI") private var lastAI = 1
    @State private var style = "natural"
    @State private var customInstruction = ""
    @State private var timbres = [String:CharacterTimbre]()
    @State private var actor = ""
    @State private var casting = [String:String]()
    @State private var prompt = ""
    @State private var preview = AVSpeechSynthesizer()
    @State private var player: AVAudioPlayer?
    @State private var previewing = false
    @State private var downloadingModel = false
    @State private var modelProgress = ""
    private let gold = Color(red:1,green:0.84,blue:0.56)
    private var saved: [String] { ["default"] + (UserDefaults.standard.stringArray(forKey:"hgh.profiles") ?? []) }

    var body: some View {
        Group {
            if embedded {
                screen(page)
                    .navigationTitle(page.rawValue)
                    .navigationBarTitleDisplayMode(.inline)
                    .navigationDestination(for:SettingsPage.self) { item in
                        screen(item).navigationTitle(item.rawValue).navigationBarTitleDisplayMode(.inline)
                    }
            } else {
                NavigationStack {
                    screen(page)
                        .navigationTitle(page.rawValue)
                        .navigationBarTitleDisplayMode(page == .hub || page == .tv ? .large : .inline)
                        .toolbar { Button("Xong") { dismiss() } }
                        .navigationDestination(for:SettingsPage.self) { item in
                            screen(item).navigationTitle(item.rawValue).navigationBarTitleDisplayMode(.inline)
                        }
                }
            }
        }
        .preferredColorScheme(.dark).tint(gold)
        .presentationDragIndicator(.visible)
        .onAppear { loadProfile() }
        .onChange(of: live.game) { id in
            GameProfiles.save(id)
            loadProfile()
        }
        .onDisappear {
            GameProfiles.save(live.game)
            preview.stopSpeaking(at:.immediate)
            player?.stop()
            previewing = false
        }
    }

    @ViewBuilder private func screen(_ item:SettingsPage) -> some View {
        if item == .catalog {
            GamePicker(live: live, onPlayNow: onPlayNow)
        } else {
            Form {
                if [.hub,.profiles,.captions,.voice,.recognition].contains(item) {
                    HStack(spacing:12) {
                        Image("HGHMark").resizable().scaledToFill().frame(width:40,height:40)
                            .clipShape(RoundedRectangle(cornerRadius:10,style:.continuous))
                            .overlay(RoundedRectangle(cornerRadius:10,style:.continuous).stroke(gold.opacity(0.38),lineWidth:0.8))
                        VStack(alignment:.leading,spacing:2) {
                            Text("HGH Translator").foregroundStyle(gold).font(.subheadline.weight(.semibold))
                            Text(GameProfiles.title(live.game)).font(.caption).foregroundStyle(.secondary)
                        }
                    }.listRowBackground(Color.clear)
                }
                Group {
                    switch item {
                    case .hub: hub
                    case .translation: translation
                    case .voice: voices
                    case .captions: captions
                    case .recognition: recognition
                    case .tv: television
                    case .profiles: profiles
                    case .catalog: EmptyView()
                    }
                }.listRowBackground(Rectangle().fill(.thinMaterial)
                    .overlay(LinearGradient(colors:[.white.opacity(0.07),.black.opacity(0.26)],startPoint:.topLeading,endPoint:.bottomTrailing)))
            }.scrollContentBackground(.hidden)
                .environment(\.defaultMinListRowHeight, 49)
                .textCase(nil)
                .background(ConsoleBackdrop())
                .scrollDismissesKeyboard(.immediately)
        }
    }

    private func row(_ item:SettingsPage,_ icon:String,_ detail:String = "") -> some View {
        NavigationLink(value:item) {
            HStack {
                Group {
                    switch item {
                    case .translation: Image("gem_engine").resizable()
                    case .voice: Image("gem_voice").resizable()
                    case .captions: Image("gem_captions").resizable()
                    case .catalog: Image("gem_games").resizable()
                    case .tv: Image("gem_tv").resizable()
                    default: Image(systemName:icon).font(.title2).foregroundStyle(gold)
                    }
                }.scaledToFit().frame(width:38,height:38).accessibilityHidden(true)
                VStack(alignment:.leading,spacing:3) {
                    Text(item.rawValue).font(.headline)
                    if !detail.isEmpty { Text(detail).foregroundStyle(gold).font(.subheadline).lineLimit(2) }
                }.padding(.vertical,5)
                Spacer()
            }
        }
    }
    private var hub: some View {
        Group {
            Section("Dịch & âm thanh") {
                row(.translation,"character.book.closed",engine == "groq" ? "Groq · Siêu tốc" : engine == "openai" ? "OpenAI · PS" : engine == "gemini" ? "Gemini" : "Dịch máy")
                row(.voice,"waveform",String(format:"%.1f×",speed))
                row(.captions,"captions.bubble",["Trên","Giữa","Dưới"][min(2,max(0,position))])
                row(.profiles,"gamecontroller",GameProfiles.title(game))
            }
            Section("Game & màn hình") {
                row(.recognition,"viewfinder")
                row(.catalog,"books.vertical")
                row(.tv,"tv")
            }
            Section("HGH Translator") {
                NavigationLink("Nhật ký lỗi") { IssueHistory() }
                Text("Tìm game ngoại tuyến. Gemini, OpenAI và Groq dịch trực tiếp với khóa cá nhân.").font(.footnote).foregroundStyle(.secondary)
                Link("Giấy phép dữ liệu Wikipedia",destination:URL(string:"https://creativecommons.org/licenses/by-sa/4.0/")!)
            }
        }
    }
    private func provider(_ key:String,_ title:String,_ hint:String,_ symbol:String,_ color:Color) -> some View {
        Button { withAnimation(.easeOut(duration:0.18)) { engine = key } } label: {
            HStack(spacing:12) {
                Image(systemName:symbol).font(.title2).foregroundStyle(color).frame(width:44,height:44)
                    .background(color.opacity(0.18),in:RoundedRectangle(cornerRadius:11))
                VStack(alignment:.leading,spacing:3) {
                    Text(title).font(.headline).foregroundStyle(.white)
                    Text(hint).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal:false,vertical:true)
                }
                Spacer(minLength:4)
                Image(systemName:engine == key ? "checkmark.circle.fill" : "circle")
                    .font(.title3).foregroundStyle(engine == key ? gold : Color.gray)
            }.padding(14).modifier(DarkMetal(radius:18,lit:engine == key))
        }.buttonStyle(.plain).accessibilityLabel(title)
            .accessibilityAddTraits(engine == key ? .isSelected : [])
            .listRowInsets(EdgeInsets(top:5,leading:2,bottom:5,trailing:2))
            .listRowBackground(Color.clear)
            .listRowSeparator(.hidden)
    }

    private var engineTitle: String {
        switch engine {
        case "gemini": return "Google Gemini"
        case "openai": return "OpenAI"
        case "groq": return "Groq"
        default: return "Dịch máy"
        }
    }

    private var translation: some View {
        Group {
            Picker("Chế độ",selection:$narrate) {
                Text("Dịch").tag(false)
                Text("Thuyết minh").tag(true)
            }.pickerStyle(.segmented)
            if narrate { Text("Đọc nguyên văn tiếng Việt trên màn hình.").foregroundStyle(.secondary) }
            Section {
                HStack(spacing:12) {
                    Image("gem_engine").resizable().scaledToFit().frame(width:48,height:48)
                    VStack(alignment:.leading,spacing:4) {
                        Text(narrate ? "Thuyết minh" : "Dịch sang   ·   " + engineTitle)
                            .font(.subheadline.weight(.medium)).foregroundStyle(gold)
                        if engine == "local" || narrate {
                            Text("Tiếng Việt").font(.title2.bold())
                        } else {
                            Picker("Dịch sang",selection:$destination) {
                                ForEach(Live.destinations,id:\.self) { name in Text(name).tag(name) }
                            }.pickerStyle(.menu).labelsHidden().tint(.white).font(.title2.bold())
                        }
                    }
                    Spacer(minLength:0)
                }.padding(14).modifier(DarkMetal(radius:20,lit:true))
                    .listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
            }
            Section("Bộ dịch") {
                provider("local","Dịch máy","Ngoại tuyến · Tiếng Việt","iphone",gold)
                provider("gemini","Google Gemini","Dịch theo ngữ cảnh","sparkles",.purple)
                provider("openai","OpenAI","Hội thoại PlayStation","character.bubble.fill",.mint)
                provider("groq","Groq","Ưu tiên tốc độ","bolt.fill",.orange)
                Text(engine == "local" ? "Dịch trên máy cần iOS 18 và gói ngôn ngữ tương thích." : "Nhà cung cấp đã chọn nhận lời thoại và ngữ cảnh game. Khi lỗi hoặc 429, ứng dụng tự dự phòng sang các khóa khác đã lưu (Gemini, Groq, OpenAI).").font(.footnote).foregroundStyle(.secondary)
            }
            if #available(iOS 18.0, *) { OfflineLanguagePacks() }
            if engine == "groq" {
                PersonalGeminiSettings(configured:$live.groqKey, groq:true)
            } else if engine == "openai" {
                PersonalGeminiSettings(configured:$live.openAIKey,openAI:true)
            } else if engine == "gemini" {
                PersonalGeminiSettings(configured:$live.personalKey)
            }
            if engine != "local" {
                Section {
                    Stepper(value:$context,in:0...10) {
                        HStack {
                            Text("Câu trước gửi kèm")
                            Spacer()
                            Text("\(context)").foregroundStyle(gold).monospacedDigit()
                        }
                    }
                } footer: {
                    Text("AI dùng các câu trước để giữ mạch chuyện và cách xưng hô. Chọn 0 để chỉ gửi câu hiện tại.")
                }
            }
            row(.profiles,"gamecontroller",GameProfiles.title(game))
        }
    }
    private var captions: some View {
        Group {
            Section {
                voiceSlider("Âm lượng giọng đọc",value:$volume,range:0...2,step:0.05,
                            left:"speaker.fill",right:"speaker.wave.3.fill",reading:String(format:"%.0f%%",volume*100))
            }
            Section {
                Label("Vị trí phụ đề",systemImage:"display").font(.headline)
                Picker("Vị trí",selection:$position) {
                    Text("Trên").tag(0)
                    Text("Giữa").tag(1)
                    Text("Dưới").tag(2)
                }.pickerStyle(.segmented)
            }
            Section {
                Label("Thời gian hiện phụ đề",systemImage:"timer").font(.headline)
                Picker("Thời gian",selection:$fixed) {
                    Text("Theo phụ đề game").tag(false)
                    Text("Cố định").tag(true)
                }.pickerStyle(.segmented)
                Toggle("Hiện cả câu gốc",isOn:$bilingual)
                if !fixed { Toggle("Giữ câu đủ lâu để đọc",isOn:Binding(get:{hold > 0},set:{hold = $0 ? 3 : 0})) }
                if fixed || hold > 0 {
                    if !fixed { Toggle("Tự điều chỉnh theo độ dài",isOn:$adaptiveHold) }
                    Text("Thời gian giữ · \(max(2,Int(hold))) giây")
                    Slider(value:$hold,in:2...8,step:1)
                }
                Toggle("Thoại cũ",isOn:$historyLine)
                Text("Câu trước hiện phía trên trong 3 giây. Câu mới hiện ngay khi dịch xong.").font(.footnote).foregroundStyle(.secondary)
            }
            CaptionStyleControls(scale:$scale)
            recognition
        }
    }
    private var recognition: some View {
        Group {
            Section("Nhận dạng hình ảnh") {
                Picker("Cách đọc",selection:$fast) {
                    Text("Kỹ").tag(false)
                    Text("Nhanh").tag(true)
                }
                Stepper("Quét \(scan) lần mỗi giây",value:$scan,in:1...10)
                Toggle("Tự động tìm vị trí phụ đề",isOn:$autoDetectRoi)
                Text("Mặc định quét vùng rộng 90% × cao 30% (cách đáy 5%), tự bù viền đen. Khi chưa có chữ ở đáy, tự dò phụ đề giữa/trên mà không ghi đè vùng bạn đã chỉnh riêng.").font(.footnote).foregroundStyle(.secondary)
                Toggle("Giữ câu hiện nhanh (Beta)",isOn:$quickLine)
                Text("Nếu đọc trùng hai lần, chờ bản dịch tối đa 2 giây khi chữ biến mất. Câu mới vẫn được ưu tiên.").font(.footnote).foregroundStyle(.secondary)
                Text("Tần suất thấp giúp tiết kiệm pin. Tăng tần suất khi phụ đề biến mất quá nhanh.").font(.footnote).foregroundStyle(.secondary)
            }
        }
    }
    private var profiles: some View {
        Group {
            Section("Chọn game") {
                Picker("Game đang chọn",selection:$live.game) {
                    ForEach(saved,id:\.self) { id in Text(GameProfiles.title(id)).tag(id) }
                }
                Button("Thêm game riêng") { newName = ""; adding = true }
                    .alert("Thêm game riêng",isPresented:$adding) {
                        TextField("Tên game",text:$newName)
                        Button("Hủy",role:.cancel) {}
                        Button("Thêm") {
                            let name = newName.trimmingCharacters(in:.whitespacesAndNewlines)
                            guard !name.isEmpty else { return }
                            let id = "custom-" + UUID().uuidString
                            UserDefaults.standard.set(name,forKey:"hgh.title."+id)
                            live.game = id
                        }
                    }
                NavigationLink(value:SettingsPage.catalog) {
                    Label("Chọn trong Kho game",systemImage:"square.grid.2x2")
                        .font(.headline).foregroundStyle(.black)
                        .frame(maxWidth:.infinity,minHeight:42).background(.white,in:Capsule())
                }
                if live.game != "default" {
                    Button("Xóa tùy chỉnh game",role:.destructive) {
                        let id = live.game
                        let d = UserDefaults.standard
                        d.set(saved.filter { $0 != id && $0 != "default" },forKey:"hgh.profiles")
                        for prefix in ["hgh.title.", "hgh.cast.", "hgh.style.", "hgh.customPrompt.", "hgh.timbre."] { d.removeObject(forKey:prefix+id) }
                        live.game = "default"
                    }
                }
            }
            GameDatasetSection(gameId: live.game, gameTitle: GameProfiles.title(live.game), showToggles: true, showChangeGameLink: true)
            GitHubSyncSettingsSection()
            translationStyle
            castEditor
        }
    }
    private var translationStyle: some View {
        Section("Phong cách dịch AI") {
            Picker("Phong cách dịch",selection:Binding(get:{style},set:{ value in
                style = value
                UserDefaults.standard.set(value,forKey:"hgh.style."+live.game)
            })) {
                ForEach(DialogueStyle.allCases,id:\.rawValue) { item in
                    Text(item.label).tag(item.rawValue)
                }
            }.accessibilityIdentifier("gameTranslationStyle")
            Text((DialogueStyle(rawValue:style) ?? .natural).guidance)
                .font(.footnote).foregroundStyle(.secondary)
            if style == "custom" {
                TextEditor(text:Binding(get:{customInstruction},set:{ value in
                    customInstruction = String(value.unicodeScalars.prefix(1000))
                    UserDefaults.standard.set(customInstruction,forKey:"hgh.customPrompt."+live.game)
                })).frame(minHeight:106).accessibilityLabel("Chỉ dẫn dịch cho trò chơi")
                Text("\(customInstruction.unicodeScalars.count)/1000 · Chỉ dẫn này được gửi cùng lời thoại khi dịch bằng Gemini. Để trống để dùng văn phong tự nhiên.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
        }
    }
    private func loadProfile() {
        style = GameProfiles.style(live.game)
        customInstruction = DialogueStyle.customText(live.game)
        casting = GameProfiles.cast(live.game)
        timbres = CharacterTimbre.all(live.game)
        actor = ""
    }
    private func saveCast() {
        UserDefaults.standard.set(casting,forKey:"hgh.cast."+live.game)
        CharacterTimbre.save(timbres,game:live.game)
    }
    private var castEditor: some View {
        Section("Giọng theo nhân vật") {
            Text(GameProfiles.title(live.game)).foregroundStyle(.secondary)
            Text("Dùng tên đứng trước dấu hai chấm hoặc gạch ngang trong phụ đề. Chạm tên để chỉnh giọng. Bật Đọc phụ đề để nghe khi chơi.")
                .font(.footnote).foregroundStyle(.secondary)
            HStack {
                TextField("Tên nhân vật",text:$actor).autocorrectionDisabled()
                Button("Thêm") {
                    let name = String(actor.trimmingCharacters(in:.whitespacesAndNewlines).prefix(48))
                    guard !name.isEmpty, !casting.keys.contains(where: { $0.caseInsensitiveCompare(name) == .orderedSame }) else { return }
                    casting[name] = "Minh Quân"
                    actor = ""
                    saveCast()
                }.disabled(casting.count >= 128 || actor.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)
            }
            ForEach(casting.keys.sorted(), id:\.self) { name in
                NavigationLink {
                    CharacterEditor(name:name, choices:Array(live.names.dropFirst()),
                        serverVoice:Binding(get:{ casting[name] ?? "Minh Quân" },set:{ casting[name]=$0; saveCast() }),
                        local:Binding(get:{ timbres[name] ?? CharacterTimbre() },set:{ timbres[name]=$0; saveCast() }))
                } label: {
                    HStack {
                        Text(name)
                        Spacer()
                        Text(voice > 0
                             ? (casting[name] ?? "") : String(format:"%.0f%%",(timbres[name]?.pitch ?? 1)*100))
                            .font(.subheadline).foregroundStyle(.secondary)
                    }
                }.swipeActions {
                    Button("Xóa",role:.destructive) {
                        casting.removeValue(forKey:name)
                        timbres.removeValue(forKey:name)
                        saveCast()
                    }
                }
            }
        }
    }
    private func reloadVoices() {
        installed = AVSpeechSynthesisVoice.speechVoices().filter { $0.language.hasPrefix("vi") }
        if !installed.contains(where:{ $0.identifier == localVoice }) { localVoice = "" }
    }

    private var voiceSource: some View {
        Section {
            HStack(spacing:14) {
                Image(systemName:"headphones").font(.largeTitle).foregroundStyle(gold)
                Text("Dùng chung giọng đọc cho phụ đề và thuyết minh.").foregroundStyle(.secondary)
            }.padding(.vertical,6).listRowBackground(Color.clear)
            Picker("Nguồn giọng",selection:Binding(get:{voice > 0},set:{ ai in
                if voice > 0 { lastAI = voice }
                voice = ai ? min(max(1,lastAI),live.names.count-1) : 0
                preview.stopSpeaking(at:.immediate)
                player?.stop()
                prompt = ""
            })) {
                Text("Giọng cơ bản").tag(false)
                Text("Giọng AI").tag(true)
            }.pickerStyle(.segmented).listRowBackground(Color.clear)
            Toggle("Đọc phụ đề",isOn:$speak)
            if voice > 0 {
                Picker("Giọng",selection:$voice) {
                    ForEach(1..<live.names.count,id:\.self) { i in Text(live.names[i]).tag(i) }
                }
            } else {
                Picker("Giọng",selection:$localVoice) {
                    Text("Mặc định").tag("")
                    ForEach(installed,id:\.identifier) { item in Text(item.name).tag(item.identifier) }
                }
                Button("Làm mới danh sách giọng",action:reloadVoices)
            }
            NavigationLink {
                Form { castEditor }.navigationTitle("Giọng theo nhân vật").navigationBarTitleDisplayMode(.inline)
            } label: {
                Label("Giọng theo nhân vật",systemImage:"person.2.wave.2")
            }
        } footer: {
            Text(voice > 0 ? "Cấu hình ViNeu bên dưới để nghe giọng AI." : "Tải thêm giọng tiếng Việt trong phần Trợ năng của iPhone.")
        }
    }

    private func voiceSlider(_ label:String, value:Binding<Double>, range:ClosedRange<Double>, step:Double,
                             left:String, right:String, reading:String) -> some View {
        VStack(spacing:8) {
            HStack {
                Text(label)
                Spacer()
                Text(reading).monospacedDigit().foregroundStyle(.secondary)
            }
            HStack {
                Image(systemName:left).foregroundStyle(.secondary)
                Slider(value:value,in:range,step:step).accessibilityLabel(label)
                Image(systemName:right).foregroundStyle(.secondary)
            }
        }.padding(.vertical,6)
    }

    private var voices: some View {
        Group {
            voiceSource
            Section {
                voiceSlider("Tốc độ đọc",value:$speed,range:0.8...2,step:0.1,
                            left:"tortoise.fill",right:"hare.fill",reading:String(format:"%.1f×",speed))
                voiceSlider("Âm lượng giọng đọc",value:$volume,range:0...2,step:0.05,
                            left:"speaker.fill",right:"speaker.wave.3.fill",reading:String(format:"%.0f%%",volume*100))
                Toggle("Tự đọc nhanh khi câu dồn lại",isOn:$accelerate)
                Toggle("Bỏ câu cũ, đọc câu mới ngay",isOn:$interruptSpeech)
                Toggle("Đọc theo cảm xúc",isOn:$emotion)
            } footer: {
                VStack(alignment:.leading,spacing:5) {
                    if !interruptSpeech { Text("Đọc hết câu hiện tại rồi giữ tối đa hai câu chờ mới nhất.") }
                    if emotion { Text("Tự nhận diện cảm xúc để chỉnh cao độ, tốc độ và âm lượng. ViNeu cũng nhận gợi ý cảm xúc khi được bật.") }
                    if volume > 1 { Text("Trên 100% chỉ khuếch đại âm thanh ViNeu, tối đa +6 dB.") }
                }
            }
            Section {
                Button { Task { await audition() } } label: {
                    Label(previewing ? "Đang chuẩn bị…" : "Nghe thử",systemImage:"play.circle.fill")
                }.disabled(previewing)
                if !prompt.isEmpty { Text(prompt).font(.footnote).foregroundStyle(.secondary) }
            }
            if voice > 0 { DirectVoiceFields() }
        }
    }
    @MainActor private func audition() async {
        player?.stop(); preview.stopSpeaking(at:.immediate)
        prompt = ""
        let line = "Chào bạn! Hãy cùng khám phá thế giới trong game."
        if voice == 0 {
            let speech = AVSpeechUtterance(string:line)
            guard let vi = CharacterTimbre(identifier:"",pitch:1).voice else { prompt = "Thiếu giọng tiếng Việt."; return }
            speech.voice = vi
            speech.volume = min(1, max(0, Float(volume)))
            speech.rate = Float(speed) * AVSpeechUtteranceDefaultSpeechRate
            preview.speak(speech)
            return
        }
        previewing = true
        defer { previewing = false }
        let audio = await DirectVoice.shared.render(line,index:voice,override:nil,speed:speed,gain:volume)
        guard previewing, voice > 0 else { return }
        audio?.volume = min(1, max(0, Float(volume)))
        if let audio, audio.play() { player = audio }
        else { prompt = "Kiểm tra URL, khóa và trạng thái ViNeu. Bản mẫu cần WAV trong 800 ms." }
    }
    private var television: some View {
        Group {
            TVPairing()
            row(.recognition,"viewfinder")
            row(.captions,"captions.bubble",["Trên","Giữa","Dưới"][min(2,max(0,position))])
        }
    }
}

enum IssueLog {
    enum Kind:String {
        case ai = "Dịch AI không thành công"
        case ocr = "Không đọc được khung hình"
        case sync = "Chưa đồng bộ được từ điển"
        case voice = "Không phát được giọng đọc"
        case local = "Dịch ngoại tuyến không thành công"
    }
    static let key = "hgh.localIssues"
    static func record(_ kind:Kind) {
        DispatchQueue.main.async {
            let prefs = UserDefaults.standard
            let stamp = key + kind.rawValue
            let now = Date()
            let delta = now.timeIntervalSince1970 - prefs.double(forKey:stamp)
            guard delta < 0 || delta >= 30 else { return }
            prefs.set(now.timeIntervalSince1970,forKey:stamp)
            let entry = now.formatted(date:.numeric,time:.standard) + "   " + kind.rawValue
            let old = prefs.stringArray(forKey:key) ?? []
            prefs.set([entry] + Array(old.prefix(99)),forKey:key)
        }
    }
}
struct IssueHistory: View {
    @State private var rows = UserDefaults.standard.stringArray(forKey:IssueLog.key) ?? []
    var body: some View {
        List {
            if rows.isEmpty { Text("Chưa ghi nhận lỗi.") }
            ForEach(rows.indices,id:\.self) { index in Text(rows[index]).font(.footnote) }
            if !rows.isEmpty {
                Button("Xóa nhật ký",role:.destructive) {
                    rows = []
                    UserDefaults.standard.removeObject(forKey:IssueLog.key)
                }
            }
        }.navigationTitle("Nhật ký lỗi")
    }
}

@available(iOS 18.0, *)
private struct OfflineLanguagePacks: View {
    private let codes = ["en","ja","zh-Hans","ko"]
    private let names = ["Anh","Nhật","Trung","Hàn"]
    @Environment(\.scenePhase) private var phase
    @State private var states: [String:String] = [:]
    @State private var selected: String?
    @State private var retries = 0

    var body: some View {
        Section {
            ForEach(codes.indices,id: \.self) { index in
                let code = codes[index]
                let status = states[code] ?? "Đang kiểm tra…"
                Button {
                    selected = code
                } label: {
                    HStack {
                        Text("\(names[index]) → Việt").foregroundStyle(.primary)
                        Spacer()
                        if selected == code { ProgressView() }
                        else { Text(status).font(.subheadline).foregroundStyle(status == "Sẵn sàng" ? Color.green : Color.orange) }
                    }.frame(minHeight:38)
                }.disabled(selected != nil || status == "Sẵn sàng" || status == "Không hỗ trợ" || states[code] == nil)
            }
            if let code = selected {
                Text("Xác nhận tải gói khi iOS yêu cầu.").font(.footnote)
                    .id(code)
                    .translationTask(source:Locale.Language(identifier:code),target:Locale.Language(identifier:"vi")) { session in
                        do { try await session.prepareTranslation() }
                        catch { if !Task.isCancelled { IssueLog.record(.local) } }
                        if selected == code { selected = nil; retries += 1 }
                    }
            }
        } header: {
            Text("Gói dịch ngoại tuyến")
        } footer: {
            Text("Chạm từng gói để tải trước qua Wi-Fi. Khi mất mạng hoặc AI gặp lỗi, ứng dụng dùng gói đã cài để dịch sang tiếng Việt.")
        }
        .onChange(of:phase) { value in if value == .active { retries += 1 } }
        .task(id:retries) {
            let availability = LanguageAvailability()
            for code in codes {
                let status = await availability.status(from:Locale.Language(identifier:code),to:Locale.Language(identifier:"vi"))
                guard !Task.isCancelled else { return }
                switch status {
                case .installed: states[code] = "Sẵn sàng"
                case .supported: states[code] = "↓ Tải gói"
                case .unsupported: states[code] = "Không hỗ trợ"
                @unknown default: states[code] = "Kiểm tra lại"
                }
            }
        }
    }
}
