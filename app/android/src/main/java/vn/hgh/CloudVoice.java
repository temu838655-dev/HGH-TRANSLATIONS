package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Unified Cloud AI TTS sharing one Vietnamese character voice list across Gemini and OpenAI.
 * Automatically falls back across TTS model tiers on 429/404 and across providers when both keys exist.
 */
final class CloudVoice {
    static final String[] NAMES = {
        "Nam · Đức",
        "Nam · Minh",
        "Nam · Hoàng",
        "Nữ · Mai",
        "Nữ · Linh",
        "Nữ · Trang"
    };
    private static final String[] GEMINI_VOICES = {"Charon", "Puck", "Orus", "Kore", "Aoede", "Leda"};
    private static final String[] OPENAI_VOICES = {"onyx", "echo", "ash", "coral", "nova", "shimmer"};

    // Verified active official Gemini TTS models (fallback order).
    static final String[] GEMINI_TTS_MODELS = {
        "gemini-3.8-flash-tts",
        "gemini-3.8-flash-lite-tts"
    };
    // Verified official OpenAI TTS models (fallback order).
    static final String[] OPENAI_TTS_MODELS = {
        "gpt-4o-mini-tts",
        "tts-1",
        "tts-1-hd"
    };

    private static final String GEMINI_INTERACTIONS_API = "https://generativelanguage.googleapis.com/v1beta/interactions";
    private static final String OPENAI_SPEECH_API = "https://api.openai.com/v1/audio/speech";
    private static final ConcurrentHashMap<String, Long> MODEL_COOLDOWN = new ConcurrentHashMap<>();

    static int selectedIndex(Context context) {
        int idx = SettingsPanel.prefs(context).getInt("cloudVoiceIdx", 0);
        return Math.max(0, Math.min(NAMES.length - 1, idx));
    }

    static String selectedName(Context context) {
        return NAMES[selectedIndex(context)];
    }

    static String languageName(Context context) {
        String dest = SettingsPanel.destination(SettingsPanel.prefs(context));
        if (dest == null) return "Vietnamese";
        if (dest.contains("Nhật")) return "Japanese";
        if (dest.contains("Hàn")) return "Korean";
        if (dest.contains("Trung")) return "Chinese";
        if (dest.contains("Ả Rập")) return "Arabic";
        if (dest.contains("Thái")) return "Thai";
        if (dest.contains("Indonesia")) return "Indonesian";
        if (dest.contains("Hindi")) return "Hindi";
        return "Vietnamese";
    }

    static String styleInstruction(EmotionTone tone) {
        return styleInstruction(tone, "Vietnamese");
    }

    static String styleInstruction(EmotionTone tone, String language) {
        String lang = (language == null || language.isEmpty()) ? "Vietnamese" : language;
        if (tone == null || tone == EmotionTone.NEUTRAL) return "natural, clear " + lang + " dialogue";
        switch (tone.code) {
            case "happy": return "cheerful, warm, and lively " + lang + " dialogue";
            case "sad": return "sad, soft, and gentle " + lang + " dialogue";
            case "angry": return "angry, tense, and sharp " + lang + " dialogue";
            case "fear": return "anxious, trembling, and scared " + lang + " dialogue";
            case "surprise": return "surprised and astonished " + lang + " dialogue";
            case "whisper": return "whispering quietly and cautiously in " + lang;
            case "shout": return "shouting loudly and urgently in " + lang;
            default: return "natural, expressive " + lang + " dialogue";
        }
    }

    private static String activeProviderLabel(Context context) {
        SharedPreferences prefs = SettingsPanel.prefs(context);
        boolean preferOpenAI = prefs.getBoolean("openAI", false);
        boolean hasGemini = Gemini.has(context);
        boolean hasOpenAI = OpenAI.has(context);
        boolean hasEleven = GeminiKeys.elevenLabs(context).has();
        if (preferOpenAI && hasOpenAI) return "OpenAI gpt-4o-mini-tts";
        if (hasGemini) return "Gemini 3.8 Flash TTS";
        if (hasOpenAI) return "OpenAI gpt-4o-mini-tts";
        if (hasEleven) return "ElevenLabs";
        return "";
    }

    static String summary(Context context) {
        String provider = activeProviderLabel(context);
        if (provider.isEmpty()) return "Giọng AI: chưa lưu khóa Gemini, OpenAI hoặc ElevenLabs";
        return "Giọng AI: " + selectedName(context) + " · tự dùng " + provider;
    }

