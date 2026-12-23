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
    static func nextVoice(_ index:Int) -> String {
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
        for name in names where cast.count < 128 && seen.insert(name.lowercased()).inserted {
            cast[name] = featuredCast[name] ?? nextVoice(cast.count)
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
    case captions = "Phụ đề", profiles = "Hồ sơ game", catalog = "Kho game", tv = "Phụ đề trên TV"
}

@MainActor struct HGHSettings: View {
    let page: SettingsPage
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
    @State private var adding = false
    @State private var newName = ""
    @State private var installed = AVSpeechSynthesisVoice.speechVoices().filter { $0.language.hasPrefix("vi") }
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
    private let gold = Color(red:1,green:0.79,blue:0.42)
    private var saved: [String] { ["default"] + (UserDefaults.standard.stringArray(forKey:"hgh.profiles") ?? []) }

    var body: some View {
        NavigationStack {
            screen(page)
                .navigationTitle(page.rawValue)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { Button("Xong") { dismiss() } }
                .navigationDestination(for:SettingsPage.self) { item in
                    screen(item).navigationTitle(item.rawValue).navigationBarTitleDisplayMode(.inline)
                }
        }
        .preferredColorScheme(.dark).tint(gold)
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
            GamePicker(live: live)
        } else {
            Form {
                if [.translation,.profiles,.captions,.voice,.recognition].contains(item) {
                    HStack(spacing:12) {
                        Image("HGHMark").resizable().scaledToFill().frame(width:40,height:40)
                            .clipShape(RoundedRectangle(cornerRadius:10,style:.continuous))
                            .overlay(RoundedRectangle(cornerRadius:10,style:.continuous).stroke(Color(red:0.85,green:0.71,blue:0.46).opacity(0.38),lineWidth:0.8))
                        VStack(alignment:.leading,spacing:2) {
                            Text("HGH Translator").foregroundStyle(Color(red:0.85,green:0.71,blue:0.46)).font(.subheadline.weight(.semibold))
                            Text(GameProfiles.title(live.game)).font(.caption).foregroundStyle(.secondary)
                        }
                    }.listRowBackground(Color(red:0.078,green:0.078,blue:0.098))
                }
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
            }.scrollContentBackground(.hidden)
                .background(LinearGradient(colors:[Color(red:0.04,green:0.20,blue:0.38),Color(red:0.02,green:0.06,blue:0.15)],startPoint:.top,endPoint:.bottom))
                .scrollDismissesKeyboard(.immediately)
        }
    }

    private func row(_ item:SettingsPage,_ icon:String,_ detail:String = "") -> some View {
        NavigationLink(value:item) {
            HStack {
                Image(systemName:icon).foregroundStyle(gold).frame(width:30,height:30)
                    .background(gold.opacity(0.13),in:RoundedRectangle(cornerRadius:9))
                Text(item.rawValue)
                Spacer()
                Text(detail).foregroundStyle(.secondary).font(.subheadline).lineLimit(1)
            }
        }
    }
    private var hub: some View {
        Group {
            Section {
                row(.translation,"character.book.closed",engine == "openai" ? "OpenAI · PS" : engine == "gemini" ? "Gemini" : "Dịch máy")
                row(.voice,"waveform",String(format:"%.1f×",speed))
                row(.captions,"captions.bubble")
                row(.profiles,"gamecontroller",GameProfiles.title(game))
            }
            Section {
                row(.catalog,"books.vertical")
                row(.tv,"tv")
            }
            Section("HGH Translator") {
                Text("Tìm game ngoại tuyến. Gemini dịch trực tiếp với khóa cá nhân.").font(.footnote).foregroundStyle(.secondary)
                Link("Giấy phép dữ liệu Wikipedia",destination:URL(string:"https://creativecommons.org/licenses/by-sa/4.0/")!)
            }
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
                if engine == "local" || narrate {
                    LabeledContent("Dịch sang",value:"Tiếng Việt")
                } else {
                    Picker("Dịch sang",selection:$destination) {
                        ForEach(Live.destinations,id:\.self) { name in Text(name).tag(name) }
                    }
                    Text("Áp dụng cho PlayStation. Giọng đọc và dịch trên máy chỉ hỗ trợ tiếng Việt.").font(.footnote).foregroundStyle(.secondary)
                }
            }
            Section("Bộ dịch") {
                Picker("Bộ dịch",selection:$engine) {
                    Label("Dịch máy",systemImage:"iphone").tag("local")
                    Label("Google Gemini",systemImage:"sparkles").tag("gemini")
                    Label("OpenAI · PlayStation",systemImage:"character.bubble").tag("openai")
                }.pickerStyle(.inline).labelsHidden()
                Text(engine == "local" ? "Dịch trên máy cần iOS 18 và gói ngôn ngữ tương thích." : "Nhà cung cấp đã chọn nhận lời thoại và hồ sơ game. OpenAI áp dụng cho PlayStation. Có thể phát sinh phí dịch vụ.").font(.footnote).foregroundStyle(.secondary)
                if engine != "local" { Stepper("Câu trước gửi kèm · \(context)",value:$context,in:0...10) }
            }
            if engine == "openai" {
                PersonalGeminiSettings(configured:$live.openAIKey,openAI:true)
            } else if engine == "gemini" {
                PersonalGeminiSettings(configured:$live.personalKey)
            }
            row(.profiles,"gamecontroller",GameProfiles.title(game))
        }
    }
    private var captions: some View {
        Group {
            Section {
                Text("Âm lượng giọng đọc · \(Int((volume*100).rounded()))%")
                Slider(value:$volume,in:0...2,step:0.05)
                Text("Vị trí phụ đề")
                Picker("Vị trí",selection:$position) {
                    Text("Trên").tag(0)
                    Text("Giữa").tag(1)
                    Text("Dưới").tag(2)
                }.pickerStyle(.segmented)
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
                Toggle("Giữ câu hiện nhanh (Beta)",isOn:$quickLine)
                Text("Nếu đọc trùng hai lần, chờ bản dịch tối đa 2 giây khi chữ biến mất. Câu mới vẫn được ưu tiên.").font(.footnote).foregroundStyle(.secondary)
                Text("Tần suất thấp giúp tiết kiệm pin. Tăng tần suất khi phụ đề biến mất quá nhanh.").font(.footnote).foregroundStyle(.secondary)
            }
        }
    }
    private var profiles: some View {
        Group {
            Section("Hồ sơ") {
                Picker("Hồ sơ đang dùng",selection:$live.game) {
                    ForEach(saved,id:\.self) { id in Text(GameProfiles.title(id)).tag(id) }
                }
                Button("Thêm hồ sơ") { newName = ""; adding = true }
                    .alert("Thêm hồ sơ",isPresented:$adding) {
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
                NavigationLink("Chọn trong Kho game",value:SettingsPage.catalog)
                if live.game != "default" {
                    Button("Xóa hồ sơ này",role:.destructive) {
                        let id = live.game
                        let d = UserDefaults.standard
                        d.set(saved.filter { $0 != id && $0 != "default" },forKey:"hgh.profiles")
                        for prefix in ["hgh.title.", "hgh.cast.", "hgh.style.", "hgh.customPrompt.", "hgh.timbre."] { d.removeObject(forKey:prefix+id) }
                        live.game = "default"
                    }
                }
            }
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
    private var voices: some View {
        Group {
            Section {
                Toggle("Đọc phụ đề",isOn:$speak)
                Picker("Loại giọng",selection:Binding(get:{voice > 0},set:{voice = $0 ? 1 : 0})) {
                    Text("Giọng cơ bản").tag(false)
                    Text("Giọng AI").tag(true)
                }.pickerStyle(.segmented)
                if voice == 0 {
                    Picker("Giọng",selection:$localVoice) {
                        Text("Mặc định").tag("")
                        ForEach(installed,id:\.identifier) { option in Text(option.name).tag(option.identifier) }
                    }
                    Button("Làm mới danh sách giọng") {
                        installed = AVSpeechSynthesisVoice.speechVoices().filter { $0.language.hasPrefix("vi") }
                        if !installed.contains(where:{ $0.identifier == localVoice }) { localVoice = "" }
                    }
                } else {
                    Picker("Giọng ViNeu",selection:$voice) {
                        ForEach(1..<live.names.count,id:\.self) { i in Text(live.names[i]).tag(i) }
                    }
                }
                if voice > 0 {
                    Text("Bật ViNeu bên dưới để đọc bằng giọng đã chọn.").font(.footnote).foregroundStyle(.secondary)
                }
            }
            Section("Bộ máy giọng đọc ưu tiên") {
                Picker("Bộ máy giọng đọc", selection: Binding(
                    get: { UserDefaults.standard.integer(forKey: OfflineSpeech.engineKey) },
                    set: { UserDefaults.standard.set($0, forKey: OfflineSpeech.engineKey) }
                )) {
                    Text("Sherpa-ONNX / Piper tiếng Việt").tag(0)
                    Text("VieNeu v3 Nano/Turbo").tag(1)
                    Text("Giọng hệ thống (vi-VN)").tag(2)
                }
                Text(OfflineSpeech.statusSummary(engine: UserDefaults.standard.integer(forKey: OfflineSpeech.engineKey)))
                    .font(.footnote).foregroundStyle(.secondary)
            }
            Section("Giọng Sherpa-ONNX (3 miền Việt Nam)") {
                Picker("Vùng miền", selection: Binding(
                    get: { UserDefaults.standard.integer(forKey: OfflineSpeech.sherpaRegionKey) },
                    set: { UserDefaults.standard.set($0, forKey: OfflineSpeech.sherpaRegionKey) }
                )) {
                    ForEach(0..<OfflineSpeech.regions.count, id: \.self) { i in
                        Text(OfflineSpeech.regions[i]).tag(i)
                    }
                }.pickerStyle(.segmented)
                let sReg = UserDefaults.standard.integer(forKey: OfflineSpeech.sherpaRegionKey)
                let sList = OfflineSpeech.filter(OfflineSpeech.sherpaVoices, region: sReg)
                Picker("Giọng nhân vật (Sherpa)", selection: Binding(
                    get: {
                        let raw = UserDefaults.standard.integer(forKey: OfflineSpeech.sherpaVoiceKey)
                        return max(0, min(OfflineSpeech.sherpaVoices.count - 1, raw))
                    },
                    set: { UserDefaults.standard.set($0, forKey: OfflineSpeech.sherpaVoiceKey) }
                )) {
                    ForEach(sList, id: \.self) { name in
                        if let idx = OfflineSpeech.sherpaVoices.firstIndex(of: name) {
                            Text(name).tag(idx)
                        }
                    }
                }
                Button(downloadingModel
                       ? "Đang tải model…"
                       : (OfflineSpeech.hasSherpaModel ? "Tải lại model Sherpa-ONNX (~63 MB)" : "Tải model Sherpa-ONNX đầy đủ (~63 MB)")) {
                    guard !downloadingModel else { return }
                    downloadingModel = true
                    modelProgress = "Đang kết nối tải vits-piper-vi_VN-vais1000-medium…"
                    Task {
                        let result = await OfflineSpeech.downloadModel { msg in
                            Task { @MainActor in modelProgress = msg }
                        }
                        await MainActor.run {
                            downloadingModel = false
                            modelProgress = (result.ok ? "✓ " : "✕ ") + result.message
                        }
                    }
                }.disabled(downloadingModel)
                if !modelProgress.isEmpty {
                    Text(modelProgress).font(.footnote).foregroundStyle(.secondary)
                } else if OfflineSpeech.hasSherpaModel {
                    Text("✓ Đã nạp đầy đủ (\(OfflineSpeech.modelBytes / (1024 * 1024)) MB) tại Documents/sherpa-onnx.")
                        .font(.footnote).foregroundStyle(.green)
                } else {
                    Text("Gồm model.onnx (63 MB), tokens.txt & model.onnx.json chính thức từ k2-fsa. Khi bản build chưa gắn XCFramework sherpa-onnx, app tự đọc bằng giọng hệ thống vi-VN.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
            Section("Giọng VieNeu v3 (Tên nhân vật & 3 miền)") {
                Picker("Vùng miền", selection: Binding(
                    get: { UserDefaults.standard.integer(forKey: OfflineSpeech.vieneuRegionKey) },
                    set: { UserDefaults.standard.set($0, forKey: OfflineSpeech.vieneuRegionKey) }
                )) {
                    ForEach(0..<OfflineSpeech.regions.count, id: \.self) { i in
                        Text(OfflineSpeech.regions[i]).tag(i)
                    }
                }.pickerStyle(.segmented)
                let vReg = UserDefaults.standard.integer(forKey: OfflineSpeech.vieneuRegionKey)
                let vList = OfflineSpeech.filter(Array(live.names.dropFirst()), region: vReg)
                Picker("Giọng nhân vật (VieNeu)", selection: $voice) {
                    ForEach(vList, id: \.self) { name in
                        if let idx = live.names.firstIndex(of: name) {
                            Text(name).tag(idx)
                        }
                    }
                }
            }
            Section {
                Text(String(format:"Tốc độ đọc · %.1f×",speed))
                Slider(value:$speed,in:0.8...2,step:0.1)
                Text("Âm lượng giọng đọc · \(Int((volume*100).rounded()))%")
                Slider(value:$volume,in:0...2,step:0.05)
                Toggle("Tự đọc nhanh khi câu dồn lại",isOn:$accelerate)
                Toggle("Bỏ câu cũ, đọc câu mới ngay",isOn:$interruptSpeech)
                if !interruptSpeech { Text("Đọc hết câu hiện tại, giữ tối đa hai câu chờ mới nhất.").font(.footnote).foregroundStyle(.secondary) }
                Toggle("Đọc theo cảm xúc nhân vật (tự nhận diện)",isOn:$emotion)
                if emotion { Text("Tự phát hiện vui, buồn, tức giận, sợ hãi, ngạc nhiên, thì thầm, hét lớn để chỉnh cao độ, tốc độ, âm lượng; nếu dùng VieNeu sẽ gửi kèm gợi ý cảm xúc.").font(.footnote).foregroundStyle(.secondary) }
                if volume > 1 { Text("Mức 101–200% khuếch đại WAV trực tiếp khi phát VieNeu (tối đa +6 dB). Giọng hệ thống giới hạn ở 100% của iOS.").font(.footnote).foregroundStyle(.secondary) }
            }
            Section {
                Button(previewing ? "Đang chuẩn bị…" : "Nghe thử") { Task { await audition() } }.disabled(previewing)
                if !prompt.isEmpty { Text(prompt).font(.footnote).foregroundStyle(.secondary) }
            }
            if voice > 0 { DirectVoiceFields() }
            castEditor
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
        guard previewing else { return }
        audio?.volume = min(1, max(0, Float(volume)))
        if let audio, audio.play() { player = audio }
        else { prompt = "Kiểm tra URL, khóa và trạng thái ViNeu. Bản mẫu cần WAV trong 800 ms." }
    }
    private var television: some View {
        Group {
            TVPairing()
            row(.recognition,"viewfinder")
            row(.captions,"captions.bubble")
        }
    }
}
