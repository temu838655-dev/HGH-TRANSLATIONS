package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Game-aware localization database and exact/fuzzy matcher.
 * Resolves verified game translations (user-imported packs, bundled game_datasets,
 * auto-learned AI cache, and common gaming terms) before calling AI so tokens are saved.
 */
final class GameDatabase {
    static final String PREF_ENABLED = "gameDbEnabled";
    static final String PREF_AUTO_LEARN = "gameDbAutoLearn";
    static final String PREF_UPDATED_AT = "gameDbUpdatedAt";
    private static final int MAX_LEARNED_PER_GAME = 4000;
    static final long MAX_IMPORT_BYTES = LargeDatasetStore.MAX_IMPORT_BYTES; // 100 GB
    private static final int MAX_IN_MEMORY_BYTES = (int) LargeDatasetStore.STREAMING_THRESHOLD_BYTES; // 16 MB
    private static final ExecutorService IO_POOL = Executors.newSingleThreadExecutor();

    private static final AtomicInteger SESSION_DB_HITS = new AtomicInteger();
    private static final AtomicInteger SESSION_PARTIAL_HITS = new AtomicInteger();
    private static final AtomicInteger SESSION_AI_CALLS = new AtomicInteger();

    private static final Pattern SPEAKER_PREFIX =
            Pattern.compile("^([^:\\n]{1,40}?)(\\s*[:：]\\s*|\\s+[-–—]\\s+)(.+)$", Pattern.DOTALL);
    private static final Pattern NUMBERED_PREFIX =
            Pattern.compile("^(\\s*\\d{1,2}[.)]\\s+)(.+)$");
    private static final Pattern TRAILING_CONTINUATION =
            Pattern.compile("(?i)(?:,|\\b(?:and|or|but|to|the|of|in|on|at|with|for|that|which|who|a|an|is|are|was|were|be|have|has|will|would|could|should|not))$");

    private static final Set<String> METADATA_KEYS = new HashSet<>(Arrays.asList(
            "game", "slug", "id", "title", "name", "language", "lang", "version", "author", "description", "source_lang", "target_lang"
    ));

    private static final String[] SOURCE_FIELDS = {
            "source", "en", "original", "src", "english", "text_en", "msgid", "origin", "key_text"
    };
    private static final String[] TARGET_FIELDS = {
            "vi", "target", "translation", "vietnamese", "text_vi", "msgstr", "translated", "text"
    };

    private static JSONObject cachedManifest;
    private static Map<String, String> cachedCommon;
    private static Map<String, Map<String, String>> cachedGameMenus;

    private static String activeKey = "";
    private static LoadedGame activeGame;

    static final class LookupResult {
        final boolean fullHit;
        final boolean partialHit;
        final String text;
        final String sourceLayer;
        final String[] originalLines;
        final String[] resolvedLines;
        final int[] missingIndices;

        private LookupResult(boolean fullHit, boolean partialHit, String text, String sourceLayer,
                             String[] originalLines, String[] resolvedLines, int[] missingIndices) {
            this.fullHit = fullHit;
            this.partialHit = partialHit;
            this.text = text;
            this.sourceLayer = sourceLayer;
            this.originalLines = originalLines;
            this.resolvedLines = resolvedLines;
            this.missingIndices = missingIndices;
        }

        static LookupResult full(String text, String layer) {
            return new LookupResult(true, false, text, layer, null, null, null);
        }

        static LookupResult partial(String[] originalLines, String[] resolvedLines, int[] missingIndices) {
            return new LookupResult(false, true, null, "partial", originalLines, resolvedLines, missingIndices);
        }

        static LookupResult miss() {
            return new LookupResult(false, false, null, "", null, null, null);
        }

        String missingTextForAi() {
            if (!partialHit || missingIndices == null || originalLines == null) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < missingIndices.length; i++) {
                if (i > 0) sb.append('\n');
                sb.append(originalLines[missingIndices[i]]);
            }
            return sb.toString();
        }

