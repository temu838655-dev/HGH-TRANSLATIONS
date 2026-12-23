package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONObject;

/**
 * Persistent translation cache shared across sessions.
 * Keys use normalized subtitle text so minor OCR punctuation/whitespace jitter reuses cached translations.
 */
final class TranslationCache {
    private static final String PREF = "hgh.translation.cache.v1";
    private static final String KEY_DATA = "entries";
    private static final int MAX_ENTRIES = 300;
    private static final LinkedHashMap<String, String> MEMORY = new LinkedHashMap<>(128, 0.75f, true);
    private static boolean loaded;

    private static String makeKey(String scope, String destination, String style, String line) {
        String norm = TextDedupe.normalize(line);
        if (norm.isEmpty()) return "";
        return (scope == null ? "" : scope)
                + "|" + (destination == null ? "" : destination)
                + "|" + (style == null ? "" : style)
                + "|" + norm;
    }

    private static synchronized void ensureLoaded(Context context) {
        if (loaded || context == null) return;
        loaded = true;
        try {
            SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
            String raw = prefs.getString(KEY_DATA, "");
            if (raw.isEmpty()) return;
            JSONObject obj = new JSONObject(raw);
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                String v = obj.optString(k, "");
                if (!k.isEmpty() && !v.isEmpty()) MEMORY.put(k, v);
            }
            trim();
        } catch (Exception ignored) {
        }
    }

    private static void trim() {
        while (MEMORY.size() > MAX_ENTRIES) {
            Iterator<Map.Entry<String, String>> it = MEMORY.entrySet().iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
    }

    static synchronized String get(Context context, String scope, String destination, String style, String line) {
        String key = makeKey(scope, destination, style, line);
        if (key.isEmpty()) return null;
        ensureLoaded(context);
        return MEMORY.get(key);
    }

    static synchronized void put(Context context, String scope, String destination, String style, String line, String translation) {
        if (translation == null || translation.trim().isEmpty()) return;
        String key = makeKey(scope, destination, style, line);
        if (key.isEmpty()) return;
        ensureLoaded(context);
        MEMORY.put(key, translation);
        trim();
        if (context == null) return;
        try {
            JSONObject obj = new JSONObject();
            for (Map.Entry<String, String> entry : MEMORY.entrySet()) {
                obj.put(entry.getKey(), entry.getValue());
            }
            context.getApplicationContext()
                    .getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_DATA, obj.toString())
                    .apply();
        } catch (Exception ignored) {
        }
    }
}
