package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.util.ArrayList;

/**
 * Offline TTS engine manager for HGH Translator.
 * Priority:
 *  0 = Sherpa-ONNX / Piper Vietnamese (uses filesDir/sherpa-onnx/model.onnx + tokens.txt when present,
 *      otherwise falls back cleanly to system vi-VN TTS).
 *  1 = VieNeu v3 Nano/Turbo (uses configured HTTPS endpoint in ViNeu, falls back to local TTS on timeout/error).
 *  2 = System vi-VN TextToSpeech.
 */
final class OfflineSpeech {
    static final int ENGINE_SHERPA = 0;
    static final int ENGINE_VIENEU = 1;
    static final int ENGINE_SYSTEM = 2;
    static final int ENGINE_CLOUD = 3;

    static final String[] REGIONS = {"Tất cả", "Miền Bắc", "Miền Trung", "Miền Nam"};
    static final String[] REGION_PREFIXES = {"", "Bắc · ", "Trung · ", "Nam · "};

    static final String[] SHERPA_VOICES = {
        "Bắc · Minh Quân (Nam)",
        "Bắc · Mai Anh (Nữ)",
        "Bắc · Anh Khôi (Nam)",
        "Bắc · Quỳnh Anh (Nữ)",
        "Trung · Quang Sơn (Nam)",
        "Trung · Ngọc Trân (Nữ)",
        "Nam · Minh Triết (Nam)",
        "Nam · Kim Thanh (Nữ)",
        "Nam · Thái Sơn (Nam)",
        "Nam · Mỹ Duyên (Nữ)"
    };
    static final float[] SHERPA_PITCH = {
        0.86f, 1.14f, 0.90f, 1.18f,
        0.84f, 1.11f,
        0.82f, 1.16f, 0.88f, 1.12f
    };
    static float selectedSherpaPitch(Context context) {
        int idx = SettingsPanel.prefs(context).getInt("sherpaVoice", 0);
        if (idx < 0 || idx >= SHERPA_PITCH.length) idx = 0;
        return SHERPA_PITCH[idx];
    }

    static String[] filterByRegion(String[] all, int regionIndex) {
        if (regionIndex <= 0 || regionIndex >= REGION_PREFIXES.length) return all;
        String prefix = REGION_PREFIXES[regionIndex];
        ArrayList<String> out = new ArrayList<>();
        for (String item : all) {
            if (item.startsWith(prefix)) out.add(item);
        }
        return out.isEmpty() ? all : out.toArray(new String[0]);
    }

    interface DownloadCallback {
        void onProgress(String message);
        void onDone(boolean ok, String message);
    }

    static final String MODEL_BASE_URL =
        "https://huggingface.co/csukuangfj/vits-piper-vi_VN-vais1000-medium/resolve/main/";
    static final String ESPEAK_ZIP_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/espeak-ng-data.zip";
    static final String MODEL_NAME = "vits-piper-vi_VN-vais1000-medium (~63 MB)";
    private static final String[][] MODEL_FILES = {
        {"tokens.txt", "tokens.txt"},
        {"vi_VN-vais1000-medium.onnx.json", "model.onnx.json"},
        {"vi_VN-vais1000-medium.onnx", "model.onnx"}
    };

    static File modelDir(Context context) {
        return new File(context.getFilesDir(), "sherpa-onnx");
    }

    static boolean hasEspeakData(Context context) {
        File data = new File(modelDir(context), "espeak-ng-data");
        return data.isDirectory() && new File(data, "phontab").isFile();
    }

    static boolean hasSherpaModel(Context context) {
        File dir = modelDir(context);
        File onnx = new File(dir, "model.onnx");
        File tokens = new File(dir, "tokens.txt");
        return onnx.isFile() && onnx.length() > 1_000_000L && tokens.isFile() && tokens.length() > 0L;
    }

    static long modelBytes(Context context) {
        File dir = modelDir(context);
        File onnx = new File(dir, "model.onnx");
        return onnx.isFile() ? onnx.length() : 0L;
    }

