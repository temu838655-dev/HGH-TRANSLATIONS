package vn.hgh;

import android.content.Context;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Groq LPU fast OpenAI-compatible translator using personal Groq API keys.
 * Uses active Groq 2026 production chat models with automatic model fallback and scoped cooldowns.
 */
final class CompatChat {
    static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
    static final String GROQ_MODELS_URL = "https://api.groq.com/openai/v1/models";
    static final String DEFAULT_GROQ_MODEL = "openai/gpt-oss-120b";
    static final String[] GROQ_FALLBACK_MODELS = {
        "openai/gpt-oss-120b",
        "openai/gpt-oss-20b",
        "qwen/qwen3.8-27b"
    };
    private static final Pattern THINK_BLOCK = Pattern.compile("(?is)<think>.*?</think>\\s*");

    static boolean hasGroq(Context c) {
        return GeminiKeys.groq(c).has();
    }

    static String selectedGroqModel(Context c) {
        String raw = SettingsPanel.prefs(c).getString("groqModel", "").trim();
        return raw.isEmpty() ? DEFAULT_GROQ_MODEL : raw;
    }

    static String[] groqModels(Context c) throws Exception {
        String raw = GeminiKeys.groq(c).execute(credential -> {
            HttpsURLConnection conn = (HttpsURLConnection) new URL(GROQ_MODELS_URL).openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setUseCaches(false);
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(7000);
                conn.setRequestProperty("Authorization", "Bearer " + credential);
                int code = conn.getResponseCode();
                if (code != 200) {
                    JSONObject err = new JSONObject();
                    try (InputStream e = conn.getErrorStream()) {
                        if (e != null) err = Gemini.body(e, 65536);
                    } catch (Exception ignored) {}
                    throw GeminiKeys.failure(code, conn.getHeaderField("Retry-After"), err, System.currentTimeMillis());
                }
                try (InputStream in = conn.getInputStream()) {
                    return Gemini.body(in, 262144).toString();
                }
            } finally {
                conn.disconnect();
            }
        });
        return parseModelIds(new JSONObject(raw));
    }

    static String[] parseModelIds(JSONObject response) {
        JSONArray data = response.optJSONArray("data");
        List<String> preferred = new ArrayList<>();
        List<String> others = new ArrayList<>();
        if (data != null) {
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null) continue;
                String id = item.optString("id", "").trim();
                if (!isChatModel(id)) continue;
                if (id.startsWith("openai/gpt-oss") || id.startsWith("qwen/")) preferred.add(id);
                else others.add(id);
            }
        }
        Collections.sort(preferred);
        Collections.sort(others);
        LinkedHashSet<String> merged = new LinkedHashSet<>();
        for (String m : GROQ_FALLBACK_MODELS) {
            if (preferred.contains(m)) merged.add(m);
        }
        merged.addAll(preferred);
        merged.addAll(others);
        return merged.toArray(new String[0]);
    }

    static boolean isChatModel(String id) {
        if (id == null || id.isEmpty() || id.length() > 128 || !id.matches("[a-zA-Z0-9._:/-]+")) return false;
        String lower = id.toLowerCase(Locale.ROOT);
        if (lower.contains("whisper") || lower.contains("tts") || lower.contains("orpheus")
                || lower.contains("guard") || lower.contains("safeguard") || lower.contains("playai")
                || lower.contains("embedding") || lower.contains("moderation") || lower.contains("compound")) {
            return false;
        }
        return true;
    }

    static JSONObject buildPayload(String model, String sysText, String userText) throws Exception {
        JSONArray messages = new JSONArray()
                .put(new JSONObject().put("role", "system").put("content", sysText))
                .put(new JSONObject().put("role", "user").put("content", userText));
        JSONObject payload = new JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("temperature", 0.2)
                .put("max_completion_tokens", 1024);
        String lower = model.toLowerCase(Locale.ROOT);
        if (lower.startsWith("openai/gpt-oss")) {
            payload.put("reasoning_effort", "low");
            payload.put("include_reasoning", false);
        } else if (lower.startsWith("qwen/qwen3")) {
            payload.put("reasoning_effort", "none");
        }
        return payload;
    }

    static String translateGroq(Context context, String line, String game, String style, List<String> history, String destination) throws Exception {
        String title = SettingsPanel.prefs(context).getString("title." + game, game);
        String custom = SettingsPanel.prefs(context).getString("prompt." + game, "");
        List<String> brief = history;
        JSONObject prompt = Gemini.payload(line, title, style, custom, brief, destination);
        String sysText = prompt.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text");
        String userText = prompt.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text");

        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        candidates.add(selectedGroqModel(context));
        Collections.addAll(candidates, GROQ_FALLBACK_MODELS);

        GeminiKeys keys = GeminiKeys.groq(context);
        Exception last = null;
        for (String model : candidates) {
            if (!isChatModel(model)) continue;
            byte[] body = buildPayload(model, sysText, userText).toString().getBytes(StandardCharsets.UTF_8);
            try {
                String raw = keys.executeScoped("groq:" + model, credential -> {
                    HttpsURLConnection conn = (HttpsURLConnection) new URL(GROQ_URL).openConnection();
                    try {
                        conn.setInstanceFollowRedirects(false);
                        conn.setUseCaches(false);
                        conn.setConnectTimeout(2500);
                        conn.setReadTimeout(5500);
                        conn.setDoOutput(true);
                        conn.setRequestMethod("POST");
                        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                        conn.setRequestProperty("Authorization", "Bearer " + credential);
                        OcrBudget.prepare(conn,body.length);
                        try (OutputStream out = conn.getOutputStream()) {
                            out.write(body);
                        }
                        int code = conn.getResponseCode();
                        OcrBudget.status(code);
                        if (code != 200) {
                            JSONObject error = new JSONObject();
                            try (InputStream err = conn.getErrorStream()) {
                                if (err != null) error = Gemini.body(err, 65536);
                            } catch (Exception ignored) {}
                            throw GeminiKeys.failure(code, conn.getHeaderField("Retry-After"), error, System.currentTimeMillis());
                        }
                        try (InputStream in = conn.getInputStream()) {
                            return Gemini.body(in, 65536).toString();
                        }
                    } finally {
                        conn.disconnect();
                    }
                });
                return parseContent(new JSONObject(raw));
            } catch (GeminiKeys.Refusal limit) {
                last = limit;
                if (limit.until == Long.MAX_VALUE) throw limit;
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("Groq không khả dụng");
    }

    static String parseContent(JSONObject response) throws Exception {
        JSONArray choices = response.getJSONArray("choices");
        String content = choices.getJSONObject(0).getJSONObject("message").optString("content", "");
        content = THINK_BLOCK.matcher(content).replaceAll("").trim();
        if (content.isEmpty() || content.length() > 4096) throw new IOException("Empty AI response");
        return content;
    }
}
