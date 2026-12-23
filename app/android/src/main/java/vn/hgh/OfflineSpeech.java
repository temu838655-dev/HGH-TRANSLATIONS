package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;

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

    static File modelDir(Context context) {
        return new File(context.getFilesDir(), "sherpa-onnx");
    }

    static boolean hasSherpaModel(Context context) {
        File dir = modelDir(context);
        return new File(dir, "model.onnx").isFile() && new File(dir, "tokens.txt").isFile();
    }

    static int selectedEngine(Context context) {
        SharedPreferences prefs = SettingsPanel.prefs(context);
        int engine = prefs.getInt("offlineTtsEngine", ENGINE_SHERPA);
        return Math.max(ENGINE_SHERPA, Math.min(ENGINE_SYSTEM, engine));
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
                ? "Sherpa-ONNX: đã nạp model.onnx & tokens.txt"
                : "Sherpa-ONNX: sẵn sàng (đang dùng dự phòng vi-VN cho tới khi chép model.onnx vào " + modelDir(context).getName() + "/)";
        }
        return "Đang dùng giọng hệ thống (vi-VN)";
    }
}
