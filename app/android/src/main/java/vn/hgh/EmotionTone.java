package vn.hgh;

import java.util.Locale;
import java.util.regex.Pattern;

/** Lightweight offline emotion classifier for game dialogue lines (VI + EN + JA + punctuation). */
final class EmotionTone {
    static final EmotionTone NEUTRAL = new EmotionTone("neutral", "Bình thường", 1.00f, 1.00f, 1.00f);
    static final EmotionTone HAPPY = new EmotionTone("happy", "Vui vẻ", 1.12f, 1.06f, 1.00f);
    static final EmotionTone SAD = new EmotionTone("sad", "Buồn bã", 0.86f, 0.86f, 0.88f);
    static final EmotionTone ANGRY = new EmotionTone("angry", "Tức giận", 0.90f, 1.12f, 1.00f);
    static final EmotionTone FEAR = new EmotionTone("fear", "Sợ hãi", 1.14f, 1.14f, 0.96f);
    static final EmotionTone SURPRISE = new EmotionTone("surprise", "Ngạc nhiên", 1.22f, 1.08f, 1.00f);
    static final EmotionTone WHISPER = new EmotionTone("whisper", "Thì thầm", 0.93f, 0.84f, 0.62f);
    static final EmotionTone SHOUT = new EmotionTone("shout", "Hét lớn", 1.18f, 1.16f, 1.00f);

    private static final EmotionTone QUESTION = new EmotionTone("neutral", "Hỏi", 1.12f, 1.00f, 1.00f);
    private static final EmotionTone EXCLAIM = new EmotionTone("neutral", "Nhấn mạnh", 1.06f, 1.08f, 1.00f);

    final String code;
    final String label;
    final float pitchMul;
    final float rateMul;
    final float volumeMul;

    private EmotionTone(String code, String label, float pitchMul, float rateMul, float volumeMul) {
        this.code = code;
        this.label = label;
        this.pitchMul = pitchMul;
        this.rateMul = rateMul;
        this.volumeMul = volumeMul;
    }