    static int resolveVoiceIndex(Context context, String text, String original) {
        String name = CharacterSpeech.speaker(original == null ? "" : original);
        if (name.isEmpty()) name = CharacterSpeech.speaker(text == null ? "" : text);
        if (name.isEmpty()) return selectedIndex(context);
        String assigned = CharacterSpeech.lookupCastVoice(context, text, original);
        if (!assigned.isEmpty()) {
            boolean female = CharacterSpeech.isFemaleVoiceName(assigned);
            int slot = Math.floorMod(assigned.toLowerCase(java.util.Locale.ROOT).hashCode(), 3);
            return female ? (3 + slot) : slot;
        }
        int hash = name.trim().toLowerCase(java.util.Locale.ROOT).hashCode();
        if (CharacterSpeech.isLikelyFemaleName(name)) return 3 + Math.floorMod(hash, 3);
        return Math.floorMod(hash, 3);
    }

    /** Tracks whether the last synthesized clip already has speed applied server-side (OpenAI/ElevenLabs). */
    static volatile boolean lastSpeedBakedIn;

    /** Synthesizes WAV/MP3 audio using configured Gemini/OpenAI/ElevenLabs keys with model & provider fallback, or null on failure. */
    static byte[] synthesize(Context context, String text, String original) {
        return synthesize(context, text, original, 1f);
    }

    static byte[] synthesize(Context context, String text, String original, float speed) {
        lastSpeedBakedIn = false;
        if (text == null) return null;
        String clean = CharacterSpeech.words(text);
        if (clean.isEmpty() || clean.length() > 1000) return null;

        SharedPreferences prefs = SettingsPanel.prefs(context);
        boolean preferOpenAI = prefs.getBoolean("openAI", false);
        boolean hasGemini = Gemini.has(context);
        boolean hasOpenAI = OpenAI.has(context);
        boolean hasEleven = GeminiKeys.elevenLabs(context).has();
        if (!hasGemini && !hasOpenAI && !hasEleven) return null;

        boolean autoEmotion = prefs.getBoolean("emotion", true);
        EmotionTone tone = autoEmotion ? EmotionTone.detect(text, original) : EmotionTone.NEUTRAL;
        String style = styleInstruction(tone, languageName(context));
        int idx = resolveVoiceIndex(context, text, original);
        float clampedSpeed = EmotionTone.clamp(speed, 0.7f, 1.5f);
        long deadline = android.os.SystemClock.elapsedRealtime() + 5500L;

        if (preferOpenAI && hasOpenAI) {
            byte[] wav = tryOpenAI(context, clean, OPENAI_VOICES[idx], style, clampedSpeed, deadline);
            if (wav != null) { lastSpeedBakedIn = true; return wav; }
            if (hasGemini && android.os.SystemClock.elapsedRealtime() < deadline) {
                wav = tryGemini(context, clean, GEMINI_VOICES[idx], style, deadline);
                if (wav != null) { lastSpeedBakedIn = false; return wav; }
            }
            if (hasEleven && android.os.SystemClock.elapsedRealtime() < deadline) {
                wav = tryElevenLabs(context, clean, ELEVEN_VOICES[idx], clampedSpeed);
                if (wav != null) { lastSpeedBakedIn = true; return wav; }
            }
            return null;
        }
        if (hasGemini) {
            byte[] wav = tryGemini(context, clean, GEMINI_VOICES[idx], style, deadline);
            if (wav != null) { lastSpeedBakedIn = false; return wav; }
        }
        if (hasOpenAI && android.os.SystemClock.elapsedRealtime() < deadline) {
            byte[] wav = tryOpenAI(context, clean, OPENAI_VOICES[idx], style, clampedSpeed, deadline);
            if (wav != null) { lastSpeedBakedIn = true; return wav; }
        }
        if (hasEleven && android.os.SystemClock.elapsedRealtime() < deadline) {
            byte[] wav = tryElevenLabs(context, clean, ELEVEN_VOICES[idx], clampedSpeed);
            if (wav != null) { lastSpeedBakedIn = true; return wav; }
        }
        return null;
    }

    private static final String[] ELEVEN_VOICES = {
        "TxGEqnHWrfWFTfGW9XjX", // Nam · Đức (Josh)
        "pNInz6obpgDQGcFmaJgB", // Nam · Minh (Adam)
        "ErXwobaYiN019PkySvjV", // Nam · Hoàng (Antoni)
        "21m00Tcm4TlvDq8ikWAM", // Nữ · Mai (Rachel)
        "EXAVITQu4vr4xnSDxMaL", // Nữ · Linh (Bella)
        "MF3mGyEYCl7XYWbV9V6O"  // Nữ · Trang (Elli)
    };
    private static final String[] ELEVEN_MODELS = {"eleven_flash_v2_5", "eleven_multilingual_v2"};

