package vn.hgh;

import android.content.Context;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * OpenAI Chat Completions compatible translator for personal DeepSeek and OpenRouter API keys.
 */
final class CompatChat {
    static final String DEEPSEEK_URL = "https://api.deepseek.com/chat/completions";
    static final String DEEPSEEK_MODEL = "deepseek-chat";
    static final String OPENROUTER_URL = "https://openrouter.ai/api/v1/chat/completions";
    static final String OPENROUTER_MODEL = "openai/gpt-4.1-mini";

    static boolean hasDeepSeek(Context c) {
        return GeminiKeys.deepSeek(c).has();
    }

    static boolean hasOpenRouter(Context c) {
        return GeminiKeys.openRouter(c).has();
    }

    static String translateDeepSeek(Context context, String line, String game, String style, List<String> history, String destination) throws Exception {
        return call(GeminiKeys.deepSeek(context), DEEPSEEK_URL, DEEPSEEK_MODEL, context, line, game, style, history, destination);
    }

    static String translateOpenRouter(Context context, String line, String game, String style, List<String> history, String destination) throws Exception {
        return call(GeminiKeys.openRouter(context), OPENROUTER_URL, OPENROUTER_MODEL, context, line, game, style, history, destination);
    }

    private static String call(GeminiKeys keys, String endpoint, String model, Context context, String line, String game, String style, List<String> history, String destination) throws Exception {
        String title = SettingsPanel.prefs(context).getString("title." + game, game);
        String custom = SettingsPanel.prefs(context).getString("prompt." + game, "");
        List<String> brief = history != null && history.size() > 2 ? history.subList(history.size() - 2, history.size()) : history;
        JSONObject prompt = Gemini.payload(line, title, style, custom, brief, destination);
        String sysText = prompt.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text");
        String userText = prompt.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text");

        JSONArray messages = new JSONArray()
                .put(new JSONObject().put("role", "system").put("content", sysText))
                .put(new JSONObject().put("role", "user").put("content", userText));
        JSONObject payload = new JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("temperature", 0.2)
                .put("max_tokens", 1024);
        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);

        String raw = keys.execute(credential -> {
            HttpsURLConnection conn = (HttpsURLConnection) new URL(endpoint).openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setUseCaches(false);
                conn.setConnectTimeout(2500);
                conn.setReadTimeout(5500);
                conn.setDoOutput(true);
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setRequestProperty("Authorization", "Bearer " + credential);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body);
                }
                int code = conn.getResponseCode();
                if (code != 200) {
                    JSONObject error = new JSONObject();
                    try (InputStream err = conn.getErrorStream()) {
                        if (err != null) error = Gemini.body(err, 65536);
                    } catch (Exception ignored) {
                    }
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
    }

    static String parseContent(JSONObject response) throws Exception {
        JSONArray choices = response.getJSONArray("choices");
        String content = choices.getJSONObject(0).getJSONObject("message").optString("content", "").trim();
        if (content.isEmpty() || content.length() > 4096) throw new java.io.IOException("Empty AI response");
        return content;
    }
}
