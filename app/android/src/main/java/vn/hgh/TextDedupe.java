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
        int allowed = Math.max(1, Math.min(3, max / 8));
        if (max - min > allowed) return false;
        return editDistanceBounded(x, y, allowed) <= allowed;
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
}
