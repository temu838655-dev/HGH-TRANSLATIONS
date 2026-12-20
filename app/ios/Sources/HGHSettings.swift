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
        id == "default" ? "Mặc định" : titles[id] ?? id
    }
    static func cast(_ id:String) -> [String:String] {
        UserDefaults.standard.dictionary(forKey:"hgh.cast."+id) as? [String:String]
            ?? featured.first { $0.id == id }?.cast ?? [:]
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

enum SettingsPage: String, CaseIterable {
    case hub = "Cài đặt", translation = "Cách dịch", voice = "Giọng đọc"
    case captions = "Phụ đề", profiles = "Hồ sơ game", catalog = "Kho game", tv = "Phụ đề trên TV"
}

@MainActor struct HGHSettings: View {
    let page: SettingsPage
    @Environment(\.dismiss) private var dismiss
    @StateObject private var live = Live()
    @AppStorage("hgh.narrate") private var narrate = false
    @AppStorage("hgh.engine") private var engine = "local"
    @AppStorage("hgh.context") private var context = 2
    @AppStorage("hgh.bilingual") private var bilingual = false
    @AppStorage("hgh.hold") private var hold = 3.0
    @AppStorage("hgh.size") private var scale = 1.0
    @AppStorage("hgh.scan") private var scan = 3
    @AppStorage("hgh.fast") private var fast = false
    @AppStorage("hgh.speed") private var speed = 1.0
    @AppStorage("hgh.voice") private var voice = 0
    @AppStorage("hgh.speak") private var speak = false
    @AppStorage("hgh.emotion") private var emotion = false
    @AppStorage("hgh.accelerate") private var accelerate = false
    @AppStorage("hgh.game") private var game = "default"
    @State private var style = "natural"
    @State private var actor = ""
    @State private var casting = [String:String]()
    @State private var prompt = ""
    @State private var preview = AVSpeechSynthesizer()
    @State private var player: AVAudioPlayer?
    @State private var previewing = false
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
                switch item {
                case .hub: hub
                case .translation: translation
                case .voice: voices
                case .captions: captions
                case .tv: television
                case .profiles: profiles
                case .catalog: EmptyView()
                }
            }.scrollContentBackground(.hidden)
                .background(LinearGradient(colors:[Color(white:0.14),Color(white:0.055)],startPoint:.top,endPoint:.bottom))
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
                row(.translation,"character.book.closed",engine == "gemini" ? "Gemini" : "Dịch máy")
                row(.voice,"waveform",String(format:"%.1f×",speed))
                row(.captions,"captions.bubble")
                row(.profiles,"gamecontroller",GameProfiles.title(game))
            }
            Section {
                row(.catalog,"books.vertical")
                row(.tv,"tv")
            }
            Section("HGH-TRAÁNLATOR") {
                Text("Tìm game ngoại tuyến. Gemini dịch trực tiếp với khóa cá nhân hoặc qua Companion.").font(.footnote).foregroundStyle(.secondary)
                Link("Giấy phép dữ liệu Wikipedia",destination:URL(string:"https://creativecommons.org/licenses/by-sa/4.0/")!)
            }
        }
    }
    private var serverFields: some View {
        Section("Companion") {
            TextField("https://máy-chủ", text:$live.server).keyboardType(.URL)
                .textInputAutocapitalization(.never).autocorrectionDisabled()
            SecureField("Mã Companion trong phiên",text:$live.token)
            Text("Mã Companion chỉ giữ trong bộ nhớ khi ứng dụng đang chạy.").font(.footnote).foregroundStyle(.secondary)
        }
    }
    private var translation: some View {
        Group {
            Picker("Chế độ",selection:$narrate) {
                Text("Dịch").tag(false)
                Text("Thuyết minh").tag(true)
            }.pickerStyle(.segmented)
            if narrate { Text("Đọc nguyên văn tiếng Việt trên màn hình.").foregroundStyle(.secondary) }
            Section("Bộ dịch") {
                Picker("Bộ dịch",selection:$engine) {
                    Label("Dịch máy",systemImage:"iphone").tag("local")
                    Label("Google Gemini",systemImage:"sparkles").tag("gemini")
                }.pickerStyle(.inline).labelsHidden()
                Text(engine == "local" ? "Dịch trên máy cần iOS 18 và gói ngôn ngữ tương thích." : "Gemini sử dụng lời thoại và hồ sơ của game đang chọn. Có thể phát sinh phí dịch vụ.").font(.footnote).foregroundStyle(.secondary)
                if engine == "gemini" { Stepper("Câu trước gửi kèm · \(context)",value:$context,in:0...6) }
            }
            if engine == "gemini" {
                PersonalGeminiSettings(configured:$live.personalKey)
                if !live.personalKey { serverFields }
            }
            row(.profiles,"gamecontroller",GameProfiles.title(game))
        }
    }
    private var captions: some View {
        Group {
            Section {
                Toggle("Hiện cả câu gốc",isOn:$bilingual)
                Text("Giữ câu sau khi chữ biến mất · \(Int(hold)) giây")
                Slider(value:$hold,in:0...8,step:1)
            }
            Section("Cỡ chữ phụ đề") {
                Text("Cỡ chữ · \(Int((scale*100).rounded()))%")
                Slider(value:$scale,in:0.7...1.8,step:0.05)
                Text("Theo tôi, đi lối này!").font(.system(size:17*scale,weight:.semibold)).foregroundStyle(gold)
            }
            Section("Nhận dạng hình ảnh") {
                Picker("Cách đọc",selection:$fast) {
                    Text("Kỹ").tag(false)
                    Text("Nhanh").tag(true)
                }
                Stepper("Quét \(scan) lần mỗi giây",value:$scan,in:1...6)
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
                NavigationLink("Thêm từ kho game",value:SettingsPage.catalog)
                if live.game != "default" {
                    Button("Xóa hồ sơ này",role:.destructive) {
                        let id = live.game
                        let d = UserDefaults.standard
                        d.set(saved.filter { $0 != id && $0 != "default" },forKey:"hgh.profiles")
                        for prefix in ["hgh.cast.", "hgh.style."] { d.removeObject(forKey:prefix+id) }
                        live.game = "default"
                    }
                }
            }
            Section {
                Picker("Phong cách dịch",selection:$style) {
                    Text("Tự nhiên").tag("natural")
                    Text("Sát nghĩa").tag("literal")
                    Text("Ngắn gọn").tag("concise")
                }.onChange(of:style) { value in UserDefaults.standard.set(value,forKey:"hgh.style."+live.game) }
                Text("Áp dụng cho Gemini.").foregroundStyle(.secondary)
            }
            castEditor
        }
    }
    private func loadProfile() {
        style = GameProfiles.style(live.game)
        casting = GameProfiles.cast(live.game)
    }
    private var castEditor: some View {
        Section("Giọng theo nhân vật") {
            Text(GameProfiles.title(live.game)).foregroundStyle(.secondary)
            HStack {
                TextField("Tên nhân vật",text:$actor)
                Button("Thêm") {
                    let name = String(actor.trimmingCharacters(in:.whitespacesAndNewlines).prefix(48))
                    if !name.isEmpty && casting[name] == nil { casting[name] = "Minh Quân" }
                    actor = ""
                }.disabled(casting.count >= 32)
            }
            ForEach(casting.keys.sorted(), id:\.self) { name in
                Picker(name,selection:Binding(get:{casting[name] ?? "Minh Quân"},set:{casting[name]=$0})) {
                    ForEach(live.names.dropFirst().map { $0 },id:\.self) { label in
                        Text(label).tag(label.components(separatedBy:" · ").last ?? "")
                    }
                }.swipeActions { Button("Xóa",role:.destructive) { casting.removeValue(forKey:name) } }
            }
        }.onChange(of:casting) { value in UserDefaults.standard.set(value,forKey:"hgh.cast."+live.game) }
    }
    private var voices: some View {
        Group {
            Section {
                Toggle("Đọc phụ đề",isOn:$speak)
                Picker("Giọng đọc",selection:$voice) {
                    Text("Giọng hệ thống").tag(0)
                    ForEach(1..<live.names.count,id:\.self) { i in Text(live.names[i]).tag(i) }
                }
                if voice > 0 {
                    Text("Giọng ViNeu cần Companion. Trong phiên dịch máy, ứng dụng dùng giọng hệ thống.").font(.footnote).foregroundStyle(.secondary)
                }
            }
            Section {
                Text(String(format:"Tốc độ đọc · %.1f×",speed))
                Slider(value:$speed,in:0.8...2,step:0.1)
                Toggle("Tự đọc nhanh khi câu dồn lại",isOn:$accelerate)
                Toggle("Đọc theo cảm xúc",isOn:$emotion)
            }
            Section {
                Button(previewing ? "Đang chuẩn bị…" : "Nghe thử") { Task { await audition() } }.disabled(previewing)
                if !prompt.isEmpty { Text(prompt).font(.footnote).foregroundStyle(.secondary) }
            }
            if voice > 0 { serverFields; castEditor }
        }
    }
    @MainActor private func audition() async {
        player?.stop(); preview.stopSpeaking(at:.immediate)
        prompt = ""
        let line = "Chào bạn! Hãy cùng khám phá thế giới trong game."
        if voice == 0 {
            let speech = AVSpeechUtterance(string:line)
            guard let vi = AVSpeechSynthesisVoice(language:"vi-VN") else { prompt = "Thiếu giọng tiếng Việt."; return }
            speech.voice = vi
            speech.rate = Float(speed) * AVSpeechUtteranceDefaultSpeechRate
            preview.speak(speech)
            return
        }
        guard let url = live.cueURL else { prompt = "Điền HTTPS và mã Companion để nghe giọng ViNeu."; return }
        previewing = true
        defer { previewing = false }
        let session = URLSession(configuration:.ephemeral,delegate:NoRedirect(),delegateQueue:nil)
        defer { session.invalidateAndCancel() }
        do {
            var req = URLRequest(url:url,timeoutInterval:6)
            req.httpMethod = "POST"
            req.setValue("Bearer "+live.token,forHTTPHeaderField:"Authorization")
            req.setValue("application/json",forHTTPHeaderField:"Content-Type")
            let body: [String:Any] = ["seq":0,"source":"vi","data":line,"speed":speed,"voice":live.names[voice].components(separatedBy:" · ").last ?? ""]
            req.httpBody = try JSONSerialization.data(withJSONObject:body)
            let (bytes,response) = try await session.data(for:req)
            guard previewing else { return }
            guard (response as? HTTPURLResponse)?.statusCode == 200,
                  bytes.count < 5500000, let obj = try JSONSerialization.jsonObject(with:bytes) as? [String:Any],
                  let wav = obj["wav"] as? String, let data = Data(base64Encoded:wav) else { throw URLError(.badServerResponse) }
            player = try AVAudioPlayer(data:data)
            if player?.play() != true { prompt = "Không phát được bản mẫu." }
        } catch { prompt = "ViNeu không trả về giọng đọc. Kiểm tra máy chủ và giọng đã chọn." }
    }
    private var television: some View {
        Group {
            Section("Trình duyệt TV") {
                Text("1. Kết nối TV và Companion trong mạng riêng. Cấu hình HGH_TV_TOKEN và HGH_TV_GAME trên máy chủ.")
                Text("2. Trên TV, mở địa chỉ dưới đây và nhập mã TV riêng.")
                if let base = URL(string: live.server),base.scheme=="https",base.host != nil,
                   let url = URL(string:"/tv",relativeTo:base)?.absoluteURL {
                    Text(url.absoluteString).foregroundStyle(gold).textSelection(.enabled)
                } else { Text("Nhập địa chỉ HTTPS của Companion bên dưới.").foregroundStyle(.secondary) }
                Text("3. Chọn Gemini qua Companion (không dùng khóa cá nhân) và dùng đúng mã game.")
                LabeledContent("Mã game",value:live.game)
                Text("TV nhận phụ đề qua trình duyệt. Để vừa xem HDMI vừa đọc, cần chia màn hình hoặc dùng màn hình thứ hai.").font(.footnote).foregroundStyle(.secondary)
            }
            serverFields
            row(.translation,"character.book.closed")
        }
    }
}