        String mergeAiLines(String aiTranslated) {
            if (!partialHit || resolvedLines == null || missingIndices == null || aiTranslated == null) return aiTranslated;
            String[] aiParts = aiTranslated.split("\\r?\\n");
            if (aiParts.length != missingIndices.length) return null;
            String[] merged = Arrays.copyOf(resolvedLines, resolvedLines.length);
            for (int i = 0; i < missingIndices.length; i++) {
                String t = aiParts[i].trim();
                merged[missingIndices[i]] = t.isEmpty() ? originalLines[missingIndices[i]] : t;
            }
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < merged.length; i++) {
                if (i > 0) out.append('\n');
                out.append(merged[i]);
            }
            return out.toString();
        }
    }

    static final class ParseResult {
        final LinkedHashMap<String, String> entries;
        final int skippedNoSource;
        final String format;

        ParseResult(LinkedHashMap<String, String> entries, int skippedNoSource, String format) {
            this.entries = entries;
            this.skippedNoSource = skippedNoSource;
            this.format = format;
        }
    }

    static final class Stats {
        final String gameId;
        final String gameTitle;
        final String datasetTitle;
        final int bundledCount;
        final int commonCount;
        final int importedCount;
        final int learnedCount;
        final int sessionDbHits;
        final int sessionPartialHits;
        final int sessionAiCalls;

        Stats(String gameId, String gameTitle, String datasetTitle, int bundledCount, int commonCount,
              int importedCount, int learnedCount, int sessionDbHits, int sessionPartialHits, int sessionAiCalls) {
            this.gameId = gameId;
            this.gameTitle = gameTitle;
            this.datasetTitle = datasetTitle;
            this.bundledCount = bundledCount;
            this.commonCount = commonCount;
            this.importedCount = importedCount;
            this.learnedCount = learnedCount;
            this.sessionDbHits = sessionDbHits;
            this.sessionPartialHits = sessionPartialHits;
            this.sessionAiCalls = sessionAiCalls;
        }

        int gameSpecificTotal() {
            return bundledCount + importedCount + learnedCount;
        }

        int savedPercent() {
            int total = sessionDbHits + sessionAiCalls;
            return total <= 0 ? 0 : Math.round(sessionDbHits * 100f / total);
        }
    }

    /** Pure Java exact + fuzzy matcher (JVM unit-testable with no Android dependencies). */
    static final class Matcher {
        static final class Entry {
            final String normWords;
            final String compact;
            final String digits;
            final String translation;
            final int layer; // 0=imported, 1=bundled, 2=learned, 3=common

            Entry(String normWords, String compact, String digits, String translation, int layer) {
                this.normWords = normWords;
                this.compact = compact;
                this.digits = digits;
                this.translation = translation;
                this.layer = layer;
            }
        }

        private final HashMap<String, Entry> exactWords = new HashMap<>();
        private final HashMap<String, Entry> exactCompact = new HashMap<>();
        private final HashMap<String, ArrayList<Entry>> tokenIndex = new HashMap<>();
        private final HashMap<Integer, ArrayList<Entry>> singleWordByLen = new HashMap<>();

        void addAll(Map<String, String> map, int layer) {
            if (map == null || map.isEmpty()) return;
            for (Map.Entry<String, String> kv : map.entrySet()) {
                add(kv.getKey(), kv.getValue(), layer);
            }
        }

        void add(String source, String translation, int layer) {
            if (source == null || translation == null) return;
            String vi = translation.trim();
            if (vi.isEmpty()) return;
            String norm = normalizeWords(source);
            String compact = TextDedupe.normalize(source);
            if (norm.isEmpty() || compact.isEmpty()) return;
            Entry existing = exactWords.get(norm);
            if (existing != null && existing.layer < layer) return;
            Entry entry = new Entry(norm, compact, digitsOnly(compact), vi, layer);
            exactWords.put(norm, entry);
            Entry existingCompact = exactCompact.get(compact);
            if (existingCompact == null || layer <= existingCompact.layer) {
                exactCompact.put(compact, entry);
            }
            if (compact.length() >= 5) {
                String[] tokens = norm.split(" ");
                if (tokens.length >= 2) {
                    HashSet<String> seen = new HashSet<>();
                    for (String tok : tokens) {
                        if (tok.length() < 2 || !seen.add(tok)) continue;
                        ArrayList<Entry> list = tokenIndex.get(tok);
                        if (list == null) {
                            list = new ArrayList<>(4);
                            tokenIndex.put(tok, list);
                        }
                        if (list.size() < 256) list.add(entry);
                    }
                } else {
                    int len = compact.length();
                    ArrayList<Entry> bucket = singleWordByLen.get(len);
                    if (bucket == null) {
                        bucket = new ArrayList<>(8);
                        singleWordByLen.put(len, bucket);
                    }
                    if (bucket.size() < 512) bucket.add(entry);
                }
            }
        }

        private Entry findExactOrFuzzy(String query) {
            if (query == null) return null;
            String norm = normalizeWords(query);
            String compact = TextDedupe.normalize(query);
            if (norm.isEmpty() || compact.isEmpty()) return null;

            Entry hit = exactWords.get(norm);
            if (hit != null) return hit;
            hit = exactCompact.get(compact);
            if (hit != null) return hit;

            int qLen = compact.length();
            if (qLen < 5) return null;
            String qDigits = digitsOnly(compact);
            String[] qTokens = norm.split(" ");

            Entry best = null;
            double bestScore = 0.0;

            if (qTokens.length >= 2) {
                HashMap<Entry, Integer> counts = new HashMap<>();
                for (String tok : qTokens) {
                    if (tok.length() < 2) continue;
                    ArrayList<Entry> list = tokenIndex.get(tok);
                    if (list == null) continue;
                    for (int i = 0; i < list.size(); i++) {
                        Entry e = list.get(i);
                        Integer prev = counts.get(e);
                        counts.put(e, prev == null ? 1 : prev + 1);
                    }
                }
                if (counts.isEmpty()) return null;
                ArrayList<Map.Entry<Entry, Integer>> ranked = new ArrayList<>(counts.entrySet());
                ranked.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
                int limit = Math.min(48, ranked.size());
                for (int i = 0; i < limit; i++) {
                    Entry cand = ranked.get(i).getKey();
                    double score = fuzzyScore(compact, qDigits, cand);
                    if (score > bestScore || (score == bestScore && score > 0 && best != null && cand.layer < best.layer)) {
                        bestScore = score;
                        best = cand;
                    }
                }
            } else {
                char first = compact.charAt(0);
                char last = compact.charAt(qLen - 1);
                for (int len = Math.max(5, qLen - 2); len <= qLen + 2; len++) {
                    ArrayList<Entry> bucket = singleWordByLen.get(len);
                    if (bucket == null) continue;
                    for (int i = 0; i < bucket.size(); i++) {
                        Entry cand = bucket.get(i);
                        if (cand.compact.charAt(0) != first && cand.compact.charAt(cand.compact.length() - 1) != last) {
                            continue;
                        }
                        double score = fuzzyScore(compact, qDigits, cand);
                        if (score > bestScore || (score == bestScore && score > 0 && best != null && cand.layer < best.layer)) {
                            bestScore = score;
                            best = cand;
                        }
                    }
                }
            }
            return best;
        }

        private static double fuzzyScore(String qCompact, String qDigits, Entry cand) {
            if (!qDigits.equals(cand.digits)) return 0.0;
            int a = qCompact.length();
            int b = cand.compact.length();
            int maxLen = Math.max(a, b);
            if (maxLen == 5 && (qCompact.charAt(0) != cand.compact.charAt(0)
                    || qCompact.charAt(a - 1) != cand.compact.charAt(b - 1))) {
                return 0.0;
            }
            double threshold = maxLen >= 18 ? 0.84 : maxLen >= 9 ? 0.80 : 0.80;
            if (cand.layer == 3) threshold = Math.max(threshold, 0.84);
            int maxAllowed = (int) Math.floor((1.0 - threshold) * maxLen + 1e-9);
            if (maxAllowed <= 0) maxAllowed = 1;
            if (Math.abs(a - b) > maxAllowed) return 0.0;
            int dist = editDistanceBounded(qCompact, cand.compact, maxAllowed);
            if (dist > maxAllowed) return 0.0;
            double sim = 1.0 - (dist / (double) maxLen);
            return sim >= threshold - 1e-9 ? sim : 0.0;
        }

        private String[] matchSingleLine(String rawLine) {
            if (rawLine == null) return null;
            String trimmed = rawLine.trim();
            if (trimmed.isEmpty()) return null;

            Entry direct = findExactOrFuzzy(trimmed);
            if (direct != null) return new String[]{direct.translation, layerName(direct.layer)};

            java.util.regex.Matcher num = NUMBERED_PREFIX.matcher(trimmed);
            if (num.matches()) {
                String prefix = num.group(1);
                String body = num.group(2);
                String[] inner = matchSingleLine(body);
                if (inner != null) return new String[]{prefix + inner[0], inner[1]};
            }

            java.util.regex.Matcher spk = SPEAKER_PREFIX.matcher(trimmed);
            if (spk.matches()) {
                String speaker = spk.group(1).trim();
                String sep = spk.group(2);
                String body = spk.group(3).trim();
                if (!speaker.isEmpty() && !body.isEmpty()
                        && !speaker.equalsIgnoreCase("http") && !speaker.equalsIgnoreCase("https")
                        && !speaker.matches("\\d+")) {
                    Entry bodyHit = findExactOrFuzzy(body);
                    if (bodyHit != null) {
                        String cleanSep = sep.contains("-") || sep.contains("–") || sep.contains("—") ? " — " : ": ";
                        return new String[]{speaker + cleanSep + bodyHit.translation, layerName(bodyHit.layer)};
                    }
                }
            }
            return null;
        }

        LookupResult resolve(String rawText) {
            if (rawText == null) return LookupResult.miss();
            String trimmed = rawText.trim();
            if (trimmed.isEmpty()) return LookupResult.miss();

            String[] whole = matchSingleLine(trimmed);
            if (whole != null) return LookupResult.full(whole[0], whole[1]);

            if (!trimmed.contains("\n")) return LookupResult.miss();

            String[] rawLines = trimmed.split("\\r?\\n");
            ArrayList<String> nonEmpty = new ArrayList<>(rawLines.length);
            for (String r : rawLines) {
                String t = r.trim();
                if (!t.isEmpty()) nonEmpty.add(t);
            }
            if (nonEmpty.size() < 2) return LookupResult.miss();

            // Also try joining wrapped subtitle lines into one sentence before splitting as menu items.
            String joinedSpace = joinWithSpaces(nonEmpty);
            String[] joinedHit = matchSingleLine(joinedSpace);
            if (joinedHit != null) return LookupResult.full(joinedHit[0], joinedHit[1]);

            String[] originals = nonEmpty.toArray(new String[0]);
            String[] resolved = new String[originals.length];
            ArrayList<Integer> missing = new ArrayList<>();
            int matchedCount = 0;

            for (int i = 0; i < originals.length; i++) {
                String[] lineHit = matchSingleLine(originals[i]);
                if (lineHit != null) {
                    resolved[i] = lineHit[0];
                    matchedCount++;
                } else {
                    missing.add(i);
                }
            }

            if (missing.isEmpty()) {
                StringBuilder out = new StringBuilder();
                for (int i = 0; i < resolved.length; i++) {
                    if (i > 0) out.append('\n');
                    out.append(resolved[i]);
                }
                return LookupResult.full(out.toString(), "multi");
            }

            if (matchedCount > 0 && isIndependentMenuBlock(originals)) {
                int[] missIdx = new int[missing.size()];
                for (int i = 0; i < missing.size(); i++) missIdx[i] = missing.get(i);
                return LookupResult.partial(originals, resolved, missIdx);
            }

            return LookupResult.miss();
        }

        private static String layerName(int layer) {
            switch (layer) {
                case 0: return "imported";
                case 1: return "bundled";
                case 2: return "learned";
                default: return "common";
            }
        }
    }

    private static final class LoadedGame {
        final String gameId;
        final String gameTitle;
        final String datasetTitle;
        final int bundledCount;
        final int commonCount;
        final LinkedHashMap<String, String> imported;
        final LinkedHashMap<String, String> learned;
        final Matcher matcher;

        LoadedGame(String gameId, String gameTitle, String datasetTitle, int bundledCount, int commonCount,
                   LinkedHashMap<String, String> imported, LinkedHashMap<String, String> learned, Matcher matcher) {
            this.gameId = gameId;
            this.gameTitle = gameTitle;
            this.datasetTitle = datasetTitle;
            this.bundledCount = bundledCount;
            this.commonCount = commonCount;
            this.imported = imported;
            this.learned = learned;
            this.matcher = matcher;
        }
    }

    static boolean isEnabled(Context ctx) {
        return ctx == null || SettingsPanel.prefs(ctx).getBoolean(PREF_ENABLED, true);
    }

    static boolean isAutoLearnEnabled(Context ctx) {
        return ctx == null || SettingsPanel.prefs(ctx).getBoolean(PREF_AUTO_LEARN, true);
    }

    static void recordAiCall() {
        SESSION_AI_CALLS.incrementAndGet();
    }

    static void preload(Context ctx, String gameId) {
        if (ctx == null) return;
        final Context app = ctx.getApplicationContext();
        final String gid = normalizeGameId(gameId);
        IO_POOL.execute(() -> {
            try {
                getOrLoad(app, gid);
                CommunityPack.schedule(app,gid,SettingsPanel.prefs(app).getString("title."+gid,gid),false);
            } catch (Exception ignored) {
            }
        });
    }

    static synchronized boolean isLoaded(String gameId) {
        return activeGame != null && normalizeGameId(gameId).equals(activeKey);
    }

    static File importedDbFile(Context ctx, String gameId) {
        return userFile(ctx.getApplicationContext(), normalizeGameId(gameId), "imported.db");
    }

    static long importedCount(Context ctx, String gameId) {
        if (ctx == null) return 0L;
        Context app = ctx.getApplicationContext();
        String gid = normalizeGameId(gameId);
        return readImported(app, gid).size() + LargeDatasetStore.count(importedDbFile(app, gid));
    }

    private static String lookupLargeSingle(File dbFile, String text) {
        if (text == null) return null;
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return null;
        String norm = TextDedupe.normalize(trimmed);
        if (!norm.isEmpty()) {
            String hit = LargeDatasetStore.lookupNormalized(dbFile, norm);
            if (hit != null && !hit.isEmpty()) return hit;
        }
        java.util.regex.Matcher sm = SPEAKER_PREFIX.matcher(trimmed);
        if (sm.matches()) {
            String bodyNorm = TextDedupe.normalize(sm.group(3));
            String hit = LargeDatasetStore.lookupNormalized(dbFile, bodyNorm);
            if (hit != null && !hit.isEmpty()) return sm.group(1).trim() + ": " + hit;
        }
        java.util.regex.Matcher nm = NUMBERED_PREFIX.matcher(trimmed);
        if (nm.matches()) {
            String bodyNorm = TextDedupe.normalize(nm.group(2));
            String hit = LargeDatasetStore.lookupNormalized(dbFile, bodyNorm);
            if (hit != null && !hit.isEmpty()) return nm.group(1) + hit;
        }
        return null;
    }

    private static String lookupLargeDb(File dbFile, String rawText) {
        if (dbFile == null || !dbFile.isFile() || rawText == null) return null;
        // 1. Direct full-text hit
        String direct = lookupLargeSingle(dbFile, rawText);
        if (direct != null) return direct;
        // 2. Multi-line OCR subtitle: try joined wrapped line, then line-by-line
        if (rawText.indexOf('\n') >= 0) {
            String joined = rawText.replaceAll("\\s*\\r?\\n\\s*", " ").trim();
            String joinedHit = lookupLargeSingle(dbFile, joined);
            if (joinedHit != null) return joinedHit;
            String[] lines = rawText.split("\\r?\\n");
            StringBuilder out = new StringBuilder();
            int hitCount = 0;
            for (String line : lines) {
                String t = line.trim();
                if (t.isEmpty()) continue;
                String lh = lookupLargeSingle(dbFile, t);
                if (lh == null) return null;
                if (out.length() > 0) out.append('\n');
                out.append(lh);
                hitCount++;
            }
            if (hitCount > 0) return out.toString();
        }
        return null;
    }

    static LookupResult lookup(Context ctx, String gameId, String rawText) {
        if (ctx == null || rawText == null || rawText.trim().isEmpty() || !isEnabled(ctx)) {
            return LookupResult.miss();
        }
        Context app = ctx.getApplicationContext();
        String gid = normalizeGameId(gameId);
        File dbFile = importedDbFile(app, gid);
        if (dbFile.isFile()) {
            String largeHit = lookupLargeDb(dbFile, rawText);
            if (largeHit != null) {
                SESSION_DB_HITS.incrementAndGet();
                return LookupResult.full(largeHit, "imported");
            }
        }
        LoadedGame loaded = getOrLoad(app, gid);
        LookupResult res = loaded.matcher.resolve(rawText);
        File shared=CommunityPack.local(app,gid);
        if(!res.fullHit&&shared.isFile()){
            String value=lookupLargeDb(shared,rawText);
            if(value!=null)res=LookupResult.full(value,"community");
        }
        if (!res.fullHit && (dbFile.isFile()||shared.isFile()) && rawText.contains("\n")) {
            String[] lines=rawText.trim().split("\\r?\\n");
            String[] resolved=new String[lines.length];
            int[] missing=new int[lines.length];
            int n=0,hits=0;
            for(int j=0;j<lines.length;j++){
                String line=lines[j].trim();
                if(line.isEmpty()){resolved[j]="";continue;}
                String local=lookupLargeSingle(dbFile,line);
                if(local==null&&shared.isFile())local=lookupLargeSingle(shared,line);
                if(local==null){
                    LookupResult fallback=loaded.matcher.resolve(line);
                    if(fallback.fullHit)local=fallback.text;
                }
                if(local==null)missing[n++]=j;
                else {resolved[j]=local;hits++;}
            }
            if(hits>0)res=n==0?LookupResult.full(String.join("\n",resolved),"mixed"):
                LookupResult.partial(lines,resolved,Arrays.copyOf(missing,n));
        }
        if (res.fullHit) {
            SESSION_DB_HITS.incrementAndGet();
        } else if (res.partialHit) {
            SESSION_PARTIAL_HITS.incrementAndGet();
        }
        return res;
    }

    static void learn(Context ctx, String gameId, String source, String translation) {
        if (ctx == null || !isAutoLearnEnabled(ctx)) return;
        if (source == null || translation == null) return;
        final String src = source.trim();
        final String vi = translation.trim();
        if (src.isEmpty() || vi.isEmpty() || src.length() > 600 || vi.length() > 900) return;
        if (TextDedupe.sameSubtitle(src, vi)) return;
        final Context app = ctx.getApplicationContext();
        final String gid = normalizeGameId(gameId);
        IO_POOL.execute(() -> learnSync(app, gid, src, vi));
    }

    private static synchronized void learnSync(Context app, String gameId, String src, String vi) {
        try {
            LoadedGame loaded = getOrLoad(app, gameId);
            if (loaded.imported.containsKey(src)) return;
            String prev = loaded.learned.get(src);
            if (vi.equals(prev)) return;
            loaded.learned.put(src, vi);
            while (loaded.learned.size() > MAX_LEARNED_PER_GAME) {
                Iterator<String> it = loaded.learned.keySet().iterator();
                if (!it.hasNext()) break;
                it.next();
                it.remove();
            }
            loaded.matcher.add(src, vi, 2);
            writeMapFile(userFile(app, gameId, "learned.json"), loaded.learned);
        } catch (Exception ignored) {
        }
    }

    static synchronized boolean hasDedicatedDataset(Context ctx, String gameId, String gameTitle) {
        if (ctx == null) return false;
        Context app = ctx.getApplicationContext();
        String gid = normalizeGameId(gameId);
        if (userFile(app, gid, "imported.json").isFile() || importedDbFile(app, gid).isFile()) return true;
        JSONObject entry = findManifestEntry(app, gid, gameTitle);
        if (entry != null) return true;
        Map<String, Map<String, String>> menus = loadGameMenus(app);
        return menus.containsKey(gid);
    }

    static synchronized Stats stats(Context ctx, String gameId) {
        Context app = ctx.getApplicationContext();
        String gid = normalizeGameId(gameId);
        LoadedGame loaded = getOrLoad(app, gid);
        long dbCount = LargeDatasetStore.count(importedDbFile(app, gid));
        int totalImported = (int) Math.min(Integer.MAX_VALUE, (long) loaded.imported.size() + dbCount);
        return new Stats(
                gid,
                loaded.gameTitle,
                loaded.datasetTitle,
                loaded.bundledCount,
                loaded.commonCount,
                totalImported,
                loaded.learned.size(),
                SESSION_DB_HITS.get(),
                SESSION_PARTIAL_HITS.get(),
                SESSION_AI_CALLS.get()
        );
    }

    static LargeDatasetStore.ImportStats importLargeFromUri(
            Context ctx,
            String gameId,
            Uri uri,
            boolean overwrite,
            long totalBytes,
            LargeDatasetStore.ProgressListener progress
    ) throws IOException {
        Context app = ctx.getApplicationContext();
        String gid = normalizeGameId(gameId);
        File dbFile = importedDbFile(app, gid);
        LargeDatasetStore.ImportStats result;
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Không mở được tệp đã chọn");
            result = LargeDatasetStore.importStream(dbFile, in, overwrite, totalBytes, progress);
        }
        synchronized (GameDatabase.class) {
            if (overwrite) {
                File jsonFile = userFile(app, gid, "imported.json");
                if (jsonFile.exists()) jsonFile.delete();
            }
            if (gid.equals(activeKey)) activeGame = null;
            SettingsPanel.prefs(app).edit().putLong(PREF_UPDATED_AT, System.currentTimeMillis()).apply();
        }
        return result;
    }

    static synchronized ParseResult parseFromUri(Context ctx, Uri uri, String displayName) throws IOException {
        Context app = ctx.getApplicationContext();
        String raw;
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Không mở được tệp đã chọn");
            raw = readStream(in, MAX_IN_MEMORY_BYTES);
        }
        ParseResult parsed = parseDataset(raw, displayName);
        if (parsed.entries.isEmpty()) {
            if (parsed.skippedNoSource > 0) {
                throw new IOException("Tệp có " + parsed.skippedNoSource + " dòng tiếng Việt nhưng chưa có cột câu gốc (source/en) để khớp.");
            }
            throw new IOException("Không tìm thấy cặp dịch hợp lệ trong tệp.");
        }
        return parsed;
    }

    static synchronized boolean hasImported(Context ctx, String gameId) {
        return importedCount(ctx, gameId) > 0;
    }

    static synchronized LinkedHashMap<String, String> readImported(Context ctx, String gameId) {
        if (ctx == null) return new LinkedHashMap<>();
        return readMapFile(userFile(ctx.getApplicationContext(), normalizeGameId(gameId), "imported.json"));
    }

    static synchronized int saveImported(Context ctx, String gameId, Map<String, String> entries, boolean overwrite) throws IOException {
        Context app = ctx.getApplicationContext();
        String gid = normalizeGameId(gameId);
        if (overwrite) LargeDatasetStore.delete(importedDbFile(app, gid));
        LinkedHashMap<String, String> target = overwrite ? new LinkedHashMap<>() : readMapFile(userFile(app, gid, "imported.json"));
        target.putAll(entries);
        writeMapFile(userFile(app, gid, "imported.json"), target);
        if (gid.equals(activeKey)) activeGame = null;
        SettingsPanel.prefs(app).edit().putLong(PREF_UPDATED_AT, System.currentTimeMillis()).apply();
        getOrLoad(app, gid);
        return target.size();
    }

    static synchronized ParseResult importFromUri(Context ctx, String gameId, Uri uri, String displayName) throws IOException {
        return importFromUri(ctx, gameId, uri, displayName, false);
    }

    static synchronized ParseResult importFromUri(Context ctx, String gameId, Uri uri, String displayName, boolean overwrite) throws IOException {
        ParseResult parsed = parseFromUri(ctx, uri, displayName);
        saveImported(ctx, gameId, parsed.entries, overwrite);
        return parsed;
    }

    static synchronized String resolveSlug(Context ctx, String gameId, String gameTitle) {
        Context app = ctx.getApplicationContext();
        String gid = normalizeGameId(gameId);
        JSONObject entry = findManifestEntry(app, gid, gameTitle);
        if (entry != null) {
            String slug = entry.optString("slug", "").trim();
            if (!slug.isEmpty()) return slug;
        }
        return slugifyTitle(gameTitle, gid);
    }

    static String slugifyTitle(String title, String fallbackId) {
        String base = (title != null && !title.trim().isEmpty()) ? title.trim() : normalizeGameId(fallbackId);
        String ascii = java.text.Normalizer.normalize(base, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd').replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (ascii.isEmpty()) ascii = sanitizeFolderName(fallbackId).toLowerCase(Locale.ROOT);
        if (ascii.length() > 48) ascii = ascii.substring(0, 48).replaceAll("_+$", "");
        return ascii.isEmpty() ? "custom_game" : ascii;
    }

    static String buildLocalizationPayload(String slug, String title, Map<String, String> entries) throws IOException {
        try {
            JSONObject root = new JSONObject();
            root.put("game", slug);
            root.put("title", title == null || title.trim().isEmpty() ? slug : title.trim());
            root.put("language", "vi");
            JSONObject map = new JSONObject();
            for (Map.Entry<String, String> kv : entries.entrySet()) {
                if (kv.getKey() != null && kv.getValue() != null) {
                    String k = kv.getKey().trim(), v = kv.getValue().trim();
                    if (!k.isEmpty() && !v.isEmpty()) map.put(k, v);
                }
            }
            root.put("entries", map);
            return root.toString(2) + "\n";
        } catch (org.json.JSONException e) {
            throw new IOException(e);
        }
    }

    static String updateManifestJson(String manifestRaw, String slug, String gameId, String gameTitle, int entryCount) throws IOException {
        try {
            JSONObject manifest = (manifestRaw == null || manifestRaw.trim().isEmpty())
                    ? new JSONObject()
                    : new JSONObject(manifestRaw);
            if (!manifest.has("version")) manifest.put("version", 1);
            manifest.put("datasetVersion", manifest.optInt("datasetVersion", 1) + 1);
            if (!manifest.has("common")) manifest.put("common", "common/localization_vi.json");
            JSONArray games = manifest.optJSONArray("games");
            if (games == null) {
                games = new JSONArray();
                manifest.put("games", games);
            }
            String relFile = slug + "/localization_vi.json";
            String cleanTitle = (gameTitle == null || gameTitle.trim().isEmpty()) ? slug : gameTitle.trim();
            JSONObject found = null;
            for (int i = 0; i < games.length(); i++) {
                JSONObject item = games.optJSONObject(i);
                if (item != null && slug.equalsIgnoreCase(item.optString("slug", ""))) {
                    found = item;
                    break;
                }
            }
            if (found == null) {
                found = new JSONObject();
                found.put("slug", slug);
                found.put("title", cleanTitle);
                JSONArray ids = new JSONArray();
                if (gameId != null && !gameId.trim().isEmpty() && !"default".equals(gameId)) ids.put(gameId.trim());
                if (!slug.equals(gameId)) ids.put(slug);
                found.put("ids", ids);
                JSONArray aliases = new JSONArray();
                aliases.put(cleanTitle.toLowerCase(Locale.ROOT));
                found.put("aliases", aliases);
                found.put("file", relFile);
                found.put("count", entryCount);
                found.put("datasetVersion", 1);
                games.put(found);
            } else {
                if (found.optString("title", "").isEmpty()) found.put("title", cleanTitle);
                found.put("file", relFile);
                found.put("count", entryCount);
                found.put("datasetVersion", found.optInt("datasetVersion", 1) + 1);
                if (gameId != null && !gameId.trim().isEmpty() && !"default".equals(gameId)) {
                    JSONArray ids = found.optJSONArray("ids");
                    if (ids == null) {
                        ids = new JSONArray();
                        found.put("ids", ids);
                    }
                    boolean hasId = false;
                    for (int j = 0; j < ids.length(); j++) {
                        if (gameId.trim().equalsIgnoreCase(ids.optString(j, ""))) {
                            hasId = true;
                            break;
                        }
                    }
                    if (!hasId) ids.put(gameId.trim());
                }
            }
            return manifest.toString(2) + "\n";
        } catch (org.json.JSONException e) {
            throw new IOException(e);
        }
    }

    static synchronized void clearLearned(Context ctx, String gameId) {
        Context app = ctx.getApplicationContext();
        String gid = normalizeGameId(gameId);
        File f = userFile(app, gid, "learned.json");
        if (f.exists()) f.delete();
        if (gid.equals(activeKey)) activeGame = null;
        SettingsPanel.prefs(app).edit().putLong(PREF_UPDATED_AT, System.currentTimeMillis()).apply();
    }

    static synchronized void clearImported(Context ctx, String gameId) {
        Context app = ctx.getApplicationContext();
        String gid = normalizeGameId(gameId);
        File f = userFile(app, gid, "imported.json");
        if (f.exists()) f.delete();
        LargeDatasetStore.delete(importedDbFile(app, gid));
        if (gid.equals(activeKey)) activeGame = null;
        SettingsPanel.prefs(app).edit().putLong(PREF_UPDATED_AT, System.currentTimeMillis()).apply();
    }

    private static synchronized LoadedGame getOrLoad(Context app, String gameId) {
        if (activeGame != null && gameId.equals(activeKey)) {
            return activeGame;
        }
        SharedPreferences prefs = SettingsPanel.prefs(app);
        String title = prefs.getString("title." + gameId,
                gameId.equals(prefs.getString("game", "default")) ? prefs.getString("gameTitle", gameId) : gameId);

        Matcher matcher = new Matcher();
        LinkedHashMap<String, String> imported = readMapFile(userFile(app, gameId, "imported.json"));
        matcher.addAll(imported, 0);

        LinkedHashMap<String, String> bundled = new LinkedHashMap<>();
        String datasetTitle = "";
        JSONObject manifestEntry = findManifestEntry(app, gameId, title);
        if (manifestEntry != null) {
            datasetTitle = manifestEntry.optString("title", "");
            String rel = manifestEntry.optString("file", "");
            if (!rel.isEmpty()) {
                loadAssetDatasetEntries(app, "game_datasets/" + rel, bundled);
            }
        }
        Map<String, Map<String, String>> menus = loadGameMenus(app);
        Map<String, String> menuEntries = menus.get(gameId);
        if (menuEntries != null) {
            for (Map.Entry<String, String> kv : menuEntries.entrySet()) {
                if (!bundled.containsKey(kv.getKey())) bundled.put(kv.getKey(), kv.getValue());
            }
        }
        matcher.addAll(bundled, 1);

        LinkedHashMap<String, String> learned = readMapFile(userFile(app, gameId, "learned.json"));
        matcher.addAll(learned, 2);

        Map<String, String> common = loadCommonDataset(app);
        matcher.addAll(common, 3);

        activeKey = gameId;
        activeGame = new LoadedGame(gameId, title, datasetTitle, bundled.size(), common.size(), imported, learned, matcher);
        return activeGame;
    }

    private static JSONObject loadManifest(Context app) {
        if (cachedManifest != null) return cachedManifest;
        try (InputStream in = app.getAssets().open("game_datasets/manifest.json")) {
            cachedManifest = new JSONObject(readStream(in, 1024 * 1024));
        } catch (Exception e) {
            cachedManifest = new JSONObject();
        }
        return cachedManifest;
    }

    private static JSONObject findManifestEntry(Context app, String gameId, String gameTitle) {
        JSONObject manifest = loadManifest(app);
        JSONArray games = manifest.optJSONArray("games");
        if (games == null) return null;
        String lowerId = gameId == null ? "" : gameId.trim().toLowerCase(Locale.ROOT);
        String lowerTitle = gameTitle == null ? "" : gameTitle.trim().toLowerCase(Locale.ROOT);

        for (int i = 0; i < games.length(); i++) {
            JSONObject g = games.optJSONObject(i);
            if (g == null) continue;
            if (lowerId.equals(g.optString("slug", "").toLowerCase(Locale.ROOT))) return g;
            JSONArray ids = g.optJSONArray("ids");
            if (ids != null) {
                for (int j = 0; j < ids.length(); j++) {
                    if (lowerId.equals(ids.optString(j, "").toLowerCase(Locale.ROOT))) return g;
                }
            }
        }
        if (!lowerTitle.isEmpty()) {
            for (int i = 0; i < games.length(); i++) {
                JSONObject g = games.optJSONObject(i);
                if (g == null) continue;
                String t = g.optString("title", "").toLowerCase(Locale.ROOT);
                if (!t.isEmpty() && (lowerTitle.equals(t) || lowerTitle.contains(t))) return g;
                JSONArray aliases = g.optJSONArray("aliases");
                if (aliases != null) {
                    for (int j = 0; j < aliases.length(); j++) {
                        String alias = aliases.optString(j, "").toLowerCase(Locale.ROOT);
                        if (!alias.isEmpty() && lowerTitle.contains(alias)) return g;
                    }
                }
            }
        }
        return null;
    }

    private static Map<String, String> loadCommonDataset(Context app) {
        if (cachedCommon != null) return cachedCommon;
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        JSONObject manifest = loadManifest(app);
        String rel = manifest.optString("common", "common/localization_vi.json");
        loadAssetDatasetEntries(app, "game_datasets/" + rel, out);
        cachedCommon = out;
        return cachedCommon;
    }

    private static Map<String, Map<String, String>> loadGameMenus(Context app) {
        if (cachedGameMenus != null) return cachedGameMenus;
        HashMap<String, Map<String, String>> out = new HashMap<>();
        try (InputStream in = app.getAssets().open("games.json")) {
            JSONArray arr = new JSONArray(readStream(in, 2 * 1024 * 1024));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject g = arr.optJSONObject(i);
                if (g == null) continue;
                String id = g.optString("id", "");
                JSONObject menu = g.optJSONObject("menu");
                if (id.isEmpty() || menu == null) continue;
                LinkedHashMap<String, String> map = new LinkedHashMap<>();
                for (Iterator<String> it = menu.keys(); it.hasNext(); ) {
                    String k = it.next();
                    String v = menu.optString(k, "").trim();
                    if (!k.trim().isEmpty() && !v.isEmpty()) map.put(k.trim(), v);
                }
                if (!map.isEmpty()) out.put(id, map);
            }
        } catch (Exception ignored) {
        }
        cachedGameMenus = out;
        return cachedGameMenus;
    }

    private static void loadAssetDatasetEntries(Context app, String assetPath, Map<String, String> target) {
        try (InputStream in = app.getAssets().open(assetPath)) {
            String raw = readStream(in, 4 * 1024 * 1024);
            ParseResult parsed = parseDataset(raw, assetPath);
            target.putAll(parsed.entries);
        } catch (Exception ignored) {
        }
    }

    private static File userFile(Context app, String gameId, String fileName) {
        String safe = sanitizeFolderName(gameId);
        File dir = new File(new File(app.getFilesDir(), "game_datasets"), safe);
        return new File(dir, fileName);
    }

    private static LinkedHashMap<String, String> readMapFile(File file) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        if (file == null || !file.isFile()) return out;
        try (InputStream in = new FileInputStream(file)) {
            String raw = readStream(in, MAX_IN_MEMORY_BYTES);
            JSONObject obj = new JSONObject(raw);
            JSONObject entries = obj.optJSONObject("entries");
            JSONObject src = entries != null ? entries : obj;
            for (Iterator<String> it = src.keys(); it.hasNext(); ) {
                String k = it.next();
                String v = src.optString(k, "").trim();
                if (!k.trim().isEmpty() && !v.isEmpty()) out.put(k, v);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void writeMapFile(File file, Map<String, String> entries) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Không tạo được thư mục lưu từ điển");
        }
        try {
            JSONObject obj = new JSONObject();
            JSONObject map = new JSONObject();
            for (Map.Entry<String, String> kv : entries.entrySet()) {
                map.put(kv.getKey(), kv.getValue());
            }
            obj.put("entries", map);
            File tmp = new File(parent, file.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(obj.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (file.exists()) file.delete();
            if (!tmp.renameTo(file)) {
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(obj.toString().getBytes(StandardCharsets.UTF_8));
                }
                tmp.delete();
            }
        } catch (org.json.JSONException e) {
            throw new IOException(e);
        }
    }

    private static String readStream(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            if (out.size() + n > maxBytes) throw new IOException("Tệp vượt quá giới hạn " + (maxBytes / (1024 * 1024)) + " MB");
            out.write(buf, 0, n);
        }
        return out.toString("UTF-8");
    }

    static String sanitizeFolderName(String id) {
        String s = id == null ? "default" : id.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        if (s.isEmpty()) return "default";
        return s.length() > 64 ? s.substring(0, 64) : s;
    }

    static String normalizeGameId(String id) {
        String s = id == null ? "" : id.trim();
        return s.isEmpty() ? "default" : s;
    }

    static String normalizeWords(String text) {
        if (text == null) return "";
        String s = text.trim()
                .replace('\u2019', '\'')
                .replace('\u2018', '\'')
                .replace('\u201C', '"')
                .replace('\u201D', '"')
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(s.length());
        boolean lastSpace = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '\'' || c == '+') {
                sb.append(c);
                lastSpace = false;
            } else if (!lastSpace) {
                sb.append(' ');
                lastSpace = true;
            }
        }
        int len = sb.length();
        while (len > 0 && sb.charAt(len - 1) == ' ') len--;
        return sb.substring(0, len);
    }

    private static String digitsOnly(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') sb.append(c);
        }
        return sb.toString();
    }

    private static String joinWithSpaces(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append(' ');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    private static boolean isIndependentMenuBlock(String[] lines) {
        if (lines == null || lines.length < 2) return false;
        int numbered = 0;
        int totalLen = 0;
        for (String line : lines) {
            if (NUMBERED_PREFIX.matcher(line).matches()) numbered++;
            totalLen += line.length();
            if (TRAILING_CONTINUATION.matcher(line.trim()).find()) return false;
        }
        if (numbered >= 2) return true;
        int avg = totalLen / lines.length;
        return avg <= 42;
    }

    private static int editDistanceBounded(String a, String b, int limit) {
        int la = a.length();
        int lb = b.length();
        int[] prev = new int[lb + 1];
        int[] curr = new int[lb + 1];
        for (int j = 0; j <= lb; j++) prev[j] = j;
        for (int i = 1; i <= la; i++) {
            curr[0] = i;
            int rowMin = curr[0];
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= lb; j++) {
                int cost = ca == b.charAt(j - 1) ? 0 : 1;
                int v = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                curr[j] = v;
                if (v < rowMin) rowMin = v;
            }
            if (rowMin > limit) return limit + 1;
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[lb];
    }

    /** Parses .json, .csv, .tsv, .po, or key=value / key|value .txt localization datasets. */
    static ParseResult parseDataset(String rawInput, String fileName) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        if (rawInput == null) return new ParseResult(out, 0, "empty");
        String raw = rawInput.startsWith("\uFEFF") ? rawInput.substring(1) : rawInput;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return new ParseResult(out, 0, "empty");

        String lowerName = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            int[] skipped = {0};
            try {
                if (trimmed.startsWith("[")) {
                    parseJsonArray(new JSONArray(trimmed), out, skipped);
                    return new ParseResult(out, skipped[0], "json");
                }
                JSONObject root = new JSONObject(trimmed);
                for (String wrapper : new String[]{"entries", "strings", "translations", "data", "items", "localization"}) {
                    Object child = root.opt(wrapper);
                    if (child instanceof JSONArray) {
                        parseJsonArray((JSONArray) child, out, skipped);
                        return new ParseResult(out, skipped[0], "json");
                    }
                    if (child instanceof JSONObject) {
                        parseJsonObject((JSONObject) child, out, skipped, false);
                        return new ParseResult(out, skipped[0], "json");
                    }
                }
                parseJsonObject(root, out, skipped, true);
                return new ParseResult(out, skipped[0], "json");
            } catch (Exception ignored) {
                // Fall through to text parsers if malformed JSON
            }
        }

        if (lowerName.endsWith(".po") || (trimmed.contains("msgid \"") && trimmed.contains("msgstr \""))) {
            parsePo(trimmed, out);
            return new ParseResult(out, 0, "po");
        }

        if (lowerName.endsWith(".csv")) {
            parseCsv(trimmed, out);
            return new ParseResult(out, 0, "csv");
        }

        // Auto-detect TSV / pipe / equals / CSV
        parseDelimitedLines(trimmed, out);
        return new ParseResult(out, 0, lowerName.endsWith(".tsv") ? "tsv" : "txt");
    }

    private static void parseJsonArray(JSONArray arr, Map<String, String> out, int[] skipped) {
        for (int i = 0; i < arr.length(); i++) {
            Object item = arr.opt(i);
            if (item instanceof JSONObject) {
                JSONObject o = (JSONObject) item;
                String src = firstString(o, SOURCE_FIELDS);
                String vi = firstString(o, TARGET_FIELDS);
                if (!src.isEmpty() && !vi.isEmpty()) {
                    out.put(src, vi);
                } else if (src.isEmpty() && !vi.isEmpty()) {
                    skipped[0]++;
                }
            } else if (item instanceof JSONArray) {
                JSONArray pair = (JSONArray) item;
                if (pair.length() >= 2) {
                    String src = pair.optString(0, "").trim();
                    String vi = pair.optString(1, "").trim();
                    if (!src.isEmpty() && !vi.isEmpty()) out.put(src, vi);
                }
            }
        }
    }

    private static void parseJsonObject(JSONObject obj, Map<String, String> out, int[] skipped, boolean skipMeta) {
        for (Iterator<String> it = obj.keys(); it.hasNext(); ) {
            String key = it.next();
            if (skipMeta && METADATA_KEYS.contains(key.toLowerCase(Locale.ROOT))) continue;
            Object val = obj.opt(key);
            if (val instanceof String) {
                String k = key.trim();
                String v = ((String) val).trim();
                if (!k.isEmpty() && !v.isEmpty()) out.put(k, v);
            } else if (val instanceof JSONObject) {
                JSONObject nested = (JSONObject) val;
                String src = firstString(nested, SOURCE_FIELDS);
                String vi = firstString(nested, TARGET_FIELDS);
                if (!src.isEmpty() && !vi.isEmpty()) out.put(src, vi);
                else if (src.isEmpty() && !vi.isEmpty()) skipped[0]++;
            }
        }
    }

    private static String firstString(JSONObject obj, String[] keys) {
        for (String k : keys) {
            if (!obj.has(k) || obj.isNull(k)) continue;
            Object v = obj.opt(k);
            if (v instanceof String) {
                String s = ((String) v).trim();
                if (!s.isEmpty()) return s;
            }
        }
        return "";
    }

    private static void parsePo(String raw, Map<String, String> out) {
        StringBuilder msgid = new StringBuilder();
        StringBuilder msgstr = new StringBuilder();
        int mode = 0; // 1 = msgid, 2 = msgstr
        String[] lines = raw.split("\\r?\\n");
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                flushPo(msgid, msgstr, out);
                mode = 0;
                continue;
            }
            if (t.startsWith("msgid ")) {
                flushPo(msgid, msgstr, out);
                mode = 1;
                msgid.append(unquotePo(t.substring(6).trim()));
            } else if (t.startsWith("msgstr ")) {
                mode = 2;
                msgstr.append(unquotePo(t.substring(7).trim()));
            } else if (t.startsWith("\"") && t.endsWith("\"")) {
                if (mode == 1) msgid.append(unquotePo(t));
                else if (mode == 2) msgstr.append(unquotePo(t));
            }
        }
        flushPo(msgid, msgstr, out);
    }

    private static void flushPo(StringBuilder msgid, StringBuilder msgstr, Map<String, String> out) {
        String k = msgid.toString().trim();
        String v = msgstr.toString().trim();
        if (!k.isEmpty() && !v.isEmpty()) out.put(k, v);
        msgid.setLength(0);
        msgstr.setLength(0);
    }

    private static String unquotePo(String s) {
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1);
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                if (next == 'n') sb.append('\n');
                else if (next == 't') sb.append('\t');
                else sb.append(next);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static void parseCsv(String raw, Map<String, String> out) {
        String[] lines = raw.split("\\r?\\n");
        for (int idx = 0; idx < lines.length; idx++) {
            String line = lines[idx].trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            ArrayList<String> cols = splitCsvRow(line);
            if (cols.size() < 2) continue;
            String k = cols.get(0).trim();
            String v = cols.get(1).trim();
            if (idx == 0 && isHeaderPair(k, v)) continue;
            if (!k.isEmpty() && !v.isEmpty()) out.put(k, v);
        }
    }

    private static ArrayList<String> splitCsvRow(String row) {
        ArrayList<String> cols = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < row.length(); i++) {
            char c = row.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < row.length() && row.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(c);
                }
            } else {
                if (c == '"') inQuotes = true;
                else if (c == ',') {
                    cols.add(cur.toString());
                    cur.setLength(0);
                } else {
                    cur.append(c);
                }
            }
        }
        cols.add(cur.toString());
        return cols;
    }

    private static void parseDelimitedLines(String raw, Map<String, String> out) {
        String[] lines = raw.split("\\r?\\n");
        for (int idx = 0; idx < lines.length; idx++) {
            String line = lines[idx].trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
            int sep = line.indexOf('\t');
            if (sep <= 0) sep = line.indexOf(" | ");
            if (sep <= 0) sep = line.indexOf('|');
            if (sep <= 0) sep = line.indexOf('=');
            if (sep > 0) {
                int step = line.startsWith(" | ", sep) ? 3 : 1;
                String k = line.substring(0, sep).trim();
                String v = line.substring(sep + step).trim();
                if (idx == 0 && isHeaderPair(k, v)) continue;
                if (!k.isEmpty() && !v.isEmpty()) out.put(k, v);
            } else if (line.contains(",")) {
                ArrayList<String> cols = splitCsvRow(line);
                if (cols.size() >= 2) {
                    String k = cols.get(0).trim();
                    String v = cols.get(1).trim();
                    if (idx == 0 && isHeaderPair(k, v)) continue;
                    if (!k.isEmpty() && !v.isEmpty()) out.put(k, v);
                }
            }
        }
    }

    private static boolean isHeaderPair(String k, String v) {
        String a = k.toLowerCase(Locale.ROOT);
        String b = v.toLowerCase(Locale.ROOT);
        return (a.equals("source") || a.equals("en") || a.equals("english") || a.equals("original") || a.equals("key"))
                && (b.equals("vi") || b.equals("vietnamese") || b.equals("target") || b.equals("translation") || b.equals("value"));
    }
}
