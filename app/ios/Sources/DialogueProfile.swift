import AVFoundation
import SwiftUI

enum DialogueStyle: String, CaseIterable {
    case natural, literal, concise, cinematic, casual, formal, fantasy, military, humorous, siblings, gritty, western, podcast, narration, news, study, custom

    var label: String {
        switch self {
        case .natural: return "Tự nhiên"
        case .literal: return "Sát nghĩa"
        case .concise: return "Ngắn gọn"
        case .cinematic: return "Điện ảnh"
        case .casual: return "Đời thường"
        case .formal: return "Trang trọng"
        case .fantasy: return "Kỳ ảo"
        case .military: return "Quân sự"
        case .humorous: return "Hài hước"
        case .siblings: return "Anh–em"
        case .gritty: return "Bụi bặm"
        case .western: return "Cao bồi"
        case .podcast: return "Podcast"
        case .narration: return "Thuyết minh"
        case .news: return "Tin tức"
        case .study: return "Học tập"
        case .custom: return "Tùy chỉnh"
        }
    }

    var guidance: String {
        switch self {
        case .natural: return "Dùng tiếng Việt tự nhiên, xưng hô theo mối quan hệ của nhân vật."
        case .literal: return "Bám sát nghĩa gốc, giữ các chi tiết và thuật ngữ chuyên môn."
        case .concise: return "Ưu tiên câu ngắn, đọc nhanh nhưng giữ đủ mục tiêu và điều kiện nhiệm vụ."
        case .cinematic: return "Giữ nhịp thoại giàu cảm xúc, ngắt câu như phụ đề phim."
        case .casual: return "Dùng cách nói gần gũi trong giao tiếp hằng ngày, phù hợp lứa tuổi."
        case .formal: return "Dùng từ lịch sự và chính xác, chú ý chức danh, vai vế."
        case .fantasy: return "Dùng lối kể sử thi và từ Hán Việt vừa phải cho phép thuật, tước vị và truyền thuyết."
        case .military: return "Dùng khẩu lệnh dứt khoát, giữ nguyên mật danh, tọa độ và cấp bậc."
        case .humorous: return "Giữ lối chơi chữ và giọng trêu đùa của bản gốc. Tôn trọng cảnh nghiêm túc."
        case .siblings: return "Ưu tiên anh và em khi phù hợp tuổi, vai vế và quan hệ giữa các nhân vật."
        case .gritty: return "Dùng khẩu ngữ đường phố, câu ngắn và thẳng. Giữ mức độ thô tục của bản gốc."
        case .western: return "Dùng giọng miền Viễn Tây, mộc mạc và dứt khoát. Giữ nguyên địa danh."
        case .podcast: return "Dùng lời kể gần gũi, nhịp nói tự nhiên, dễ nghe khi đọc thành tiếng."
        case .narration: return "Viết lời thuyết minh trôi chảy, dễ đọc, hạn chế viết tắt."
        case .news: return "Dùng giọng bản tin rõ ràng, khách quan, giữ đúng số liệu và trích dẫn."
        case .study: return "Giữ cấu trúc ý của bản gốc và từ khóa quan trọng trong ngoặc để học ngôn ngữ."
        case .custom: return "Mô tả cách xưng hô, giọng văn hoặc thuật ngữ riêng cho trò chơi."
        }
    }

    static func customText(_ game: String) -> String {
        let value = UserDefaults.standard.string(forKey:"hgh.customPrompt." + game) ?? ""
        return value.trimmingCharacters(in:.whitespacesAndNewlines)
    }
    static func instruction(_ game: String) -> String {
        let style = Self(rawValue:GameProfiles.style(game)) ?? .natural
        guard style == .custom else { return style.guidance }
        let text = customText(game)
        return text.isEmpty ? Self.natural.guidance : text
    }
}

struct CharacterTimbre: Codable {
    var identifier = ""
    var pitch = 1.0

    static func all(_ game: String) -> [String:Self] {
        var result = [String:Self]()
        let pitch: [String:Double] = ["Minh Quân":0.90, "Mai Anh":1.08, "Quang Sơn":0.96,
                                      "Ngọc Trân":1.15, "Adam":0.84, "Kim Thanh":1.03,
                                      "Anh Khôi":0.93, "Minh Đức":0.88, "Mạnh Dũng":0.86,
                                      "Ngọc Huyền":1.10, "Ngọc Linh":1.06, "Phạm Tuyên":0.91,
                                      "Quỳnh Anh":1.12, "Thanh Bình":0.95, "Trúc Ly":1.14,
                                      "Xuân Vĩnh":0.98, "Đoan Trang":1.05, "Minh Triết":0.89,
                                      "Mỹ Duyên":1.09, "Thái Sơn":0.92, "Thùy Dung":1.07,
                                      "Thục Đoan":1.13, "Đức Trí":0.87]
        for (name, voice) in GameProfiles.cast(game) {
            result[name] = Self(identifier:"", pitch:pitch[voice] ?? 1.0)
        }
        if let data = UserDefaults.standard.data(forKey:"hgh.timbre."+game),
           let saved = try? JSONDecoder().decode([String:Self].self,from:data) {
            result.merge(saved) { _, new in new }
        }
        return result
    }

