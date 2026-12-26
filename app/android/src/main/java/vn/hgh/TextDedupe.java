package vn.hgh;

/**
 * Normalizes OCR subtitle text and suppresses near-duplicate frames
 * caused by 1-3 character recognition flicker, without slowing OCR frequency.
 */
final class TextDedupe {
    static String normalize(String text) {
        if (text == null) return "";
        return text.trim()
                .toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[\\s.,!?;:。，！？；：'\"“”()（）|\\[\\]{}~…·—–-]+", "");
    }

    static boolean isNoise(String text) {
        return normalize(text).isEmpty();
    }

    static boolean sameSubtitle(String a, String b) {
        String x = normalize(a);
        String y = normalize(b);
        if (x.isEmpty() || y.isEmpty()) return x.equals(y);
        if (x.equals(y)) return true;
        int lx = x.length();
        int ly = y.length();
        int max = Math.max(lx, ly);
        int min = Math.min(lx, ly);
        // Short lines (<= 4 chars) must match strictly after normalization.
        if (max <= 4) return false;
        String dx = digitsOnly(x);
        String dy = digitsOnly(y);
        if (!dx.isEmpty() && !dy.isEmpty() && !dx.equals(dy)) return false;
        int allowed = Math.max(1, Math.min(3, max / 8));
        if (max - min > allowed) return false;
        return editDistanceBounded(x, y, allowed) <= allowed;
    }

    private static String digitsOnly(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') sb.append(c);
        }
        return sb.toString();
    }

    private static int editDistanceBounded(String a, String b, int limit) {
        int la = a.length();
        int lb = b.length();
        int[] prev = new int[lb + 1];
        int[] curr = new int[lb + 1];
        for (int j = 0; j <= lb; j++) prev[j] = j;
        for (int i = 1; i <= la; i++) {
            curr[0] = i;
            int rowMin = curr[0];
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= lb; j++) {
                int cost = ca == b.charAt(j - 1) ? 0 : 1;
                int v = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                curr[j] = v;
                if (v < rowMin) rowMin = v;
            }
            if (rowMin > limit) return limit + 1;
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[lb];
    }

    private static final java.util.regex.Pattern NUMBERED_CHOICE =
            java.util.regex.Pattern.compile("^\\s*\\d{1,2}[.)]\\s+.+");

    private static final java.util.regex.Pattern HUD_PROMPT =
            java.util.regex.Pattern.compile(
                    "^\\s*(?:\\[[a-z0-9+\\-/ △○□×]{1,8}\\]|\\([a-z0-9+\\-/ △○□×]{1,8}\\)|[△○□×]+|"
                            + "(?:press|hold|tap|nhấn|giữ)\\s+(?:to\\s+skip|(?:\\[?[a-z0-9△○□×]{1,6}\\]?|cross|circle|square|triangle|any\\s+button)(?:\\s+to\\s+[a-z]{2,14})?)|"
                            + "(?:l1|l2|l3|r1|r2|r3|esc|tab|ctrl|alt|shift|options|share|touchpad|select|start|menu)(?:\\s*[+/]\\s*(?:l1|l2|l3|r1|r2|r3|esc|tab|ctrl|alt|shift|x|y|a|b))?|"
                            + "(?:hp|mp|sp|ap|fp|ep|xp|exp|lv\\.?|lvl\\.?|fps|ping|ammo|score|pts|gold|gil|cash|money|souls|runes)\\s*[:=]?\\s*\\d[\\d.,/ %]*|"
                            + "[$€£¥₫]\\s*\\d[\\d.,]*|\\d[\\d.,]*\\s*(?:pts|points|xp|exp|gp|g|gold|gil|runes|souls|credits|eddies|caps)|"
                            + "(?:[nswe]|ne|nw|se|sw)(?:\\s+(?:[nswe]|ne|nw|se|sw|\\d{1,3}°?)){1,7}|"
                            + "(?:open|talk|pickup|pick\\s+up|loot|skip|interact|examine|search|climb|jump|dodge|sprint|reload|save|load|mở|nói\\s+chuyện|nhặt|bỏ\\s+qua|tương\\s+tác)|"
                            + "\\d{1,2}:\\d{2}(?::\\d{2})?|[x×]\\d{1,4}|\\d{1,4}\\s*/\\s*\\d{1,4}|"
                            + "\\d+(?:\\.\\d+)?\\s*(?:s|ms|fps|m|km|%|/\\d+)|"
                            + "[+\\-]?\\d{1,5}\\s*(?:dmg|damage|heal|gold|xp|gp)?)\\s*$",
                    java.util.regex.Pattern.CASE_INSENSITIVE);

    private static boolean isGarbageOcr(String trimmed) {
        int total = trimmed.length();
        if (total == 0) return true;
        int lettersOrDigits = 0;
        int letters = 0;
        int maxRun = 1;
        int run = 1;
        char prev = 0;
        for (int i = 0; i < total; i++) {
            char c = trimmed.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                lettersOrDigits++;
                if (Character.isLetter(c)) letters++;
            }
            if (!Character.isWhitespace(c) && c == prev) {
                run++;
                if (run > maxRun) maxRun = run;
            } else {
                run = 1;
            }
            prev = c;
        }
        if (letters == 0) return true;
        if (maxRun >= 5 && total <= 12) return true;
        if (total >= 3 && lettersOrDigits * 100 / total < 45) return true;
        if (total == 1 && trimmed.charAt(0) < 128) return true;
        return false;
    }

    static boolean hasNumberedChoices(String text) {
        if (text == null || !text.contains("\n")) return false;
        int hits = 0;
        for (String line : text.split("\\r?\\n")) {
            if (NUMBERED_CHOICE.matcher(line).matches()) hits++;
        }
        return hits >= 2;
    }

    /** Removes obvious HUD clutter (button prompts, standalone signs, garbled OCR, skill cooldowns, numeric counters) while keeping dialogue and numbered choices. */
    private static final java.util.regex.Pattern INDEX=java.util.regex.Pattern.compile("^([0-9]{1,2})[.)]\\s+.+");
    static String recoverChoices(String raw){
        String[] rows=raw.split("\\r?\\n");
        for(int j=1;j+1<rows.length;j++){
            String middle=rows[j].trim();
            java.util.regex.Matcher before=INDEX.matcher(rows[j-1].trim()),after=INDEX.matcher(rows[j+1].trim());
            if(!before.matches()||!after.matches()||middle.isEmpty()||!Character.isLetter(middle.charAt(0)))continue;
            int n=Integer.parseInt(before.group(1))+1;
            if(Integer.parseInt(after.group(1))==n+1)rows[j]=n+". "+middle;
        }
        return String.join("\n",rows);
    }
    static String filterHudLines(String raw) {
        if (raw == null) return "";
        StringBuilder out = new StringBuilder();
        for (String line : recoverChoices(raw).split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            if (!NUMBERED_CHOICE.matcher(trimmed).matches()) {
                if (isNoise(trimmed)) continue;
                if (isGarbageOcr(trimmed)) continue;
                if (HUD_PROMPT.matcher(trimmed).matches()) continue;
            }
            if (out.length() > 0) out.append('\n');
            out.append(trimmed);
        }
        return out.toString();
    }
}
