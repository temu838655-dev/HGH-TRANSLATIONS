package vn.hgh;

import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class GameDatabaseTest {
    @Test public void exactAndPriorityOrder() {
        GameDatabase.Matcher m = new GameDatabase.Matcher();
        m.add("Continue", "Tiếp tục (chung)", 3);
        m.add("Continue", "Chơi tiếp (game)", 1);
        GameDatabase.LookupResult hit1 = m.resolve("Continue");
        assertTrue(hit1.fullHit);
        assertEquals("Chơi tiếp (game)", hit1.text);
        assertEquals("bundled", hit1.sourceLayer);

        // User-imported pack overrides bundled layer
        m.add("Continue", "Tiếp tục hành trình (Việt hóa)", 0);
        GameDatabase.LookupResult hit2 = m.resolve("continue.");
        assertTrue(hit2.fullHit);
        assertEquals("Tiếp tục hành trình (Việt hóa)", hit2.text);
        assertEquals("imported", hit2.sourceLayer);
    }

    @Test public void fuzzyOcrTypoToleranceAndGuards() {
        GameDatabase.Matcher m = new GameDatabase.Matcher();
        m.add("Press X to Continue", "Nhấn X để tiếp tục", 1);
        m.add("Equipment", "Trang bị", 1);
        m.add("Level 2", "Cấp 2", 1);
        m.add("On", "Bật", 1);
        m.add("No", "Không", 1);

        // 1-char OCR typo on sentence & word
        GameDatabase.LookupResult typoSentence = m.resolve("Press X to Continve");
        assertTrue(typoSentence.fullHit);
        assertEquals("Nhấn X để tiếp tục", typoSentence.text);

        GameDatabase.LookupResult typoWord = m.resolve("Equiprnent");
        assertTrue(typoWord.fullHit);
        assertEquals("Trang bị", typoWord.text);

        // Digits must match identically
        GameDatabase.LookupResult wrongDigit = m.resolve("Level 3");
        assertFalse(wrongDigit.fullHit);

        // Short tokens (<= 4 chars) require exact match
        GameDatabase.LookupResult shortMiss = m.resolve("Ox");
        assertFalse(shortMiss.fullHit);
    }

    @Test public void speakerPrefixAndNumberedChoices() {
        GameDatabase.Matcher m = new GameDatabase.Matcher();
        m.add("Boy!", "Con trai!", 1);
        m.add("Jump now!", "Nhảy ngay đi!", 1);
        m.add("Yes", "Có", 3);
        m.add("No", "Không", 3);

        GameDatabase.LookupResult spk1 = m.resolve("Kratos: Boy!");
        assertTrue(spk1.fullHit);
        assertEquals("Kratos: Con trai!", spk1.text);

        GameDatabase.LookupResult spk2 = m.resolve("Cody — Jump now!");
        assertTrue(spk2.fullHit);
        assertEquals("Cody — Nhảy ngay đi!", spk2.text);

        GameDatabase.LookupResult numbered = m.resolve("1. Yes\n2. No");
        assertTrue(numbered.fullHit);
        assertEquals("1. Có\n2. Không", numbered.text);
    }

    @Test public void fullAndPartialMenuMatchingSavesTokens() {
        GameDatabase.Matcher m = new GameDatabase.Matcher();
        m.add("Continue", "Tiếp tục", 3);
        m.add("New Game", "Trò chơi mới", 3);
        m.add("Settings", "Cài đặt", 3);

        // All lines known -> 0 AI calls
        GameDatabase.LookupResult all = m.resolve("Continue\nNew Game\nSettings");
        assertTrue(all.fullHit);
        assertEquals("Tiếp tục\nTrò chơi mới\nCài đặt", all.text);

        // Mixed menu -> only unknown line sent to AI
        GameDatabase.LookupResult partial = m.resolve("Continue\nValkyrie Secret Trial\nSettings");
        assertFalse(partial.fullHit);
        assertTrue(partial.partialHit);
        assertEquals("Valkyrie Secret Trial", partial.missingTextForAi());
        assertEquals("Tiếp tục\nThử thách bí mật Valkyrie\nCài đặt", partial.mergeAiLines("Thử thách bí mật Valkyrie"));

        // Wrapped prose sentence ending in continuation word must NOT partially split
        GameDatabase.LookupResult wrappedProse = m.resolve("We need to go to\nSettings");
        assertFalse(wrappedProse.fullHit);
        assertFalse(wrappedProse.partialHit);
    }

    @Test public void parsersHandleJsonCsvPoTxtAndMissingSource() {
        // JSON array with some entries missing English source (matching user note)
        String jsonArr = "["
                + "{\"id\":\"1\",\"source\":\"The Shed\",\"vi\":\"Nhà kho\"},"
                + "{\"id\":\"2\",\"en\":\"Book of Love\",\"target\":\"Cuốn sách Tình yêu\"},"
                + "{\"id\":\"3\",\"vi\":\"Dòng này chưa có tiếng Anh\"}"
                + "]";
        GameDatabase.ParseResult r1 = GameDatabase.parseDataset(jsonArr, "localization_vi.json");
        assertEquals("json", r1.format);
        assertEquals(2, r1.entries.size());
        assertEquals(1, r1.skippedNoSource);
        assertEquals("Nhà kho", r1.entries.get("The Shed"));
        assertEquals("Cuốn sách Tình yêu", r1.entries.get("Book of Love"));

        // CSV with header and quoted commas
        String csv = "source,vi\n\"Wait, hold on!\",\"Khoan đã, đợi chút!\"\nNew Game,Trò chơi mới\n";
        GameDatabase.ParseResult r2 = GameDatabase.parseDataset(csv, "pack.csv");
        assertEquals("csv", r2.format);
        assertEquals(2, r2.entries.size());
        assertEquals("Khoan đã, đợi chút!", r2.entries.get("Wait, hold on!"));

        // Gettext .po
        String po = "# sample\nmsgid \"Press Start\"\nmsgstr \"Nhấn Start\"\n\nmsgid \"Load\"\n\" Game\"\nmsgstr \"Tải bản lưu\"\n";
        GameDatabase.ParseResult r3 = GameDatabase.parseDataset(po, "vi.po");
        assertEquals("po", r3.format);
        assertEquals("Nhấn Start", r3.entries.get("Press Start"));
        assertEquals("Tải bản lưu", r3.entries.get("Load Game"));

        // Pipe / Equals .txt
        String txt = "Continue | Tiếp tục\nQuit = Thoát\n";
        GameDatabase.ParseResult r4 = GameDatabase.parseDataset(txt, "glossary.txt");
        assertEquals("Tiếp tục", r4.entries.get("Continue"));
        assertEquals("Thoát", r4.entries.get("Quit"));
    }

    @Test public void slugifyAndManifestUpdatePreserveExistingGames() throws Exception {
        assertEquals("god_of_war_ragnarok", GameDatabase.slugifyTitle("God of War Ragnarök", "gow-ragnarok"));
        assertEquals("it_takes_two", GameDatabase.slugifyTitle("It Takes Two", "ps5-090ee581947486af"));

        String initial = "{\"version\":1,\"datasetVersion\":1,\"common\":\"common/localization_vi.json\",\"games\":[{\"slug\":\"it_takes_two\",\"title\":\"It Takes Two\",\"ids\":[\"ps5-090ee581947486af\"],\"aliases\":[\"it takes two\"],\"file\":\"it_takes_two/localization_vi.json\",\"count\":90,\"datasetVersion\":1}]}";
        String updated = GameDatabase.updateManifestJson(initial, "it_takes_two", "ps4-090ee581947486af", "It Takes Two", 8491);
        JSONObject m1 = new JSONObject(updated);
        assertEquals(2, m1.getInt("datasetVersion"));
        JSONArray g1 = m1.getJSONArray("games");
        assertEquals(1, g1.length());
        assertEquals(8491, g1.getJSONObject(0).getInt("count"));
        assertEquals(2, g1.getJSONObject(0).getJSONArray("ids").length());

        String added = GameDatabase.updateManifestJson(updated, "sekiro", "ps4-9d42df7f95d25782", "Sekiro: Shadows Die Twice", 500);
        JSONObject m2 = new JSONObject(added);
        assertEquals(2, m2.getJSONArray("games").length());

        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("Death", "Tử");
        String payload = GameDatabase.buildLocalizationPayload("sekiro", "Sekiro: Shadows Die Twice", entries);
        JSONObject pObj = new JSONObject(payload);
        assertEquals("sekiro", pObj.getString("game"));
        assertEquals("Tử", pObj.getJSONObject("entries").getString("Death"));
    }
}
