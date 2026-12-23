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
    static final String MODEL_NAME = "vits-piper-vi_VN-vais1000-medium (~63 MB)";
    private static final String[][] MODEL_FILES = {
        {"tokens.txt", "tokens.txt"},
        {"vi_VN-vais1000-medium.onnx.json", "model.onnx.json"},
        {"vi_VN-vais1000-medium.onnx", "model.onnx"}
    };

    static File modelDir(Context context) {
        return new File(context.getFilesDir(), "sherpa-onnx");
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
                    String urlStr = MODEL_BASE_URL + remoteName;
                    int redirects = 0;
                    while (true) {
                        conn = (java.net.HttpURLConnection) new java.net.URL(urlStr).openConnection();
                        conn.setInstanceFollowRedirects(true);
                        conn.setConnectTimeout(15000);
                        conn.setReadTimeout(60000);
                        conn.setRequestProperty("User-Agent", "HGH");
                        int code = conn.getResponseCode();
                        if ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308) && redirects < 6) {
                            String loc = conn.getHeaderField("Location");
                            conn.disconnect();
                            if (loc == null || loc.isEmpty()) {
                                throw new java.io.IOException("Redirect thiếu địa chỉ cho " + localName);
                            }
                            urlStr = loc;
                            redirects++;
                            continue;
                        }
                        if (code < 200 || code >= 300) {
                            throw new java.io.IOException("HTTP " + code + " khi tải " + localName);
                        }
                        break;
                    }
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
            cb.onDone(true, "Đã nạp đủ model.onnx, tokens.txt & model.onnx.json (" + (modelBytes(context) / (1024 * 1024)) + " MB).");
        }, "sherpa-model-dl").start();
    }

    static int selectedEngine(Context context) {
        SharedPreferences prefs = SettingsPanel.prefs(context);
        int engine = prefs.getInt("offlineTtsEngine", ENGINE_SHERPA);
        return Math.max(ENGINE_SHERPA, Math.min(ENGINE_SYSTEM, engine));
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
        if (engine == ENGINE_VIENEU) {
            return ViNeu.url(context).isEmpty()
                ? "VieNeu đã bật · chưa nhập URL (đang dùng dự phòng vi-VN)"
                : "VieNeu v3 Nano/Turbo đang bật";
        }
        if (engine == ENGINE_SHERPA) {
            return hasSherpaModel(context)
                ? "Sherpa-ONNX: đã nạp đầy đủ (" + (modelBytes(context) / (1024 * 1024)) + " MB) · " + selectedSherpaVoice(context)
                : "Sherpa-ONNX: chưa tải model · " + selectedSherpaVoice(context) + " (tự dùng dự phòng vi-VN)";
        }
        return "Đang dùng giọng hệ thống (vi-VN)";
    }
}
