package vn.hgh;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class CloudVoiceTest {
    @Test
    public void extractsLastAudioBlockFromInteractionsResponse() throws Exception {
        JSONObject response = new JSONObject().put("steps", new JSONArray()
                .put(new JSONObject().put("type", "model_output").put("content", new JSONArray()
                        .put(new JSONObject().put("type", "audio").put("data", "OLD"))))
                .put(new JSONObject().put("type", "model_output").put("content", new JSONArray()
                        .put(new JSONObject().put("type", "text").put("text", "ignored"))
                        .put(new JSONObject().put("type", "audio").put("data", "NEW_WAV_B64")))));
        assertEquals("NEW_WAV_B64", CloudVoice.extractAudioBase64(response));
    }

    @Test
    public void mapsEmotionsAndKeepsFallbackChainsOrdered() {
        assertTrue(CloudVoice.styleInstruction(EmotionTone.SAD).contains("sad"));
        assertTrue(CloudVoice.styleInstruction(EmotionTone.ANGRY).contains("angry"));
        assertTrue(CloudVoice.styleInstruction(EmotionTone.WHISPER).contains("whisper"));
        assertEquals("gemini-3.8-flash-tts", CloudVoice.GEMINI_TTS_MODELS[0]);
        assertEquals("gemini-3.8-flash-lite-tts", CloudVoice.GEMINI_TTS_MODELS[1]);
        assertEquals("gemini-3.1-flash-tts-preview", CloudVoice.GEMINI_TTS_MODELS[2]);
        assertEquals("gemini-2.5-flash-preview-tts", CloudVoice.GEMINI_TTS_MODELS[3]);
        assertEquals("gpt-4o-mini-tts", CloudVoice.OPENAI_TTS_MODELS[0]);
        assertEquals("tts-1", CloudVoice.OPENAI_TTS_MODELS[1]);
        assertEquals("tts-1-hd", CloudVoice.OPENAI_TTS_MODELS[2]);
    }
}