    private static byte[] tryGemini(Context context, String text, String voice, String style, long deadline) {
        long now = System.currentTimeMillis();
        for (String model : GEMINI_TTS_MODELS) {
            if (android.os.SystemClock.elapsedRealtime() >= deadline) break;
            Long cool = MODEL_COOLDOWN.get("g:" + model);
            if (cool != null && cool > now) continue;
            try {
                String b64 = GeminiKeys.get(context).executeScoped("tts:" + model,
                        key -> sendGemini(model, key, text, voice, style));
                if (b64 != null && !b64.isEmpty()) {
                    byte[] wav = Base64.decode(b64, Base64.DEFAULT);
                    if (isWav(wav)) {
                        MODEL_COOLDOWN.remove("g:" + model);
                        return wav;
                    }
                }
            } catch (GeminiKeys.Refusal refusal) {
                long until = refusal.until == Long.MAX_VALUE ? now + 300_000L : refusal.until;
                MODEL_COOLDOWN.put("g:" + model, until);
            } catch (IOException ex) {
                String msg = ex.getMessage() == null ? "" : ex.getMessage();
                if (msg.contains("HTTP 404") || msg.contains("HTTP 400")) {
                    MODEL_COOLDOWN.put("g:" + model, now + 300_000L);
                } else {
                    break;
                }
            } catch (Exception ignored) {
                break;
            }
        }
        return null;
    }

