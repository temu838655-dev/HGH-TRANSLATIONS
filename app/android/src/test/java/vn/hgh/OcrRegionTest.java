package vn.hgh;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

/**
 * Pure JVM unit tests for HGH-TRANSLATIONS default OCR region (90% x 30%, X=5%, Y=65%),
 * multi-resolution scaling (720p/1080p/2K/4K), letterbox/pillarbox content-bounds mapping,
 * hysteresis AutoTracker, HUD noise filtering, and per-game ROI keys.
 */
public class OcrRegionTest {

    @Test
    public void defaultBoxMatches90x30Centered5PercentBottom() {
        OcrRegion.Box def = OcrRegion.Box.defaultBottom();
        assertEquals(0.05f, def.left, 1e-4f);
        assertEquals(0.65f, def.top, 1e-4f);
        assertEquals(0.95f, def.right, 1e-4f);
        assertEquals(0.95f, def.bottom, 1e-4f);
        assertEquals(0.90f, def.width(), 1e-4f);
        assertEquals(0.30f, def.height(), 1e-4f);
        assertEquals(0.05f, 1f - def.bottom, 1e-4f);

        // Preset 70 (default bottom) also resolves to 90% x 30%
        OcrRegion.Box p70 = OcrRegion.Box.preset(70);
        assertEquals(0.05f, p70.left, 1e-4f);
        assertEquals(0.65f, p70.top, 1e-4f);
        assertEquals(0.90f, p70.width(), 1e-4f);
        assertEquals(0.30f, p70.height(), 1e-4f);
    }

    @Test
    public void pixelMappingAcross720p1080p1440pAnd4K() {
        OcrRegion.Box def = OcrRegion.Box.defaultBottom();
        int[][] resolutions = {
            {1280, 720,  64,  468, 1216,  684},
            {1920, 1080, 96,  702, 1824, 1026},
            {2560, 1440, 128, 936, 2432, 1368},
            {3840, 2160, 192, 1404, 3648, 2052}
        };
        for (int[] r : resolutions) {
            int[] px = def.toPixels(r[0], r[1], OcrRegion.Box.fullFrame());
            assertEquals("left@" + r[0] + "x" + r[1], r[2], px[0]);
            assertEquals("top@" + r[0] + "x" + r[1], r[3], px[1]);
            assertEquals("right@" + r[0] + "x" + r[1], r[4], px[2]);
            assertEquals("bottom@" + r[0] + "x" + r[1], r[5], px[3]);
        }
    }

    @Test
    public void detectsLetterboxPillarboxAndSafeguardsDarkScenes() {
        // 21:9 letterbox inside 1920x1080 (140px black bars top & bottom)
        OcrRegion.Box letterbox = OcrRegion.detectContentBounds(
            (x, y) -> (y < 140 || y >= 940) ? 2 : 120,
            1920, 1080
        );
        assertTrue("top bar trimmed: " + letterbox.top, letterbox.top >= 0.11f && letterbox.top <= 0.15f);
        assertTrue("bottom bar trimmed: " + letterbox.bottom, letterbox.bottom >= 0.85f && letterbox.bottom <= 0.89f);
        assertEquals(0f, letterbox.left, 1e-4f);
        assertEquals(1f, letterbox.right, 1e-4f);

        // ROI mapped inside letterbox stays strictly inside active picture
        int[] mappedPx = OcrRegion.Box.defaultBottom().toPixels(1920, 1080, letterbox);
        assertTrue("mapped bottom inside active content: " + mappedPx[3], mappedPx[3] <= 940);
        assertTrue("mapped top above bottom bar: " + mappedPx[1], mappedPx[1] >= 600);

        // 4:3 pillarbox inside 1920x1080 (240px black bars left & right)
        OcrRegion.Box pillarbox = OcrRegion.detectContentBounds(
            (x, y) -> (x < 240 || x >= 1680) ? 3 : 110,
            1920, 1080
        );
        assertTrue("left bar trimmed: " + pillarbox.left, pillarbox.left >= 0.11f && pillarbox.left <= 0.14f);
        assertTrue("right bar trimmed: " + pillarbox.right, pillarbox.right >= 0.86f && pillarbox.right <= 0.89f);
        assertEquals(0f, pillarbox.top, 1e-4f);
        assertEquals(1f, pillarbox.bottom, 1e-4f);

        // Dark fade-to-black scene MUST NOT be cropped
        OcrRegion.Box darkScene = OcrRegion.detectContentBounds((x, y) -> 8, 1920, 1080);
        assertEquals(0f, darkScene.left, 1e-4f);
        assertEquals(0f, darkScene.top, 1e-4f);
        assertEquals(1f, darkScene.right, 1e-4f);
        assertEquals(1f, darkScene.bottom, 1e-4f);
    }

