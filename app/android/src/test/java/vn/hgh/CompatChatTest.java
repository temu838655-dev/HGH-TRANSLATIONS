package vn.hgh;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompatChatTest {
    @Test public void filtersNonChatGroqModelsAndPrioritizesActiveProductionModels() throws Exception {
        JSONObject resp = new JSONObject().put("data", new JSONArray()
                .put(new JSONObject().put("id", "whisper-large-v3-turbo"))
                .put(new JSONObject().put("id", "canopylabs/orpheus-v1-english"))
                .put(new JSONObject().put("id", "openai/gpt-oss-safeguard-20b"))
                .put(new JSONObject().put("id", "groq/compound"))
                .put(new JSONObject().put("id", "qwen/qwen3.8-27b"))
                .put(new JSONObject().put("id", "openai/gpt-oss-20b"))
                .put(new JSONObject().put("id", "openai/gpt-oss-120b")));
        String[] models = CompatChat.parseModelIds(resp);
        assertArrayEquals(new String[]{"openai/gpt-oss-120b", "openai/gpt-oss-20b", "qwen/qwen3.8-27b"}, models);
    }

    @Test public void buildsModelSpecificGroqReasoningPayloads() throws Exception {
        JSONObject gptOss = CompatChat.buildPayload("openai/gpt-oss-120b", "sys", "usr");
        assertEquals("low", gptOss.getString("reasoning_effort"));
        assertFalse(gptOss.getBoolean("include_reasoning"));
        assertEquals(1024, gptOss.getInt("max_completion_tokens"));

        JSONObject qwen = CompatChat.buildPayload("qwen/qwen3.8-27b", "sys", "usr");
        assertEquals("none", qwen.getString("reasoning_effort"));
        assertFalse(qwen.has("include_reasoning"));

        JSONObject other = CompatChat.buildPayload("custom/chat-model", "sys", "usr");
        assertFalse(other.has("reasoning_effort"));
    }

    @Test public void stripsThinkBlocksFromGroqResponses() throws Exception {
        JSONObject resp = new JSONObject().put("choices", new JSONArray()
                .put(new JSONObject().put("message", new JSONObject()
                        .put("content", "<think>translate fast</think>\nLucia: Đi thôi!"))));
        assertEquals("Lucia: Đi thôi!", CompatChat.parseContent(resp));
    }

    @Test public void assignsGenderAwareCharacterVoicesAutomatically() {
        assertTrue(CharacterSpeech.isFemaleVoiceName(CharacterSpeech.autoVoiceForCharacter("Lucia", 0)));
        assertTrue(CharacterSpeech.isFemaleVoiceName(CharacterSpeech.autoVoiceForCharacter("Melina", 1)));
        assertTrue(CharacterSpeech.isFemaleVoiceName(CharacterSpeech.autoVoiceForCharacter("Ellie", 2)));
        assertFalse(CharacterSpeech.isFemaleVoiceName(CharacterSpeech.autoVoiceForCharacter("Jason", 0)));
        assertFalse(CharacterSpeech.isFemaleVoiceName(CharacterSpeech.autoVoiceForCharacter("Kratos", 1)));
        assertFalse(CharacterSpeech.isFemaleVoiceName(CharacterSpeech.autoVoiceForCharacter("Arthur Morgan", 2)));
    }
}