    private static String sendGemini(String model, String key, String text, String voice, String style) throws Exception {
        JSONObject annotation = new JSONObject()
                .put("type", "speech_metadata")
                .put("style", style);
        JSONObject contentItem = new JSONObject()
                .put("type", "text")
                .put("text", text)
                .put("annotations", new JSONArray().put(annotation));
        JSONObject inputItem = new JSONObject()
                .put("type", "user_input")
                .put("content", new JSONArray().put(contentItem));
        JSONObject payload = new JSONObject()
                .put("model", model)
                .put("store", false)
                .put("input", new JSONArray().put(inputItem))
                .put("response_format", new JSONObject().put("type", "audio"))
                .put("generation_config", new JSONObject()
                        .put("speech_config", new JSONArray().put(new JSONObject().put("voice", voice))));

        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
        HttpsURLConnection conn = (HttpsURLConnection) new URL(GEMINI_INTERACTIONS_API).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(2000);
            conn.setReadTimeout(4500);
            conn.setDoOutput(true);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Api-Revision", "2026-05-20");
            conn.setRequestProperty("x-goog-api-key", key);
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
            JSONObject resp;
            try (InputStream in = conn.getInputStream()) {
                resp = Gemini.body(in, 6_000_000);
            }
            return extractAudioBase64(resp);
        } finally {
            conn.disconnect();
        }
    }

    static String extractAudioBase64(JSONObject response) {
        if (response == null) return null;
        JSONArray steps = response.optJSONArray("steps");
        String last = null;
        if (steps != null) {
            for (int i = 0; i < steps.length(); i++) {
                JSONObject step = steps.optJSONObject(i);
                if (step == null || !"model_output".equals(step.optString("type"))) continue;
                JSONArray content = step.optJSONArray("content");
                if (content == null) continue;
                for (int j = 0; j < content.length(); j++) {
                    JSONObject item = content.optJSONObject(j);
                    if (item != null && "audio".equals(item.optString("type"))) {
                        String data = item.optString("data", "");
                        if (!data.isEmpty()) last = data;
                    }
                }
            }
        }
        return last;
    }

    private static byte[] tryOpenAI(Context context, String text, String voice, String style, float speed, long deadline) {
        long now = System.currentTimeMillis();
        for (String model : OPENAI_TTS_MODELS) {
            if (android.os.SystemClock.elapsedRealtime() >= deadline) break;
            Long cool = MODEL_COOLDOWN.get("o:" + model);
            if (cool != null && cool > now) continue;
            try {
                String b64 = GeminiKeys.openAI(context).executeScoped("tts:" + model, key -> {
                    byte[] wav = sendOpenAI(model, key, text, voice, style, speed);
                    return Base64.encodeToString(wav, Base64.NO_WRAP);
                });
                if (b64 != null && !b64.isEmpty()) {
                    byte[] wav = Base64.decode(b64, Base64.DEFAULT);
                    if (isWav(wav)) {
                        MODEL_COOLDOWN.remove("o:" + model);
                        return wav;
                    }
                }
            } catch (GeminiKeys.Refusal refusal) {
                long until = refusal.until == Long.MAX_VALUE ? now + 300_000L : refusal.until;
                MODEL_COOLDOWN.put("o:" + model, until);
            } catch (IOException ex) {
                String msg = ex.getMessage() == null ? "" : ex.getMessage();
                if (msg.contains("HTTP 404") || msg.contains("HTTP 400")) {
                    MODEL_COOLDOWN.put("o:" + model, now + 300_000L);
                } else {
                    break;
                }
            } catch (Exception ignored) {
                break;
            }
        }
        return null;
    }

    private static byte[] sendOpenAI(String model, String key, String text, String voice, String style, float speed) throws Exception {
        JSONObject payload = new JSONObject()
                .put("model", model)
                .put("voice", voice)
                .put("input", text)
                .put("speed", Math.max(0.25, Math.min(4.0, speed)))
                .put("response_format", "wav");
        if ("gpt-4o-mini-tts".equals(model) && style != null && !style.isEmpty()) {
            payload.put("instructions", style);
        }
        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
        HttpsURLConnection conn = (HttpsURLConnection) new URL(OPENAI_SPEECH_API).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(7000);
            conn.setDoOutput(true);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Authorization", "Bearer " + key);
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
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (out.size() + n > 4_000_000) throw new IOException("Audio too large");
                    out.write(buf, 0, n);
                }
            }
            byte[] wav = out.toByteArray();
            if (!isWav(wav)) throw new IOException("Invalid WAV");
            return wav;
        } finally {
            conn.disconnect();
        }
    }

    private static byte[] tryElevenLabs(Context context, String text, String voiceId, float speed) {
        long now = System.currentTimeMillis();
        for (String model : ELEVEN_MODELS) {
            Long cool = MODEL_COOLDOWN.get("e:" + model);
            if (cool != null && cool > now) continue;
            try {
                String b64 = GeminiKeys.elevenLabs(context).execute(key -> {
                    byte[] audio = sendElevenLabs(model, key, text, voiceId, speed);
                    return Base64.encodeToString(audio, Base64.NO_WRAP);
                });
                if (b64 != null && !b64.isEmpty()) {
                    byte[] audio = Base64.decode(b64, Base64.DEFAULT);
                    if (isAudio(audio)) {
                        MODEL_COOLDOWN.remove("e:" + model);
                        return audio;
                    }
                }
            } catch (GeminiKeys.Refusal refusal) {
                long until = refusal.until == Long.MAX_VALUE ? now + 300_000L : refusal.until;
                MODEL_COOLDOWN.put("e:" + model, until);
            } catch (IOException ex) {
                String msg = ex.getMessage() == null ? "" : ex.getMessage();
                if (msg.contains("HTTP 404") || msg.contains("HTTP 400")) {
                    MODEL_COOLDOWN.put("e:" + model, now + 300_000L);
                }
            } catch (Exception ignored) {
                break;
            }
        }
        return null;
    }

    private static byte[] sendElevenLabs(String model, String key, String text, String voiceId, float speed) throws Exception {
        JSONObject settings = new JSONObject()
                .put("stability", 0.5)
                .put("similarity_boost", 0.75)
                .put("speed", Math.max(0.7, Math.min(1.2, speed)));
        JSONObject payload = new JSONObject()
                .put("text", text)
                .put("model_id", model)
                .put("voice_settings", settings);
        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
        String endpoint = "https://api.elevenlabs.io/v1/text-to-speech/" + voiceId + "?output_format=mp3_44100_128";
        HttpsURLConnection conn = (HttpsURLConnection) new URL(endpoint).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(7000);
            conn.setDoOutput(true);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "audio/mpeg");
            conn.setRequestProperty("xi-api-key", key);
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
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (out.size() + n > 4_000_000) throw new IOException("Audio too large");
                    out.write(buf, 0, n);
                }
            }
            byte[] audio = out.toByteArray();
            if (!isAudio(audio)) throw new IOException("Invalid audio");
            return audio;
        } finally {
            conn.disconnect();
        }
    }

    private static boolean isWav(byte[] wav) {
        return wav != null && wav.length >= 44
                && "RIFF".equals(new String(wav, 0, 4, StandardCharsets.US_ASCII))
                && "WAVE".equals(new String(wav, 8, 4, StandardCharsets.US_ASCII));
    }

    private static boolean isAudio(byte[] data) {
        if (isWav(data)) return true;
        if (data == null || data.length < 128) return false;
        // MP3 with ID3 header or raw MPEG frame sync
        return (data[0] == 'I' && data[1] == 'D' && data[2] == '3')
                || ((data[0] & 0xFF) == 0xFF && (data[1] & 0xE0) == 0xE0);
    }
}