    @Test
    public void autoTrackerHandlesProlongedSilenceMiddleBoxLockAndCustomProtection() {
        OcrRegion.AutoTracker tracker = new OcrRegion.AutoTracker();
        OcrRegion.Box base = OcrRegion.Box.defaultBottom();

        // Prolonged silence (40 empty frames): never throws, never locks falsely
        for (int i = 0; i < 40; i++) {
            OcrRegion.Box b = tracker.nextScanBox(true, false, base);
            assertNotNull(b);
            tracker.onEmptyFrame();
        }
        assertFalse(tracker.isLockedNonDefault());

        // Reset and simulate subtitles appearing in a middle RPG dialogue box
        tracker.reset();
        for (int i = 0; i < OcrRegion.AutoTracker.PROBE_AFTER_EMPTY; i++) {
            OcrRegion.Box b = tracker.nextScanBox(true, false, base);
            assertEquals(base.top, b.top, 1e-4f);
            assertFalse(tracker.isProbing());
            tracker.onEmptyFrame();
        }

        // Probe frame #1 hits middle zone (y=0.36..0.68)
        OcrRegion.Box probe1 = tracker.nextScanBox(true, false, base);
        assertTrue(tracker.isProbing());
        assertEquals(0.36f, probe1.top, 1e-3f);
        tracker.onDialogueFound(probe1, 0.35f, 0.65f);
        // Single hit must NOT lock yet (prevents jitter on 1-frame flash)
        assertFalse(tracker.isLockedNonDefault());
        assertTrue(tracker.isConfirming());

        // Confirmation frame #2 immediately re-checks same middle zone and locks
        OcrRegion.Box probe2 = tracker.nextScanBox(true, false, base);
        assertEquals(probe1.top, probe2.top, 1e-4f);
        tracker.onDialogueFound(probe2, 0.35f, 0.65f);
        assertTrue(tracker.isLockedNonDefault());
        OcrRegion.Box locked = tracker.lockedRegion();
        assertNotNull(locked);
        assertEquals(0.05f, locked.left, 1e-4f);
        assertEquals(0.90f, locked.width(), 1e-4f);
        assertTrue("locked covers middle dialogue", locked.top < 0.45f && locked.bottom > 0.55f);

        // User-saved custom ROI is NEVER overridden by AutoTracker
        OcrRegion.Box userCustom = new OcrRegion.Box(0.10f, 0.10f, 0.90f, 0.30f);
        OcrRegion.Box respected = tracker.nextScanBox(true, true, userCustom);
        assertEquals(userCustom.top, respected.top, 1e-4f);
        assertEquals(userCustom.bottom, respected.bottom, 1e-4f);

        // Auto-detect OFF stays on default bottom even after empty frames
        tracker.reset();
        for (int i = 0; i < 20; i++) {
            OcrRegion.Box b = tracker.nextScanBox(false, false, base);
            assertEquals(base.top, b.top, 1e-4f);
            tracker.onEmptyFrame();
        }

        // After UNLOCK_AFTER_EMPTY frames of silence on a locked non-default zone, cleanly unlocks back to default
        tracker.reset();
        for (int i = 0; i < OcrRegion.AutoTracker.PROBE_AFTER_EMPTY; i++) {
            tracker.nextScanBox(true, false, base);
            tracker.onEmptyFrame();
        }
        OcrRegion.Box pA = tracker.nextScanBox(true, false, base);
        tracker.onDialogueFound(pA, 0.3f, 0.6f);
        OcrRegion.Box pB = tracker.nextScanBox(true, false, base);
        tracker.onDialogueFound(pB, 0.3f, 0.6f);
        assertTrue(tracker.isLockedNonDefault());
        for (int i = 0; i < OcrRegion.AutoTracker.UNLOCK_AFTER_EMPTY; i++) {
            tracker.nextScanBox(true, false, base);
            tracker.onEmptyFrame();
        }
        assertFalse(tracker.isLockedNonDefault());
    }