    private static java.net.HttpURLConnection openWithRedirects(String urlStr) throws java.io.IOException {
        int redirects = 0;
        while (true) {
            java.net.URL current = new java.net.URL(urlStr);
            if (!"https".equalsIgnoreCase(current.getProtocol())) {
                throw new java.io.IOException("Chỉ cho phép tải qua HTTPS");
            }
            java.net.HttpURLConnection conn = (java.net.HttpURLConnection) current.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            conn.setRequestProperty("User-Agent", "HGH");
            int code = conn.getResponseCode();
            if ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308) && redirects < 6) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) throw new java.io.IOException("Redirect thiếu địa chỉ");
                urlStr = new java.net.URL(current, loc).toString();
                redirects++;
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new java.io.IOException("HTTP " + code);
            }
            return conn;
        }
    }

    private static void unzipEspeak(File zipFile, File destDir) throws java.io.IOException {
        String basePath = destDir.getCanonicalPath() + File.separator;
        byte[] buf = new byte[16384];
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new java.io.FileInputStream(zipFile))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                File out = new File(destDir, entry.getName());
                if (!out.getCanonicalPath().startsWith(basePath)) {
                    throw new java.io.IOException("Đường dẫn nén không hợp lệ");
                }
                if (entry.isDirectory()) {
                    out.mkdirs();
                } else {
                    File parent = out.getParentFile();
                    if (parent != null) parent.mkdirs();
                    try (java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) {
                        int n;
                        while ((n = zis.read(buf)) != -1) fos.write(buf, 0, n);
                    }
                }
                zis.closeEntry();
            }
        }
    }

    static void downloadModel(Context context, DownloadCallback cb) {
        new Thread(() -> {
            File dir = modelDir(context);
            if (!dir.exists() && !dir.mkdirs()) {
                cb.onDone(false, "Không tạo được thư mục lưu model.");
                return;
            }
            for (String[] pair : MODEL_FILES) {
                String remoteName = pair[0];
                String localName = pair[1];
                File target = new File(dir, localName);
                File part = new File(dir, localName + ".part");
                cb.onProgress("Đang tải " + localName + "...");
                java.net.HttpURLConnection conn = null;
                try {
                    conn = openWithRedirects(MODEL_BASE_URL + remoteName);
                    long total = conn.getContentLengthLong();
                    long done = 0L;
                    int lastPct = -1;
                    byte[] buf = new byte[32768];
                    try (java.io.InputStream in = conn.getInputStream();
                         java.io.FileOutputStream out = new java.io.FileOutputStream(part)) {
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            out.write(buf, 0, n);
                            done += n;
                            if (total > 0) {
                                int pct = (int) ((done * 100L) / total);
                                if (pct != lastPct && (pct % 5 == 0 || pct == 100)) {
                                    lastPct = pct;
                                    cb.onProgress("Đang tải " + localName + " · " + pct + "% (" + (done / (1024 * 1024)) + "/" + (total / (1024 * 1024)) + " MB)");
                                }
                            } else if (done % (1024 * 1024) < 32768) {
                                cb.onProgress("Đang tải " + localName + " · " + (done / (1024 * 1024)) + " MB");
                            }
                        }
                        out.flush();
                    }
                    long minSize = "model.onnx".equals(localName) ? 1_000_000L : 1L;
                    if (part.length() < minSize) {
                        part.delete();
                        throw new java.io.IOException("Tệp " + localName + " tải về không đầy đủ.");
                    }
                    if (target.exists()) target.delete();
                    if (!part.renameTo(target)) {
                        throw new java.io.IOException("Không lưu được " + localName);
                    }
                } catch (Exception e) {
                    if (part.exists()) part.delete();
                    cb.onDone(false, "Lỗi tải " + localName + ": " + e.getMessage());
                    return;
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
            if (!hasEspeakData(context)) {
                File zipPart = new File(dir, "espeak-ng-data.zip.part");
                java.net.HttpURLConnection conn = null;
                try {
                    cb.onProgress("Đang tải dữ liệu phiên âm espeak-ng-data.zip...");
                    conn = openWithRedirects(ESPEAK_ZIP_URL);
                    byte[] buf = new byte[32768];
                    try (java.io.InputStream in = conn.getInputStream();
                         java.io.FileOutputStream out = new java.io.FileOutputStream(zipPart)) {
                        int n;
                        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                        out.flush();
                    }
                    cb.onProgress("Đang giải nén espeak-ng-data...");
                    unzipEspeak(zipPart, dir);
                } catch (Exception e) {
                    cb.onDone(false, "Lỗi tải/giải nén espeak-ng-data: " + e.getMessage());
                    return;
                } finally {
                    if (conn != null) conn.disconnect();
                    if (zipPart.exists()) zipPart.delete();
                }
            }
            cb.onDone(true, "Đã nạp đủ model.onnx, tokens.txt, model.onnx.json & espeak-ng-data (" + (modelBytes(context) / (1024 * 1024)) + " MB).");
        }, "sherpa-model-dl").start();
    }

    static int selectedEngine(Context context) {
        SharedPreferences prefs = SettingsPanel.prefs(context);
        int engine = prefs.getInt("offlineTtsEngine", ENGINE_SHERPA);
        return Math.max(ENGINE_SHERPA, Math.min(ENGINE_CLOUD, engine));
    }

    static String selectedSherpaVoice(Context context) {
        SharedPreferences prefs = SettingsPanel.prefs(context);
        int idx = prefs.getInt("sherpaVoice", 0);
        if (idx < 0 || idx >= SHERPA_VOICES.length) idx = 0;
        return SHERPA_VOICES[idx];
    }

    static int indexOf(String[] list, String value) {
        for (int i = 0; i < list.length; i++) {
            if (list[i].equals(value)) return i;
        }
        return 0;
    }

    static String statusSummary(Context context) {
        int engine = selectedEngine(context);
        if (engine == ENGINE_CLOUD) {
            return CloudVoice.summary(context);
        }
        if (engine == ENGINE_VIENEU) {
            return ViNeu.url(context).isEmpty()
                ? "VieNeu / Edge-TTS đã bật · chưa nhập URL (đang dùng dự phòng vi-VN)"
                : "VieNeu v3 / Edge-TTS đang bật";
        }
        if (engine == ENGINE_SHERPA) {
            boolean hasModel = hasSherpaModel(context);
            boolean hasNative = SherpaRuntime.isAvailable();
            if (hasModel && hasNative) {
                return "Sherpa-ONNX đang chạy offline (" + (modelBytes(context) / (1024 * 1024)) + " MB)";
            }
            if (hasModel) {
                return "Sherpa-ONNX: đã tải model (" + (modelBytes(context) / (1024 * 1024)) + " MB) · chờ runtime native";
            }
            return "Sherpa-ONNX: chưa tải model · tạm dùng giọng hệ thống vi-VN";
        }
        return "Đang dùng giọng hệ thống (vi-VN)";
    }
}
