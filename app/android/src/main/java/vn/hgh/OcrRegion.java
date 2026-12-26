package vn.hgh;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;

/**
 * Normalized OCR region geometry (default 90% width x 30% height, horizontally centered,
 * 5% bottom margin -> X=5%, Y=65%), letterbox/pillarbox content-bounds mapping,
 * per-game ROI persistence, and hysteresis-stabilized automatic subtitle region detection.
 */
final class OcrRegion {
    static final float DEFAULT_X = 0.05f;
    static final float DEFAULT_Y = 0.65f;
    static final float DEFAULT_WIDTH = 0.90f;
    static final float DEFAULT_HEIGHT = 0.30f;
    static final String PREF_AUTO_DETECT = "autoDetectRoi";

    /** Pure normalized rectangle [0..1] (JVM unit-testable without Android RectF). */
    static final class Box {
        final float left, top, right, bottom;

        Box(float left, float top, float right, float bottom) {
            float l = clamp01(left);
            float t = clamp01(top);
            float r = clamp01(right);
            float b = clamp01(bottom);
            if (r <= l) r = Math.min(1f, l + 0.05f);
            if (b <= t) b = Math.min(1f, t + 0.05f);
            this.left = l;
            this.top = t;
            this.right = r;
            this.bottom = b;
        }

        float width() { return right - left; }
        float height() { return bottom - top; }
        float centerY() { return (top + bottom) * 0.5f; }

        static Box defaultBottom() {
            return new Box(DEFAULT_X, DEFAULT_Y, DEFAULT_X + DEFAULT_WIDTH, DEFAULT_Y + DEFAULT_HEIGHT);
        }

        static Box fullFrame() {
            return new Box(0f, 0f, 1f, 1f);
        }

        static Box preset(int band) {
            if (band == -1) return fullFrame();
            if (band == -2) return new Box(0.05f, 0.08f, 0.95f, 0.92f);
            if (band == 38) return new Box(DEFAULT_X, 0.35f, DEFAULT_X + DEFAULT_WIDTH, 0.65f);
            if (band == 5) return new Box(DEFAULT_X, 0.05f, DEFAULT_X + DEFAULT_WIDTH, 0.35f);
            return defaultBottom();
        }

        RectF toRectF() {
            return new RectF(left, top, right, bottom);
        }

        static Box fromRectF(RectF r) {
            if (r == null) return defaultBottom();
            return new Box(r.left, r.top, r.right, r.bottom);
        }

        /** Maps this normalized ROI inside active contentBounds of a frameW x frameH source frame. */
        int[] toPixels(int frameW, int frameH, Box contentBounds) {
            Box bounds = contentBounds == null ? fullFrame() : contentBounds;
            float cw = bounds.width();
            float ch = bounds.height();
            float ml = bounds.left + left * cw;
            float mt = bounds.top + top * ch;
            float mr = bounds.left + right * cw;
            float mb = bounds.top + bottom * ch;
            int pxLeft = Math.max(0, Math.min(frameW - 1, Math.round(ml * frameW)));
            int pxTop = Math.max(0, Math.min(frameH - 1, Math.round(mt * frameH)));
            int pxRight = Math.max(pxLeft + 1, Math.min(frameW, Math.round(mr * frameW)));
            int pxBottom = Math.max(pxTop + 1, Math.min(frameH, Math.round(mb * frameH)));
            return new int[]{pxLeft, pxTop, pxRight, pxBottom};
        }

        Rect toAndroidRect(int frameW, int frameH, Box contentBounds) {
            int[] p = toPixels(frameW, frameH, contentBounds);
            return new Rect(p[0], p[1], p[2], p[3]);
        }

        String serialize() {
            return left + "," + top + "," + right + "," + bottom;
        }

        static Box parse(String raw) {
            if (raw == null || raw.trim().isEmpty()) return null;
            String[] parts = raw.trim().split(",");
            if (parts.length != 4) return null;
            try {
                float l = Float.parseFloat(parts[0]);
                float t = Float.parseFloat(parts[1]);
                float r = Float.parseFloat(parts[2]);
                float b = Float.parseFloat(parts[3]);
                if (l >= 0f && t >= 0f && r <= 1f && b <= 1f && r - l >= 0.05f && b - t >= 0.05f) {
                    return new Box(l, t, r, b);
                }
            } catch (NumberFormatException ignored) {
            }
            return null;
        }
    }