    @Test
    public void filtersHeavyHudNoiseWhilePreservingDialogueAndChoices() {
        // HUD clutter MUST be stripped
        assertEquals("", TextDedupe.filterHudLines("HP 100/100"));
        assertEquals("", TextDedupe.filterHudLines("$1,250"));
        assertEquals("", TextDedupe.filterHudLines("Score: 9850"));
        assertEquals("", TextDedupe.filterHudLines("30 / 120"));
        assertEquals("", TextDedupe.filterHudLines("N NE E"));
        assertEquals("", TextDedupe.filterHudLines("Press X to Jump"));
        assertEquals("", TextDedupe.filterHudLines("60 FPS"));
        assertEquals("", TextDedupe.filterHudLines("01:24"));

        // 2-line bottom dialogue + left-aligned speaker + HUD mixed in same frame
        OcrRegion.FilteredDialogue dlg = OcrRegion.extractDialogue(Arrays.asList(
            new OcrRegion.DetectedBlock("HP 100/100", 0.02f, 0.05f, 0.18f, 0.15f),
            new OcrRegion.DetectedBlock("Quest", 0.02f, 0.04f, 0.15f, 0.14f), // top-left corner badge (filtered in probe mode)
            new OcrRegion.DetectedBlock("Arthur: Stay close to the ridge.", 0.06f, 0.45f, 0.52f, 0.62f),
            new OcrRegion.DetectedBlock("Storm is rolling in fast.", 0.18f, 0.68f, 0.78f, 0.85f),
            new OcrRegion.DetectedBlock("$1,250", 0.84f, 0.06f, 0.96f, 0.16f)
        ), true);
        assertEquals("Arthur: Stay close to the ridge.\nStorm is rolling in fast.", dlg.text);
        assertEquals(0.45f, dlg.minTop, 1e-3f);
        assertEquals(0.85f, dlg.maxBottom, 1e-3f);

        // Numbered RPG choices preserved cleanly
        OcrRegion.FilteredDialogue choices = OcrRegion.extractDialogue(Arrays.asList(
            new OcrRegion.DetectedBlock("1. Tell the truth.", 0.10f, 0.25f, 0.55f, 0.40f),
            new OcrRegion.DetectedBlock("2. Stay silent.", 0.10f, 0.50f, 0.50f, 0.65f)
        ), false);
        assertEquals("1. Tell the truth.\n2. Stay silent.", choices.text);

        // Right-aligned subtitle preserved
        OcrRegion.FilteredDialogue rightAligned = OcrRegion.extractDialogue(Collections.singletonList(
            new OcrRegion.DetectedBlock("We need to leave now!", 0.55f, 0.60f, 0.94f, 0.82f)
        ), false);
        assertEquals("We need to leave now!", rightAligned.text);
    }

