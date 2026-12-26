package vn.hgh;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Streaming JSON / JSONL parser and on-disk SQLite store supporting huge datasets
 * up to 1 TB with constant O(1) RAM during import and sub-millisecond indexed OCR lookup.
 */
final class LargeDatasetStore {
    static final long MAX_IMPORT_BYTES = 1024L * 1024L * 1024L * 1024L; // 1 TB
    static final long STREAMING_THRESHOLD_BYTES = 16L * 1024L * 1024L; // 16 MB
    private static final int BATCH_SIZE = 5000;
    private static final int MAX_STRING_CHARS = 16384;
    private static final int PREFIX_LEN = 12;

    private static final Set<String> METADATA_KEYS = new HashSet<>(Arrays.asList(
            "game", "slug", "id", "title", "name", "language", "lang",
            "version", "author", "description", "source_lang", "target_lang"
    ));
    private static final Set<String> SOURCE_FIELDS = new HashSet<>(Arrays.asList(
            "source", "en", "original", "src", "english", "text_en", "msgid", "origin", "key_text"
    ));
    private static final Set<String> TARGET_FIELDS = new HashSet<>(Arrays.asList(
            "vi", "target", "translation", "vietnamese", "text_vi", "msgstr", "translated", "text"
    ));

    interface EntryConsumer {
        void accept(String source, String target);
    }

    interface ProgressListener {
        void onProgress(long importedEntries, long bytesRead, long totalBytes);
        boolean isCancelled();
    }

    static final class ImportStats {
        final long importedCount;
        final long totalInDb;
        final long skippedNoSource;
        final long bytesRead;

        ImportStats(long importedCount, long totalInDb, long skippedNoSource, long bytesRead) {
            this.importedCount = importedCount;
            this.totalInDb = totalInDb;
            this.skippedNoSource = skippedNoSource;
            this.bytesRead = bytesRead;
        }
    }