    interface PixelLuma {
        int lumaAt(int x, int y);
    }

    /**
     * Detects symmetric black letterbox/pillarbox bars on a frame in < 0.2 ms.
     * Safeguards dark game scenes by verifying visible interior pixels before trimming.
     */
    static Box detectContentBounds(PixelLuma sampler, int w, int h) {
        if (sampler == null || w < 32 || h < 32) return Box.fullFrame();

        // Guard: do not trim dark fade-to-black scenes.
        int interiorMax = 0;
        for (int gy = 1; gy <= 5; gy++) {
            int y = h * gy / 6;
            for (int gx = 1; gx <= 5; gx++) {
                int x = w * gx / 6;
                int l = sampler.lumaAt(x, y);
                if (l > interiorMax) interiorMax = l;
            }
        }
        if (interiorMax < 26) return Box.fullFrame();

        final int blackLimit = 14;
        int maxBarY = (int) (h * 0.28f);
        int stepY = Math.max(2, h / 90);
        int topPx = 0;
        while (topPx < maxBarY && isDarkRow(sampler, w, topPx, blackLimit)) topPx += stepY;
        int bottomBarPx = 0;
        while (bottomBarPx < maxBarY && isDarkRow(sampler, w, h - 1 - bottomBarPx, blackLimit)) bottomBarPx += stepY;

        float topNorm = 0f, bottomNorm = 1f;
        float topFrac = topPx / (float) h;
        float botFrac = bottomBarPx / (float) h;
        if (topFrac >= 0.02f && botFrac >= 0.02f
                && Math.abs(topFrac - botFrac) <= Math.max(0.03f, 0.28f * Math.max(topFrac, botFrac))
                && (1f - topFrac - botFrac) >= 0.45f) {
            topNorm = topFrac;
            bottomNorm = 1f - botFrac;
        }

        int maxBarX = (int) (w * 0.28f);
        int stepX = Math.max(2, w / 90);
        int leftPx = 0;
        while (leftPx < maxBarX && isDarkCol(sampler, h, leftPx, blackLimit)) leftPx += stepX;
        int rightBarPx = 0;
        while (rightBarPx < maxBarX && isDarkCol(sampler, h, w - 1 - rightBarPx, blackLimit)) rightBarPx += stepX;

        float leftNorm = 0f, rightNorm = 1f;
        float leftFrac = leftPx / (float) w;
        float rightFrac = rightBarPx / (float) w;
        if (leftFrac >= 0.02f && rightFrac >= 0.02f
                && Math.abs(leftFrac - rightFrac) <= Math.max(0.03f, 0.28f * Math.max(leftFrac, rightFrac))
                && (1f - leftFrac - rightFrac) >= 0.45f) {
            leftNorm = leftFrac;
            rightNorm = 1f - rightFrac;
        }

        return new Box(leftNorm, topNorm, rightNorm, bottomNorm);
    }

    static Box detectContentBounds(Bitmap bmp) {
        if (bmp == null || bmp.getWidth() < 32 || bmp.getHeight() < 32) return Box.fullFrame();
        return detectContentBounds((x, y) -> {
            int p = bmp.getPixel(x, y);
            int r = (p >> 16) & 0xff;
            int g = (p >> 8) & 0xff;
            int b = p & 0xff;
            return (r * 77 + g * 150 + b * 29) >> 8;
        }, bmp.getWidth(), bmp.getHeight());
    }

    private static boolean isDarkRow(PixelLuma s, int w, int y, int limit) {
        int startX = w / 10;
        int endX = w - startX;
        int samples = 12;
        for (int i = 0; i < samples; i++) {
            int x = startX + (endX - startX) * i / (samples - 1);
            if (s.lumaAt(x, y) > limit) return false;
        }
        return true;
    }

    private static boolean isDarkCol(PixelLuma s, int h, int x, int limit) {
        int startY = h / 10;
        int endY = h - startY;
        int samples = 12;
        for (int i = 0; i < samples; i++) {
            int y = startY + (endY - startY) * i / (samples - 1);
            if (s.lumaAt(x, y) > limit) return false;
        }
        return true;
    }

    /** Represents one OCR text block in normalized coordinates [0..1] relative to the scanned crop. */
    static final class DetectedBlock {
        final String text;
        final float left, top, right, bottom;