    @Test
    public void perGameKeysAndBoxSerializationRoundtrip() {
        assertEquals("liveRegion.elden-ring", OcrRegion.prefKeyForGame("elden-ring"));
        assertEquals("liveRegion.gow-ragnarok", OcrRegion.prefKeyForGame("gow-ragnarok"));
        assertEquals("liveRegion.default", OcrRegion.prefKeyForGame(""));

        OcrRegion.Box custom = new OcrRegion.Box(0.08f, 0.52f, 0.92f, 0.86f);
        OcrRegion.Box parsed = OcrRegion.Box.parse(custom.serialize());
        assertNotNull(parsed);
        assertEquals(custom.left, parsed.left, 1e-4f);
        assertEquals(custom.top, parsed.top, 1e-4f);
        assertEquals(custom.right, parsed.right, 1e-4f);
        assertEquals(custom.bottom, parsed.bottom, 1e-4f);
        assertNull(OcrRegion.Box.parse("invalid"));
        assertNull(OcrRegion.Box.parse("0.5,0.5,0.5,0.5"));
    }

    @Test
    public void stickySpeakerRetainsCharacterAcrossContinuationLines() {
        CharacterSpeech.resetStickySpeaker();
        assertEquals("Lucia", CharacterSpeech.resolveSpeaker("gta6", "Lucia: Đi thôi!", "Lucia: Let's go!", 1000L));
        // Continuation line without speaker prefix within 12s retains Lucia
        assertEquals("Lucia", CharacterSpeech.resolveSpeaker("gta6", "Chúng ta sắp trễ rồi.", "We're going to be late.", 6000L));
        // After 12s TTL expires, falls back to empty (default voice)
        assertEquals("", CharacterSpeech.resolveSpeaker("gta6", "Một câu thoại khác.", "Another line.", 15000L));
        // New speaker updates sticky memory, switching game resets it
        assertEquals("Arthur", CharacterSpeech.resolveSpeaker("rdr2", "Arthur: Cẩn thận!", "Arthur: Watch out!", 20000L));
        assertEquals("", CharacterSpeech.resolveSpeaker("gta6", "Câu thoại không tên.", "Unlabeled line.", 21000L));
        CharacterSpeech.resetStickySpeaker();
    }

    @Test
    public void streamingJsonParserHandlesNestedFlatArrayJsonlAnd1TbLimit() throws Exception {
        assertEquals(1024L * 1024L * 1024L * 1024L, LargeDatasetStore.MAX_IMPORT_BYTES);
        assertEquals(1024L * 1024L * 1024L * 1024L, GameDatabase.MAX_IMPORT_BYTES);
        assertTrue(LargeDatasetStore.ocrSimilarity("stay close to the r1dge", "stay close to the ridge") > 0.90);
        assertEquals("stay close t", LargeDatasetStore.prefixKey("stay close to the ridge"));

        java.util.LinkedHashMap<String, String> out = new java.util.LinkedHashMap<>();
        String nested = "\uFEFF{\"game\":\"gta6\",\"title\":\"GTA VI\",\"entries\":{\"Let's go!\":\"Đi thôi!\",\"Watch out!\":\"Cẩn thận!\"}}";
        LargeDatasetStore.streamParseJson(new java.io.StringReader(nested), out::put, null);
        assertEquals(2, out.size());
        assertEquals("Đi thôi!", out.get("Let's go!"));
        assertEquals("Cẩn thận!", out.get("Watch out!"));

        out.clear();
        String arr = "[{\"en\":\"Run now!\",\"vi\":\"Chạy ngay!\"},{\"source\":\"Hold on\",\"target\":\"Chờ đã\"}]";
        LargeDatasetStore.streamParseJson(new java.io.StringReader(arr), out::put, null);
        assertEquals(2, out.size());
        assertEquals("Chạy ngay!", out.get("Run now!"));
        assertEquals("Chờ đã", out.get("Hold on"));

        out.clear();
        String jsonl = "{\"en\":\"Line one\",\"vi\":\"Dòng một\"}\n{\"en\":\"Line two\",\"vi\":\"Dòng hai\"}\n";
        LargeDatasetStore.streamParseJson(new java.io.StringReader(jsonl), out::put, null);
        assertEquals(2, out.size());
        assertEquals("Dòng một", out.get("Line one"));
        assertEquals("Dòng hai", out.get("Line two"));
    }
}