    private static final Object DB_LOCK = new Object();
    private static String cachedDbPath = "";
    private static SQLiteDatabase cachedReadDb;
    private static boolean cachedHasPrefixIndex;
    private static final LinkedHashMap<String, String> HOT_CACHE = new LinkedHashMap<String, String>(512, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 512;
        }
    };

    static String prefixKey(String norm) {
        if (norm == null) return "";
        return norm.length() <= PREFIX_LEN ? norm : norm.substring(0, PREFIX_LEN);
    }

    static void closeCached() {
        synchronized (DB_LOCK) {
            if (cachedReadDb != null) {
                try { cachedReadDb.close(); } catch (Exception ignored) {}
                cachedReadDb = null;
            }
            cachedDbPath = "";
            cachedHasPrefixIndex = false;
            HOT_CACHE.clear();
        }
    }

    static void delete(File dbFile) {
        if (dbFile == null) return;
        synchronized (DB_LOCK) {
            if (dbFile.getAbsolutePath().equals(cachedDbPath)) closeCached();
        }
        dbFile.delete();
        new File(dbFile.getAbsolutePath() + "-wal").delete();
        new File(dbFile.getAbsolutePath() + "-shm").delete();
        new File(dbFile.getAbsolutePath() + "-journal").delete();
    }

    static long count(File dbFile) {
        if (dbFile == null || !dbFile.isFile()) return 0L;
        synchronized (DB_LOCK) {
            SQLiteDatabase db = openReadOnlyLocked(dbFile);
            if (db == null) return 0L;
            try (Cursor c=db.rawQuery("SELECT total FROM import_stats WHERE id=1",null)){
                if(c.moveToFirst())return c.getLong(0);
            }catch(Exception legacy){}
            try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM entries", null)) {
                return c.moveToFirst() ? c.getLong(0) : 0L;
            } catch (Exception ignored) {
                return 0L;
            }
        }
    }

    static String lookupNormalized(File dbFile, String normKey) {
        if (dbFile == null || !dbFile.isFile() || normKey == null || normKey.isEmpty()) return null;
        synchronized (DB_LOCK) {
            SQLiteDatabase db = openReadOnlyLocked(dbFile);
            if (db == null) return null;
            String cacheKey = cachedDbPath + "\n" + normKey;
            if (HOT_CACHE.containsKey(cacheKey)) {
                String val = HOT_CACHE.get(cacheKey);
                return val.isEmpty() ? null : val;
            }
            // 1. Exact B-tree PRIMARY KEY lookup (O(log N), < 0.1 ms even at 1 TB)
            try (Cursor c = db.rawQuery("SELECT tgt FROM entries WHERE norm = ? LIMIT 1", new String[]{normKey})) {
                if (c.moveToFirst()) {
                    String hit = c.getString(0);
                    HOT_CACHE.put(cacheKey, hit == null ? "" : hit);
                    return hit;
                }
            } catch (Exception ignored) {
            }
            // 2. Indexed prefix + length fuzzy lookup for minor OCR typos (no table scan!)
            if (cachedHasPrefixIndex && normKey.length() >= 8) {
                String pfx = prefixKey(normKey);
                int minLen = Math.max(4, normKey.length() - 4);
                int maxLen = normKey.length() + 4;
                String best = null;
                double bestScore = 0.85;
                try (Cursor c = db.rawQuery(
                        "SELECT norm, tgt FROM entries WHERE pfx = ? AND len BETWEEN ? AND ? LIMIT 16",
                        new String[]{pfx, String.valueOf(minLen), String.valueOf(maxLen)})) {
                    while (c.moveToNext()) {
                        String candNorm = c.getString(0);
                        String candTgt = c.getString(1);
                        double sim = ocrSimilarity(normKey, candNorm);
                        if(sim==bestScore && best!=null && !best.equals(candTgt))best=null;
                        if (sim > bestScore) {
                            bestScore = sim;
                            best = candTgt;
                        }
                    }
                } catch (Exception ignored) {
                }
                if (best != null && !best.isEmpty()) {
                    HOT_CACHE.put(cacheKey, best);
                    return best;
                }
            }
            HOT_CACHE.put(cacheKey, "");
            return null;
        }
    }

    static double ocrSimilarity(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return 0.0;
        if (a.equals(b)) return 1.0;
        if(!a.replaceAll("[^0-9]","").equals(b.replaceAll("[^0-9]",""))&&(!Character.isLetter(a.charAt(a.length()-1))||!Character.isLetter(b.charAt(b.length()-1))))return 0;
        int n = a.length(), m = b.length();
        int maxLen = Math.max(n, m);
        if (Math.abs(n - m) > Math.max(4, maxLen / 5)) return 0.0;
        if (maxLen > 180) {
            // Fast token-overlap fallback for very long paragraphs
            String[] ta = a.split(" ");
            String[] tb = b.split(" ");
            Set<String> setA = new HashSet<>(Arrays.asList(ta));
            int shared = 0;
            for (String w : tb) if (setA.contains(w)) shared++;
            return (2.0 * shared) / (ta.length + tb.length);
        }
        int[] prev = new int[m + 1];
        int[] curr = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;
        for (int i = 1; i <= n; i++) {
            curr[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev; prev = curr; curr = tmp;
        }
        return 1.0 - ((double) prev[m] / (double) maxLen);
    }

    private static SQLiteDatabase openReadOnlyLocked(File dbFile) {
        String path = dbFile.getAbsolutePath();
        if (cachedReadDb != null && cachedReadDb.isOpen() && path.equals(cachedDbPath)) {
            return cachedReadDb;
        }
        closeCached();
        try {
            SQLiteDatabase db = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY);
            try {
                db.rawQuery("PRAGMA cache_size=-16000", null).close();
                db.rawQuery("PRAGMA mmap_size=67108864", null).close();
            } catch (Exception ignored) {}
            boolean hasPfx = false;
            try (Cursor c = db.rawQuery("PRAGMA table_info(entries)", null)) {
                while (c.moveToNext()) {
                    if ("pfx".equalsIgnoreCase(c.getString(1))) { hasPfx = true; break; }
                }
            } catch (Exception ignored) {}
            cachedReadDb = db;
            cachedDbPath = path;
            cachedHasPrefixIndex = hasPfx;
            return cachedReadDb;
        } catch (Exception ignored) {
            return null;
        }
    }

    static ImportStats importStream(
            File dbFile,
            InputStream rawStream,
            boolean overwrite,
            long totalBytes,
            ProgressListener progress
    ) throws IOException {
        if (totalBytes > MAX_IMPORT_BYTES) {
            throw new IOException("Tệp vượt quá giới hạn tối đa 1 TB.");
        }
        File parent = dbFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Không tạo được thư mục lưu cơ sở dữ liệu.");
        }
        synchronized (DB_LOCK) {
            closeCached();
            if (overwrite) delete(dbFile);
        }

        CountingInputStream counting = new CountingInputStream(rawStream, MAX_IMPORT_BYTES);
        SQLiteDatabase db = null;
        long[] imported = {0L};
        long[] skippedNoSource = {0L};
        long[] inBatch = {0L};
        long[] lastReportAt = {0L};

        try {
            db = SQLiteDatabase.openOrCreateDatabase(dbFile, null);
            // journal_mode returns a row. execSQL rejects it with SQLITE_OK on Android.
            db.enableWriteAheadLogging();
            // Avoid an unbounded sort in memory for large imports. Maintain the index
            // within each transaction, including when a previously interrupted import resumes.
            db.execSQL("PRAGMA temp_store=FILE");
            db.execSQL("PRAGMA cache_size=-16000");
            db.execSQL("CREATE TABLE IF NOT EXISTS entries (norm TEXT PRIMARY KEY, pfx TEXT NOT NULL DEFAULT '', len INTEGER NOT NULL DEFAULT 0, src TEXT NOT NULL, tgt TEXT NOT NULL)");
            // Upgrade legacy schema if pfx/len columns were missing
            boolean hasPfx = false;
            try (Cursor c = db.rawQuery("PRAGMA table_info(entries)", null)) {
                while (c.moveToNext()) if ("pfx".equalsIgnoreCase(c.getString(1))) { hasPfx = true; break; }
            }
            if (!hasPfx) {
                db.execSQL("ALTER TABLE entries ADD COLUMN pfx TEXT NOT NULL DEFAULT ''");
                db.execSQL("ALTER TABLE entries ADD COLUMN len INTEGER NOT NULL DEFAULT 0");
            }

            db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_pfx_len ON entries(pfx, len)");
            db.execSQL("CREATE TABLE IF NOT EXISTS import_stats(id INTEGER PRIMARY KEY,total INTEGER)");
            db.execSQL("DELETE FROM import_stats");
            final SQLiteDatabase writeDb = db;
            final SQLiteStatement insertStmt = writeDb.compileStatement(
                    "INSERT OR REPLACE INTO entries (norm, pfx, len, src, tgt) VALUES (?, ?, ?, ?, ?)"
            );
            writeDb.beginTransactionNonExclusive();
            try {
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(counting, StandardCharsets.UTF_8), 65536);
                streamParseJson(reader, (src, tgt) -> {
                    if (src == null || tgt == null) {
                        skippedNoSource[0]++;
                        return;
                    }
                    String k = src.trim();
                    String v = tgt.trim();
                    if (k.isEmpty() || v.isEmpty()) {
                        if (!v.isEmpty()) skippedNoSource[0]++;
                        return;
                    }
                    String norm = TextDedupe.normalize(k);
                    if (norm.isEmpty()) return;
                    insertStmt.clearBindings();
                    insertStmt.bindString(1, norm);
                    insertStmt.bindString(2, prefixKey(norm));
                    insertStmt.bindLong(3, norm.length());
                    insertStmt.bindString(4, k);
                    insertStmt.bindString(5, v);
                    insertStmt.executeInsert();
                    imported[0]++;
                    inBatch[0]++;
                    if (inBatch[0] >= BATCH_SIZE) {
                        writeDb.setTransactionSuccessful();
                        writeDb.endTransaction();
                        writeDb.beginTransactionNonExclusive();
                        inBatch[0] = 0;
                        if (progress != null) {
                            long now = System.currentTimeMillis();
                            if (now - lastReportAt[0] >= 250L) {
                                lastReportAt[0] = now;
                                progress.onProgress(imported[0], counting.bytesRead, totalBytes);
                            }
                        }
                    }
                }, progress);
                writeDb.setTransactionSuccessful();
            } finally {
                writeDb.endTransaction();
                insertStmt.close();
            }
            if (imported[0] == 0L) {
                throw new IOException(skippedNoSource[0] > 0
                        ? "Tệp có " + skippedNoSource[0] + " dòng tiếng Việt nhưng chưa có câu gốc (source/en)."
                        : "Không tìm thấy cặp dịch hợp lệ trong tệp JSON.");
            }
            long totalInDb = imported[0];
            // The downloader ignores totals. Never rescan the whole DB after each shard.
            if(!dbFile.getName().equals("community.db")){
                try(Cursor c=writeDb.rawQuery("SELECT COUNT(*) FROM entries",null)){
                    if(c.moveToFirst())totalInDb=c.getLong(0);
                }
                writeDb.execSQL("INSERT OR REPLACE INTO import_stats VALUES(1,?)",new Object[]{totalInDb});
            }
            closeCached();
            if (progress != null) progress.onProgress(imported[0], counting.bytesRead, totalBytes);
            return new ImportStats(imported[0], totalInDb, skippedNoSource[0], counting.bytesRead);
        } catch (IOException e) {
            if (overwrite && imported[0] == 0L) delete(dbFile);
            throw e;
        } finally {
            if (db != null) {
                try { db.close(); } catch (Exception ignored) {}
            }
        }
    }

    /**
     * Pure-Java O(1)-RAM streaming JSON & JSONL parser.
     * Supports:
     * 1) { "entries": { "en": "vi", ... } } (or "translations"/"strings"/"data")
     * 2) Flat { "en": "vi", ... }
     * 3) Top-level or nested array [ { "source"/"en": "...", "vi"/"target": "..." }, ... ]
     * 4) JSONL / NDJSON (one JSON object per line)
     */
    static void streamParseJson(Reader rawReader, EntryConsumer consumer, ProgressListener progress) throws IOException {
        JsonScanner sc = new JsonScanner(rawReader);
        int ch = sc.skipWs(true);
        if (ch == -1) return;
        if (ch == '[') {
            sc.read();
            parseEntryArray(sc, consumer, progress);
            return;
        }
        if (ch == '{') {
            // Could be a single root JSON object OR JSONL (multiple objects back-to-back)
            while (ch == '{') {
                checkCancel(progress);
                sc.read();
                parseRootOrRowObject(sc, consumer, progress);
                ch = sc.skipWs(false);
                if (ch == ',') { sc.read(); ch = sc.skipWs(false); }
            }
            return;
        }
        throw new IOException("Tệp lớn chỉ hỗ trợ định dạng JSON / JSONL hợp lệ.");
    }

    private static void parseRootOrRowObject(JsonScanner sc, EntryConsumer consumer, ProgressListener progress) throws IOException {
        int ch = sc.skipWs(false);
        if (ch == '}') { sc.read(); return; }
        String rowSource = null, rowTarget = null;
        boolean sawStructuredField = false;
        int fieldCount = 0;
        while (ch != -1 && ch != '}') {
            checkCancel(progress);
            if (ch != '"') throw new IOException("Cú pháp JSON không hợp lệ (thiếu tên khóa).");
            String key = sc.readString();
            ch = sc.skipWs(false);
            if (ch != ':') throw new IOException("Cú pháp JSON không hợp lệ (thiếu dấu ':').");
            sc.read();
            ch = sc.skipWs(false);
            if (ch == '{') {
                sc.read();
                parseKeyValueObject(sc, consumer, progress);
                sawStructuredField = true;
            } else if (ch == '[') {
                sc.read();
                parseEntryArray(sc, consumer, progress);
                sawStructuredField = true;
            } else if (ch == '"') {
                String val = sc.readString();
                String low = key.toLowerCase(Locale.ROOT);
                if (SOURCE_FIELDS.contains(low)) {
                    if (rowSource == null || rowSource.isEmpty()) rowSource = val;
                } else if (TARGET_FIELDS.contains(low)) {
                    if (rowTarget == null || rowTarget.isEmpty()) rowTarget = val;
                } else if (!METADATA_KEYS.contains(low)) {
                    consumer.accept(key, val);
                }
            } else {
                sc.skipValue();
            }
            fieldCount++;
            ch = sc.skipWs(false);
            if (ch == ',') {
                sc.read();
                ch = sc.skipWs(false);
            } else if (ch == '}') {
                sc.read();
                break;
            }
        }
        if (!sawStructuredField && (rowSource != null || rowTarget != null)) {
            consumer.accept(rowSource, rowTarget);
        } else if (fieldCount == 0 && ch == '}') {
            sc.read();
        }
    }

    private static void parseKeyValueObject(JsonScanner sc, EntryConsumer consumer, ProgressListener progress) throws IOException {
        int ch = sc.skipWs(false);
        if (ch == '}') { sc.read(); return; }
        while (ch != -1 && ch != '}') {
            checkCancel(progress);
            if (ch != '"') throw new IOException("Cú pháp JSON không hợp lệ trong object.");
            String key = sc.readString();
            ch = sc.skipWs(false);
            if (ch != ':') throw new IOException("Thiếu dấu ':' trong JSON.");
            sc.read();
            ch = sc.skipWs(false);
            if (ch == '"') {
                String val = sc.readString();
                if (!METADATA_KEYS.contains(key.toLowerCase(Locale.ROOT))) {
                    consumer.accept(key, val);
                }
            } else if (ch == '{') {
                sc.read();
                parseRowObject(sc, consumer, progress);
            } else if (ch == '[') {
                sc.read();
                parseEntryArray(sc, consumer, progress);
            } else {
                sc.skipValue();
            }
            ch = sc.skipWs(false);
            if (ch == ',') {
                sc.read();
                ch = sc.skipWs(false);
            } else if (ch == '}') {
                sc.read();
                break;
            }
        }
    }

    private static void parseEntryArray(JsonScanner sc, EntryConsumer consumer, ProgressListener progress) throws IOException {
        int ch = sc.skipWs(false);
        if (ch == ']') { sc.read(); return; }
        while (ch != -1 && ch != ']') {
            checkCancel(progress);
            if (ch == '{') {
                sc.read();
                parseRowObject(sc, consumer, progress);
            } else if (ch == '[') {
                sc.read();
                parsePairArray(sc, consumer);
            } else {
                sc.skipValue();
            }
            ch = sc.skipWs(false);
            if (ch == ',') {
                sc.read();
                ch = sc.skipWs(false);
            } else if (ch == ']') {
                sc.read();
                break;
            }
        }
    }

    private static void parsePairArray(JsonScanner sc, EntryConsumer consumer) throws IOException {
        String first = null, second = null;
        int idx = 0;
        int ch = sc.skipWs(false);
        while (ch != -1 && ch != ']') {
            if (ch == '"') {
                String v = sc.readString();
                if (idx == 0) first = v;
                else if (idx == 1) second = v;
            } else {
                sc.skipValue();
            }
            idx++;
            ch = sc.skipWs(false);
            if (ch == ',') { sc.read(); ch = sc.skipWs(false); }
            else if (ch == ']') { sc.read(); break; }
        }
        if (first != null && second != null) consumer.accept(first, second);
    }

    private static void parseRowObject(JsonScanner sc, EntryConsumer consumer, ProgressListener progress) throws IOException {
        String src = null, tgt = null;
        int ch = sc.skipWs(false);
        if (ch == '}') { sc.read(); return; }
        while (ch != -1 && ch != '}') {
            checkCancel(progress);
            if (ch != '"') throw new IOException("Cú pháp JSON không hợp lệ trong mục mảng.");
            String key = sc.readString();
            ch = sc.skipWs(false);
            if (ch != ':') throw new IOException("Thiếu dấu ':' trong mục mảng.");
            sc.read();
            ch = sc.skipWs(false);
            if (ch == '"') {
                String val = sc.readString();
                String low = key.toLowerCase(Locale.ROOT);
                if (SOURCE_FIELDS.contains(low)) {
                    if (src == null || src.isEmpty()) src = val;
                } else if (TARGET_FIELDS.contains(low)) {
                    if (tgt == null || tgt.isEmpty()) tgt = val;
                }
            } else {
                sc.skipValue();
            }
            ch = sc.skipWs(false);
            if (ch == ',') { sc.read(); ch = sc.skipWs(false); }
            else if (ch == '}') { sc.read(); break; }
        }
        if (src != null || tgt != null) consumer.accept(src, tgt);
    }

    private static void checkCancel(ProgressListener progress) throws IOException {
        if (progress != null && progress.isCancelled()) {
            throw new IOException("Đã hủy nhập dữ liệu.");
        }
    }

    private static final class CountingInputStream extends FilterInputStream {
        private final long limit;
        long bytesRead;

        CountingInputStream(InputStream in, long limit) {
            super(in);
            this.limit = limit;
        }

        @Override public int read() throws IOException {
            int b = super.read();
            if (b != -1) addBytes(1);
            return b;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) addBytes(n);
            return n;
        }

        private void addBytes(long n) throws IOException {
            bytesRead += n;
            if (bytesRead > limit) {
                throw new IOException("Tệp vượt quá giới hạn tối đa 1 TB.");
            }
        }
    }

    private static final class JsonScanner {
        private final Reader reader;
        private int peeked = -2;
        private final char[] buffer = new char[32768];
        private int position, limit;

        JsonScanner(Reader reader) {
            this.reader = reader;
        }

        int peek() throws IOException {
            if (peeked == -2) {
                if (position >= limit) {
                    limit = reader.read(buffer, 0, buffer.length);
                    position = 0;
                    if (limit < 0) return peeked = -1;
                }
                peeked = buffer[position++];
            }
            return peeked;
        }

        int read() throws IOException {
            int c = peek();
            peeked = -2;
            return c;
        }

        int skipWs(boolean stripBom) throws IOException {
            int c = peek();
            if (stripBom && c == 0xFEFF) {
                read();
                c = peek();
            }
            while (c == ' ' || c == '\n' || c == '\r' || c == '\t') {
                read();
                c = peek();
            }
            return c;
        }

        String readString() throws IOException {
            int quote = read();
            if (quote != '"') throw new IOException("Thiếu dấu ngoặc kép mở chuỗi JSON.");
            StringBuilder sb = new StringBuilder(64);
            while (true) {
                int c = read();
                if (c == -1) throw new IOException("Chuỗi JSON chưa được đóng.");
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    int esc = read();
                    if (esc == -1) throw new IOException("Ký tự escape JSON không hoàn chỉnh.");
                    switch (esc) {
                        case '"': appendCapped(sb, '"'); break;
                        case '\\': appendCapped(sb, '\\'); break;
                        case '/': appendCapped(sb, '/'); break;
                        case 'b': appendCapped(sb, '\b'); break;
                        case 'f': appendCapped(sb, '\f'); break;
                        case 'n': appendCapped(sb, '\n'); break;
                        case 'r': appendCapped(sb, '\r'); break;
                        case 't': appendCapped(sb, '\t'); break;
                        case 'u': {
                            int code = 0;
                            for (int i = 0; i < 4; i++) {
                                int h = read();
                                int d = Character.digit(h, 16);
                                if (d < 0) throw new IOException("Mã Unicode \\u không hợp lệ.");
                                code = (code << 4) | d;
                            }
                            appendCapped(sb, (char) code);
                            break;
                        }
                        default:
                            appendCapped(sb, (char) esc);
                    }
                } else {
                    appendCapped(sb, (char) c);
                }
            }
        }

        private static void appendCapped(StringBuilder sb, char c) {
            if (sb.length() < MAX_STRING_CHARS) sb.append(c);
        }

        void skipValue() throws IOException {
            int c = skipWs(false);
            if (c == '"') {
                readString();
            } else if (c == '{') {
                read();
                int depth = 1;
                while (depth > 0) {
                    int x = read();
                    if (x == -1) return;
                    if (x == '"') { peeked = '"'; readString(); }
                    else if (x == '{') depth++;
                    else if (x == '}') depth--;
                }
            } else if (c == '[') {
                read();
                int depth = 1;
                while (depth > 0) {
                    int x = read();
                    if (x == -1) return;
                    if (x == '"') { peeked = '"'; readString(); }
                    else if (x == '[') depth++;
                    else if (x == ']') depth--;
                }
            } else {
                while (c != -1 && c != ',' && c != '}' && c != ']' && c != ' ' && c != '\n' && c != '\r' && c != '\t') {
                    read();
                    c = peek();
                }
            }
        }
    }
}