    static func save(_ cast: [String:Self], game: String) {
        UserDefaults.standard.set(try? JSONEncoder().encode(cast),forKey:"hgh.timbre."+game)
    }

    var voice: AVSpeechSynthesisVoice? {
        if !identifier.isEmpty, let chosen = AVSpeechSynthesisVoice(identifier:identifier),
           chosen.language.hasPrefix("vi") { return chosen }
        if let id = UserDefaults.standard.string(forKey:"hgh.localVoice"), !id.isEmpty,
           let voice = AVSpeechSynthesisVoice(identifier:id),voice.language.hasPrefix("vi") { return voice }
        return AVSpeechSynthesisVoice(language:"vi-VN")
    }

    static let stickyTTL: TimeInterval = 12.0
    private static var stickySpeaker = ""
    private static var stickyGame = ""
    private static var stickyAt: TimeInterval = 0

    static func resetStickySpeaker() {
        stickySpeaker = ""; stickyGame = ""; stickyAt = 0
    }

    // An on-device translator may have translated the label or omitted it entirely.
    static func dialogue(_ translation:String, source:String, game:String, now:TimeInterval = ProcessInfo.processInfo.systemUptime) -> (String,Self,String?) {
        if stickyGame != game {
            stickySpeaker = ""; stickyGame = game; stickyAt = 0
        }
        let names = GameProfiles.cast(game).keys
        func parse(_ text:String) -> (label:String, body:String)? {
            guard let sep = text.range(of:#"^.{1,48}?(?:[:：]|\s+[-–—]\s+)\s*"#,options:.regularExpression) else { return nil }
            let label = text[sep].trimmingCharacters(in:CharacterSet(charactersIn:" :：-–—[]\t\n"))
            let body = text[sep.upperBound...].trimmingCharacters(in:.whitespacesAndNewlines)
            return body.isEmpty ? nil : (label,body)
        }
        func resolve(label:String, body:String) -> (String,Self,String?) {
            if let speaker = names.first(where: { $0.caseInsensitiveCompare(label) == .orderedSame }) {
                return (body, all(game)[speaker] ?? Self(), GameProfiles.cast(game)[speaker])
            }
            let h = abs(label.lowercased().unicodeScalars.reduce(5381) { (($0 << 5) &+ $0) &+ Int($1.value) })
            let female = GameProfiles.isLikelyFemale(label)
            let spread = female ? [1.06, 1.10, 1.14, 1.08, 1.12] : [0.86, 0.91, 0.95, 0.89, 0.98]
            return (body, Self(identifier:"", pitch:spread[h % spread.count]), GameProfiles.nextVoice(h, for: label))
        }
        let result = parse(translation)
        let original = parse(source)
        for label in [result?.label, original?.label].compactMap({ $0 }) {
            stickySpeaker = label
            stickyAt = now
            return resolve(label: label, body: result?.body ?? translation)
        }
        if !stickySpeaker.isEmpty, now - stickyAt <= stickyTTL {
            return resolve(label: stickySpeaker, body: translation)
        }
        return (translation, Self(),nil)
    }
}

struct CharacterEditor: View {
    let name:String
    let choices:[String]
    @Binding var serverVoice:String
    @Binding var local:CharacterTimbre
    @State private var player = AVSpeechSynthesizer()
    @State private var failed = false
    @AppStorage("hgh.speed") private var speed = 1.0
    private let installed = AVSpeechSynthesisVoice.speechVoices().filter { $0.language.hasPrefix("vi") }

    var body: some View {
        Form {
            Section("ViNeu trực tiếp") {
                Picker("Giọng ViNeu",selection:$serverVoice) {
                    ForEach(choices,id:\.self) { label in
                        Text(label).tag(label.components(separatedBy:" · ").last ?? "")
                    }
                }
            }
            Section("Giọng hệ thống") {
                Picker("Giọng trên thiết bị",selection:$local.identifier) {
                    Text("Mặc định").tag("")
                    ForEach(installed,id:\.identifier) { option in Text(option.name).tag(option.identifier) }
                }
                Text(String(format:"Cao độ · %.0f%%",local.pitch*100))
                Slider(value:$local.pitch,in:0.7...1.4,step:0.05)
                Button("Nghe thử giọng trên thiết bị") {
                    guard let voice = local.voice else { failed = true; return }
                    failed = false
                    player.stopSpeaking(at:.immediate)
                    let line = AVSpeechUtterance(string:"Tôi là " + name + ". Hãy đi cùng tôi!")
                    line.voice = voice
                    line.volume = min(1, max(0, Float(UserDefaults.standard.object(forKey:"hgh.volume") as? Double ?? 1)))
                    line.pitchMultiplier = Float(local.pitch)
                    line.rate = Float(speed) * AVSpeechUtteranceDefaultSpeechRate
                    player.speak(line)
                }
                if failed { Text("Chưa có giọng đọc tiếng Việt.").foregroundStyle(.secondary) }
            }
        }.navigationTitle(name).navigationBarTitleDisplayMode(.inline)
          .onDisappear { player.stopSpeaking(at:.immediate) }
    }
}
