package vn.hgh;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class TextDedupeTest {
    @Test
    public void suppressesMinorOcrJitter() {
        assertTrue(TextDedupe.sameSubtitle("Hello, world!", "Hello world"));
        assertTrue(TextDedupe.sameSubtitle("I am ready to fight!", "I am ready to fight|"));
        assertTrue(TextDedupe.sameSubtitle("We need to leave now.", "We need t0 leave now"));
        assertTrue(TextDedupe.sameSubtitle("こんにちは！", "こんにちは"));
    }

    @Test
    public void keepsDistinctSubtitlesSeparate() {
        assertFalse(TextDedupe.sameSubtitle("Run!", "Stop!"));
        assertFalse(TextDedupe.sameSubtitle("Go left now", "Go right now"));
        assertFalse(TextDedupe.sameSubtitle("Yes", "No"));
        assertFalse(TextDedupe.sameSubtitle("Chapter 1", "Chapter 2"));
        assertFalse(TextDedupe.sameSubtitle("Where is the key?", "I found the map!"));
    }

    @Test
    public void classifiesGemini429Causes() throws Exception {
        JSONObject rpd = new JSONObject().put("error", new JSONObject()
                .put("details", new JSONArray().put(new JSONObject()
                        .put("violations", new JSONArray().put(new JSONObject()
                                .put("quotaId", "GenerateRequestsPerDayPerProjectPerModel-FreeTier"))))));
        GeminiKeys.Refusal r1 = (GeminiKeys.Refusal) GeminiKeys.failure(429, "60", rpd, 1000L);
        assertTrue(GeminiKeys.shortError(r1).contains("RPD"));

        JSONObject tpm = new JSONObject().put("error", new JSONObject()
                .put("details", new JSONArray().put(new JSONObject()
                        .put("violations", new JSONArray().put(new JSONObject()
                                .put("quotaMetric", "generativelanguage.googleapis.com/generate_content_free_tier_input_token_count"))))));
        GeminiKeys.Refusal r2 = (GeminiKeys.Refusal) GeminiKeys.failure(429, "15", tpm, 1000L);
        assertTrue(GeminiKeys.shortError(r2).contains("TPM"));

        JSONObject rpm = new JSONObject().put("error", new JSONObject()
                .put("message", "Quota exceeded for requests per minute"));
        GeminiKeys.Refusal r3 = (GeminiKeys.Refusal) GeminiKeys.failure(429, "10", rpm, 1000L);
        assertTrue(GeminiKeys.shortError(r3).contains("RPM"));
    }

    @Test
    public void filtersHudJunkAndKeepsChoices() {
        String raw = "[X]\n△\nOpen\nHold to skip\n////a////\nHP 120/150\n1. Help the villager\n2. Leave quietly\n12.5s\nL1 + R1\nx3\n12:34";
        String cleaned = TextDedupe.filterHudLines(raw);
        assertTrue(TextDedupe.hasNumberedChoices(cleaned));
        assertTrue(cleaned.contains("1. Help the villager"));
        assertTrue(cleaned.contains("2. Leave quietly"));
        assertFalse(cleaned.contains("HP 120"));
        assertFalse(cleaned.contains("12.5s"));
        assertFalse(cleaned.contains("L1 + R1"));
        assertFalse(cleaned.contains("Open"));
        assertFalse(cleaned.contains("Hold to skip"));
        assertFalse(cleaned.contains("////a////"));
        assertFalse(cleaned.contains("12:34"));
    }
}
