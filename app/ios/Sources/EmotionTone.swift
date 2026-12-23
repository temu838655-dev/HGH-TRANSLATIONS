import Foundation

/// Lightweight offline emotion classifier for game dialogue lines (VI + EN + JA + punctuation).
struct EmotionTone: Equatable {
    let code: String
    let label: String
    let pitchMul: Float
    let rateMul: Float
    let volumeMul: Float

    static let neutral = EmotionTone(code: "neutral", label: "Bình thường", pitchMul: 1.00, rateMul: 1.00, volumeMul: 1.00)
    static let happy = EmotionTone(code: "happy", label: "Vui vẻ", pitchMul: 1.12, rateMul: 1.06, volumeMul: 1.00)
    static let sad = EmotionTone(code: "sad", label: "Buồn bã", pitchMul: 0.86, rateMul: 0.86, volumeMul: 0.88)
    static let angry = EmotionTone(code: "angry", label: "Tức giận", pitchMul: 0.90, rateMul: 1.12, volumeMul: 1.00)
    static let fear = EmotionTone(code: "fear", label: "Sợ hãi", pitchMul: 1.14, rateMul: 1.14, volumeMul: 0.96)
    static let surprise = EmotionTone(code: "surprise", label: "Ngạc nhiên", pitchMul: 1.22, rateMul: 1.08, volumeMul: 1.00)
    static let whisper = EmotionTone(code: "whisper", label: "Thì thầm", pitchMul: 0.93, rateMul: 0.84, volumeMul: 0.62)
    static let shout = EmotionTone(code: "shout", label: "Hét lớn", pitchMul: 1.18, rateMul: 1.16, volumeMul: 1.00)
    private static let question = EmotionTone(code: "neutral", label: "Hỏi", pitchMul: 1.12, rateMul: 1.00, volumeMul: 1.00)
    private static let exclaim = EmotionTone(code: "neutral", label: "Nhấn mạnh", pitchMul: 1.06, rateMul: 1.08, volumeMul: 1.00)

    private static let whisperKeywords = [
        "(whisper", "[whisper", "*whisper", "whisper", "quietly", "softly", "shh", "hush",
        "thì thầm", "khẽ nói", "nói nhỏ", "suỵt", "suyt", "lặng lẽ", "đừng gây tiếng động", "囁"
    ]
    private static let surpriseKeywords = [
        "?!", "!?", "？！", "！？", "what the", "no way", "unbelievable", "oh my god", "omg",
        "are you kidding", "impossible", "really?",
        "trời ơi", "ôi trời", "không thể nào", "không thể tin", "thật sao", "cái gì", "sao cơ", "hả?", "chuyện gì vậy",
        "まさか", "本当", "えっ", "なに", "😲", "😮", "🤯"
    ]
    private static let angryKeywords = [
        "angry", "furious", "damn", "bastard", "shut up", "idiot", "stupid", "fool",
        "hate you", "how dare", "unforgivable", "kill you",
        "tức giận", "tức quá", "giận dữ", "phẫn nộ", "chết tiệt", "khốn kiếp", "đồ ngu", "im đi", "biến đi", "câm mồm",
        "đừng hòng", "không thể tha thứ", "tao sẽ giết", "ta sẽ giết", "ghét ngươi", "khốn nạn",
        "くそ", "ふざけ", "黙れ", "許さ", "🤬", "😡", "😠"
    ]
    private static let fearKeywords = [
        "afraid", "scared", "terrified", "panic", "danger", "monster", "horror",
        "stay back", "help me", "watch out", "look out", "run away",
        "sợ hãi", "sợ quá", "kinh hoàng", "hoảng loạn", "run sợ", "cứu với", "cứu tôi", "cứu mạng", "nguy hiểm",
        "chạy mau", "trốn mau", "quái vật", "chết mất", "không xong rồi", "đừng lại gần", "cẩn thận", "coi chừng",
        "怖い", "逃げ", "助けて", "😱", "😨", "😰"
    ]
    private static let shoutKeywords = [
        "!!", "hét lên", "gào lên", "chạy đi!", "dừng lại!", "nhanh lên!", "bắn đi!", "tấn công!", "xông lên!",
        "run!", "stop!", "fire!", "attack!", "hurry!"
    ]
    private static let sadKeywords = [
        "sad", "cry", "crying", "tears", "sorry", "apologize", "regret",
        "goodbye", "farewell", "alone", "lonely", "forgive me", "heartbroken", "miss you",
        "buồn bã", "buồn quá", "khóc", "nước mắt", "xin lỗi", "rất tiếc", "đau lòng", "đau khổ", "chia tay", "mất rồi",
        "tạm biệt", "cô đơn", "tha lỗi", "hy sinh", "không còn nữa", "nhớ em", "nhớ anh",
        "悲しい", "泣", "ごめん", "さよなら", "😢", "😭", "💔", "😔"
    ]
    private static let happyKeywords = [
        "happy", "glad", "awesome", "wonderful", "congrat", "we did it", "we won",
        "thank you", "love you", "haha", "hehe", "yay",
        "vui vẻ", "vui quá", "hạnh phúc", "tuyệt vời", "tuyệt quá", "chúc mừng", "thắng rồi", "làm được rồi",
        "cảm ơn", "yêu em", "yêu anh", "thích quá", "đáng yêu", "ha ha", "hì hì",
        "嬉しい", "やった", "ありがとう", "大好き", "😄", "😊", "😁", "😂", "❤", "🎉"
    ]

    private static func matches(_ text: String, _ terms: [String]) -> Bool {
        for term in terms where text.contains(term) { return true }
        return false
    }

    private static func isAllCapsShout(_ raw: String) -> Bool {
        guard raw.contains("!") else { return false }
        var letters = 0
        var upper = 0
        for scalar in raw.unicodeScalars {
            if CharacterSet.letters.contains(scalar) {
                letters += 1
                if CharacterSet.uppercaseLetters.contains(scalar) { upper += 1 }
            }
        }
        return letters >= 6 && upper * 5 >= letters * 4
    }

    static func detect(_ vietnamese: String, original: String = "") -> EmotionTone {
        let vi = vietnamese.trimmingCharacters(in: .whitespacesAndNewlines)
        let src = original.trimmingCharacters(in: .whitespacesAndNewlines)
        let combined = (vi + " " + src).lowercased()
        guard !combined.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return .neutral }

        if matches(combined, whisperKeywords) { return .whisper }
        if matches(combined, surpriseKeywords) { return .surprise }
        if matches(combined, angryKeywords) { return .angry }
        if matches(combined, fearKeywords) { return .fear }
        if matches(combined, shoutKeywords) || isAllCapsShout(src) || isAllCapsShout(vi) { return .shout }
        if matches(combined, sadKeywords) { return .sad }
        if matches(combined, happyKeywords) { return .happy }

        if vi.hasSuffix("...") || vi.hasSuffix("…") { return .sad }
        if vi.hasSuffix("?") || vi.hasSuffix("？") { return .question }
        if vi.hasSuffix("!") || vi.hasSuffix("！") { return .exclaim }
        return .neutral
    }

    static func clamp(_ value: Float, min lo: Float, max hi: Float) -> Float {
        Swift.max(lo, Swift.min(hi, value))
    }
}