        DetectedBlock(String text, float left, float top, float right, float bottom) {
            this.text = text == null ? "" : text;
            this.left = clamp01(left);
            this.top = clamp01(top);
            this.right = clamp01(right);
            this.bottom = clamp01(bottom);
        }
    }

    static final class FilteredDialogue {
        final String text;
        final float minTop;
        final float maxBottom;

        FilteredDialogue(String text, float minTop, float maxBottom) {
            this.text = text;
            this.minTop = minTop;
            this.maxBottom = maxBottom;
        }
    }

    /**
     * Filters OCR text blocks to keep real dialogue (centered, left/right-aligned, 1-3 lines, numbered choices)
     * while stripping HUD clutter and corner badges during auto-probing.
     */
    static FilteredDialogue extractDialogue(List<DetectedBlock> blocks, boolean probeMode) {
        if (blocks == null || blocks.isEmpty()) return new FilteredDialogue("", 0f, 1f);
        List<DetectedBlock> kept = new ArrayList<>();
        for (DetectedBlock b : blocks) {
            String clean = TextDedupe.filterHudLines(b.text);
            if (clean.isEmpty()) continue;
            if (probeMode && isCornerHudBadge(clean, b)) continue;
            kept.add(new DetectedBlock(clean, b.left, b.top, b.right, b.bottom));
        }
        if (kept.isEmpty()) return new FilteredDialogue("", 0f, 1f);
        kept.sort((a, b) -> {
            int row = Integer.compare(Math.round(a.top*25), Math.round(b.top*25));
            return row==0?Float.compare(a.left,b.left):row;
        });
        StringBuilder sb = new StringBuilder();
        float minTop = 1f, maxBottom = 0f;
        for (DetectedBlock b : kept) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(b.text);
            if (b.top < minTop) minTop = b.top;
            if (b.bottom > maxBottom) maxBottom = b.bottom;
        }
        return new FilteredDialogue(TextDedupe.recoverChoices(sb.toString()), minTop, maxBottom);
    }

    private static boolean isCornerHudBadge(String clean, DetectedBlock b) {
        boolean nearTop = b.bottom < 0.22f;
        boolean nearSideEdge = b.right < 0.22f || b.left > 0.78f;
        boolean shortNoPunct = clean.length() <= 14 && !clean.contains(".") && !clean.contains("?") && !clean.contains("!");
        return nearTop && nearSideEdge && shortNoPunct;
    }

    /**
     * Hysteresis-stabilized auto subtitle position detector.
     * - Prioritizes default 90%x30% bottom region for lowest CPU/latency.
     * - Steps through middle & upper dialogue zones only after sustained silence (never treats silence as error).
     * - Requires 2 consecutive dialogue confirmations before locking a non-default zone (no jitter).
     * - Never overrides user-saved custom ROI.
     */
    static final class AutoTracker {
        static final int PROBE_AFTER_EMPTY = 8;
        static final int PROBE_INTERVAL = 6;
        static final int LOCK_CONFIRM_HITS = 2;
        static final int UNLOCK_AFTER_EMPTY = 15;

        private static final Box[] PROBE_ZONES = {
                new Box(DEFAULT_X, 0.36f, DEFAULT_X + DEFAULT_WIDTH, 0.68f), // Mid / RPG dialogue box
                new Box(DEFAULT_X, 0.05f, DEFAULT_X + DEFAULT_WIDTH, 0.36f), // Top subtitles
                new Box(DEFAULT_X, 0.50f, DEFAULT_X + DEFAULT_WIDTH, 0.95f)  // Expanded lower-mid 3-line area
        };

        private Box lockedBox;
        private int lockedZone = -1;
        private int candidateZone = -1;
        private int candidateHits = 0;
        private int emptyStreak = 0;
        private int probeIndex = 0;
        private int lastProbedZone = -1;

        synchronized void reset() {
            lockedBox = null;
            lockedZone = -1;
            candidateZone = -1;
            candidateHits = 0;
            emptyStreak = 0;
            probeIndex = 0;
            lastProbedZone = -1;
        }

        synchronized boolean isProbing() {
            return lastProbedZone >= 0;
        }

        synchronized boolean isConfirming() {
            return lockedBox == null && candidateZone >= 0 && candidateHits > 0 && candidateHits < LOCK_CONFIRM_HITS;
        }

        synchronized boolean isLockedNonDefault() {
            return lockedBox != null;
        }

        synchronized Box lockedRegion() {
            return lockedBox;
        }

        synchronized Box nextScanBox(boolean autoEnabled, boolean userHasCustom, Box baseBox) {
            lastProbedZone = -1;
            if (!autoEnabled || userHasCustom) {
                return baseBox == null ? Box.defaultBottom() : baseBox;
            }
            if (lockedBox != null) {
                return lockedBox;
            }
            if (candidateZone >= 0 && candidateHits > 0 && candidateHits < LOCK_CONFIRM_HITS) {
                lastProbedZone = candidateZone;
                return PROBE_ZONES[candidateZone];
            }
            if (emptyStreak >= PROBE_AFTER_EMPTY && ((emptyStreak - PROBE_AFTER_EMPTY) % PROBE_INTERVAL == 0)) {
                int z = probeIndex % PROBE_ZONES.length;
                probeIndex++;
                lastProbedZone = z;
                return PROBE_ZONES[z];
            }
            return baseBox == null ? Box.defaultBottom() : baseBox;
        }

        synchronized void onEmptyFrame() {
            emptyStreak++;
            if (lastProbedZone >= 0 && lastProbedZone == candidateZone) {
                candidateHits = 0;
                candidateZone = -1;
            }
            if (lockedBox != null && emptyStreak >= UNLOCK_AFTER_EMPTY) {
                lockedBox = null;
                lockedZone = -1;
                emptyStreak = 0;
            }
        }

        synchronized void onDialogueFound(Box scannedBox, float relTop, float relBottom) {
            emptyStreak = 0;
            if (lastProbedZone >= 0 && scannedBox != null) {
                if (candidateZone == lastProbedZone) {
                    candidateHits++;
                } else {
                    candidateZone = lastProbedZone;
                    candidateHits = 1;
                }
                if (candidateHits >= LOCK_CONFIRM_HITS) {
                    float absTop = scannedBox.top + clamp01(relTop) * scannedBox.height();
                    float absBot = scannedBox.top + clamp01(relBottom) * scannedBox.height();
                    float padTop = Math.max(0.02f, absTop - 0.06f);
                    float padBot = Math.min(0.98f, absBot + 0.06f);
                    if (padBot - padTop < 0.24f) {
                        float mid = (padTop + padBot) * 0.5f;
                        padTop = Math.max(0.02f, mid - 0.13f);
                        padBot = Math.min(0.98f, padTop + 0.26f);
                    } else if (padBot - padTop > 0.36f) {
                        padTop = Math.max(0.02f, padBot - 0.36f);
                    }
                    lockedBox = new Box(DEFAULT_X, padTop, DEFAULT_X + DEFAULT_WIDTH, padBot);
                    lockedZone = lastProbedZone;
                    candidateZone = -1;
                    candidateHits = 0;
                }
            } else if (lockedBox == null) {
                candidateZone = -1;
                candidateHits = 0;
            }
        }
    }

    // Per-game ROI persistence helpers
    static String prefKeyForGame(String gameId) {
        String id = GameDatabase.normalizeGameId(gameId);
        return "liveRegion." + id;
    }

    static boolean isAutoDetectEnabled(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(PREF_AUTO_DETECT, true);
    }

    static RectF loadSavedForGame(SharedPreferences prefs, String gameId) {
        if (prefs == null) return null;
        String id = GameDatabase.normalizeGameId(gameId);
        Box gameBox = Box.parse(prefs.getString(prefKeyForGame(id), ""));
        if (gameBox != null) return gameBox.toRectF();
        if ("default".equals(id)) {
            Box legacy = Box.parse(prefs.getString("liveRegion", ""));
            if (legacy != null) return legacy.toRectF();
        }
        return null;
    }

    static void saveForGame(SharedPreferences prefs, String gameId, RectF selection) {
        if (prefs == null || selection == null) return;
        Box box = Box.fromRectF(selection);
        String id = GameDatabase.normalizeGameId(gameId);
        SharedPreferences.Editor ed = prefs.edit().putString(prefKeyForGame(id), box.serialize());
        if ("default".equals(id)) ed.putString("liveRegion", box.serialize());
        ed.apply();
    }

    static void clearForGame(SharedPreferences prefs, String gameId) {
        if (prefs == null) return;
        String id = GameDatabase.normalizeGameId(gameId);
        SharedPreferences.Editor ed = prefs.edit().remove(prefKeyForGame(id));
        if ("default".equals(id)) ed.remove("liveRegion");
        ed.apply();
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