    private static final Pattern WHISPER_RE = Pattern.compile(
        "(\\(whisper|\\[whisper|\\*whisper|\\bwhisper\\b|\\bquietly\\b|\\bsoftly\\b|\\bshh+\\b|\\bhush\\b|"
        + "thì thầm|khẽ nói|nói nhỏ|suỵt|suyt|lặng lẽ|đừng gây tiếng động|囁|"
        + "小声|低声|耳语|嘘|속삭|조용히|쉿|กระซิบ|เบาๆ|bisik|pelan|همس|بهدوء)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern ANGRY_RE = Pattern.compile(
        "(\\bangry\\b|\\bfurious\\b|\\bdamn\\b|\\bbastard\\b|\\bshut up\\b|\\bidiot\\b|\\bstupid\\b|\\bfool\\b|"
        + "\\bhate you\\b|\\bhow dare\\b|\\bunforgivable\\b|\\bkill you\\b|"
        + "tức giận|tức quá|giận dữ|phẫn nộ|chết tiệt|khốn kiếp|đồ ngu|im đi|biến đi|câm mồm|"
        + "đừng hòng|không thể tha thứ|tao sẽ giết|ta sẽ giết|ghét ngươi|khốn nạn|"
        + "くそ|ふざけ|黙れ|許さ|混蛋|该死|闭嘴|可恶|愤怒|生气|不可原谅|"
        + "화나|짜증|닥쳐|꺼져|바보|멍청|용서 못|"
        + "โกรธ|หุบปาก|บ้าเอ๊ย|marah|diam|brengsek|bodoh|غاضب|اخرس|لعين|🤬|😡|😠)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern FEAR_RE = Pattern.compile(
        "(\\bafraid\\b|\\bscared\\b|\\bterrified\\b|\\bpanic\\b|\\bdanger\\b|\\bmonster\\b|\\bhorror\\b|"
        + "\\bstay back\\b|\\bhelp me\\b|\\bwatch out\\b|\\blook out\\b|\\brun away\\b|"
        + "sợ hãi|sợ quá|kinh hoàng|hoảng loạn|run sợ|cứu với|cứu tôi|cứu mạng|nguy hiểm|"
        + "chạy mau|trốn mau|quái vật|chết mất|không xong rồi|đừng lại gần|cẩn thận|coi chừng|"
        + "怖い|逃げ|助けて|害怕|救命|快跑|危险|怪物|小心|可怕|"
        + "무서|도망|살려|위험|조심|괴물|กลัว|ช่วยด้วย|หนี|อันตราย|takut|tolong|bahaya|خائف|النجدة|خطر|😱|😨|😰)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern SURPRISE_RE = Pattern.compile(
        "(\\?+!+|!+\\?+|？！|！？|\\bwhat the\\b|\\bno way\\b|\\bunbelievable\\b|\\boh my god\\b|\\bomg\\b|"
        + "\\bare you kidding\\b|\\bimpossible\\b|\\bwait, what\\b|\\breally\\?|"
        + "trời ơi|ôi trời|không thể nào|không thể tin|thật sao|cái gì|sao cơ|hả\\?|chuyện gì vậy|"
        + "まさか|本当|えっ|なに|不可能|怎么可能|真的吗|天哪|不会吧|什么|"
        + "설마|진짜|말도 안|대박|뭐야|깜짝|ไม่จริง|จริงเหรอ|ตกใจ|tidak mungkin|benarkah|astaga|مستحيل|حقا|😲|😮|🤯)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern SHOUT_RE = Pattern.compile(
        "(!{2,}|hét lên|gào lên|chạy đi!|dừng lại!|nhanh lên!|bắn đi!|tấn công!|xông lên!|"
        + "\\brun!|\\bstop!|\\bfire!|\\battack!|\\bhurry!)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern SAD_RE = Pattern.compile(
        "(\\bsad\\b|\\bcry\\b|\\bcrying\\b|\\btears\\b|\\bsorry\\b|\\bapologize\\b|\\bregret\\b|"
        + "\\bgoodbye\\b|\\bfarewell\\b|\\balone\\b|\\blonely\\b|\\bforgive me\\b|\\bheartbroken\\b|\\bmiss you\\b|"
        + "buồn|khóc|nước mắt|xin lỗi|rất tiếc|đau lòng|đau khổ|chia tay|mất rồi|"
        + "tạm biệt|cô đơn|tha lỗi|hy sinh|không còn nữa|nhớ em|nhớ anh|"
        + "悲しい|泣|ごめん|さよなら|难过|伤心|对不起|再见|哭|眼泪|孤独|想你|"
        + "슬퍼|울어|미안|잘 가|외로|보고 싶|เศร้า|ขอโทษ|ลาก่อน|ร้องไห้|sedih|maaf|selamat tinggal|menangis|حزين|آسف|وداعا|😢|😭|💔|😔)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern HAPPY_RE = Pattern.compile(
        "(\\bhappy\\b|\\bglad\\b|\\bawesome\\b|\\bwonderful\\b|\\bcongrat|\\bwe did it\\b|\\bwe won\\b|"
        + "\\bthank you\\b|\\blove you\\b|\\bhaha+\\b|\\bhehe+\\b|\\byay\\b|"
        + "vui vẻ|vui quá|hạnh phúc|tuyệt vời|tuyệt quá|chúc mừng|thắng rồi|làm được rồi|"
        + "cảm ơn|yêu em|yêu anh|thích quá|đáng yêu|ha ha|hì hì|hehe|"
        + "嬉しい|やった|ありがとう|大好き|开心|高兴|太好了|恭喜|谢谢|爱你|赢了|"
        + "기뻐|행복|고마워|사랑해|좋아|축하|이겼다|ดีใจ|ขอบคุณ|รัก|ยินดี|senang|bahagia|terima kasih|cinta|سعيد|شكرا|أحبك|😄|😊|😁|😂|❤|🎉)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static boolean isAllCapsShout(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        int letters = 0, upper = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isLetter(c)) {
                letters++;
                if (Character.isUpperCase(c)) upper++;
            }
        }
        return letters >= 6 && upper * 5 >= letters * 4 && raw.contains("!");
    }

    static EmotionTone detect(String vietnamese, String original) {
        String vi = CharacterSpeech.words(vietnamese == null ? "" : vietnamese).trim();
        String src = CharacterSpeech.words(original == null ? "" : original).trim();
        String combined = (vi + " " + src).toLowerCase(Locale.ROOT);
        if (combined.trim().isEmpty()) return NEUTRAL;

        if (WHISPER_RE.matcher(combined).find()) return WHISPER;
        if (SURPRISE_RE.matcher(combined).find()) return SURPRISE;
        if (ANGRY_RE.matcher(combined).find()) return ANGRY;
        if (FEAR_RE.matcher(combined).find()) return FEAR;
        if (SHOUT_RE.matcher(combined).find() || isAllCapsShout(src) || isAllCapsShout(vi)) return SHOUT;
        if (SAD_RE.matcher(combined).find()) return SAD;
        if (HAPPY_RE.matcher(combined).find()) return HAPPY;

        if (vi.endsWith("...") || vi.endsWith("…")) return SAD;
        if (vi.endsWith("?") || vi.endsWith("？")) return QUESTION;
        if (vi.endsWith("!") || vi.endsWith("！")) return EXCLAIM;
        return NEUTRAL;
    }

    static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
