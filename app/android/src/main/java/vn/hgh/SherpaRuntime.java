package vn.hgh;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Reflection bridge to com.k2fsa.sherpa.onnx.OfflineTts so the app compiles cleanly
 * both with and without the bundled sherpa-onnx.aar native library.
 */
final class SherpaRuntime {
    private static Object ttsInstance;
    private static String loadedDir = "";
    private static Boolean runtimePresent;

    static boolean isAvailable() {
        if (runtimePresent != null) return runtimePresent;
        try {
            Class.forName("com.k2fsa.sherpa.onnx.OfflineTts");
            runtimePresent = true;
        } catch (Throwable ignored) {
            runtimePresent = false;
        }
        return runtimePresent;
    }

    static synchronized boolean ready(Context context) {
        return isAvailable() && OfflineSpeech.hasSherpaModel(context);
    }

    private static synchronized Object ensureTts(Context context) throws Exception {
        File dir = OfflineSpeech.modelDir(context);
        String path = dir.getAbsolutePath();
        if (ttsInstance != null && path.equals(loadedDir)) return ttsInstance;

        File model = new File(dir, "model.onnx");
        File tokens = new File(dir, "tokens.txt");
        File dataDir = new File(dir, "espeak-ng-data");
        if (!model.isFile() || !tokens.isFile()) {
            throw new IllegalStateException("Missing Sherpa-ONNX model files");
        }

        Class<?> vitsCls = Class.forName("com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig");
        Object vitsBuilder = vitsCls.getMethod("builder").invoke(null);
        vitsBuilder.getClass().getMethod("setModel", String.class).invoke(vitsBuilder, model.getAbsolutePath());
        vitsBuilder.getClass().getMethod("setTokens", String.class).invoke(vitsBuilder, tokens.getAbsolutePath());
        if (dataDir.isDirectory()) {
            vitsBuilder.getClass().getMethod("setDataDir", String.class).invoke(vitsBuilder, dataDir.getAbsolutePath());
        }
        Object vits = vitsBuilder.getClass().getMethod("build").invoke(vitsBuilder);

        Class<?> modelCls = Class.forName("com.k2fsa.sherpa.onnx.OfflineTtsModelConfig");
        Object modelBuilder = modelCls.getMethod("builder").invoke(null);
        modelBuilder.getClass().getMethod("setVits", vitsCls).invoke(modelBuilder, vits);
        modelBuilder.getClass().getMethod("setNumThreads", int.class).invoke(modelBuilder, 2);
        modelBuilder.getClass().getMethod("setDebug", boolean.class).invoke(modelBuilder, false);
        Object modelCfg = modelBuilder.getClass().getMethod("build").invoke(modelBuilder);

        Class<?> cfgCls = Class.forName("com.k2fsa.sherpa.onnx.OfflineTtsConfig");
        Object cfgBuilder = cfgCls.getMethod("builder").invoke(null);
        cfgBuilder.getClass().getMethod("setModel", modelCls).invoke(cfgBuilder, modelCfg);
        Object cfg = cfgBuilder.getClass().getMethod("build").invoke(cfgBuilder);

        Class<?> ttsCls = Class.forName("com.k2fsa.sherpa.onnx.OfflineTts");
        Constructor<?> ctor = ttsCls.getConstructor(cfgCls);
        ttsInstance = ctor.newInstance(cfg);
        loadedDir = path;
        return ttsInstance;
    }

    /** Synthesizes text into a 16-bit mono PCM WAV byte array, or returns null on failure. */
    static synchronized byte[] synthesize(Context context, String text, float speed) {
        if (!ready(context) || text == null) return null;
        String clean = text.trim();
        if (clean.isEmpty()) return null;
        try {
            Object tts = ensureTts(context);
            Method gen = tts.getClass().getMethod("generate", String.class, int.class, float.class);
            Object audio = gen.invoke(tts, clean, 0, Math.max(0.5f, Math.min(2.0f, speed)));
            if (audio == null) return null;
            float[] samples = (float[]) audio.getClass().getMethod("getSamples").invoke(audio);
            int sampleRate = (int) audio.getClass().getMethod("getSampleRate").invoke(audio);
            if (samples == null || samples.length == 0 || sampleRate <= 0) return null;
            return toWav(samples, sampleRate);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static byte[] toWav(float[] samples, int sampleRate) {
        int dataSize = samples.length * 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataSize);
        writeAscii(out, "RIFF");
        writeLeInt(out, 36 + dataSize);
        writeAscii(out, "WAVE");
        writeAscii(out, "fmt ");
        writeLeInt(out, 16);
        writeLeShort(out, 1); // PCM
        writeLeShort(out, 1); // mono
        writeLeInt(out, sampleRate);
        writeLeInt(out, sampleRate * 2);
        writeLeShort(out, 2);
        writeLeShort(out, 16);
        writeAscii(out, "data");
        writeLeInt(out, dataSize);
        for (float s : samples) {
            int pcm = Math.max(-32768, Math.min(32767, Math.round(s * 32767f)));
            out.write(pcm & 0xFF);
            out.write((pcm >> 8) & 0xFF);
        }
        return out.toByteArray();
    }

    private static void writeAscii(ByteArrayOutputStream out, String s) {
        for (int i = 0; i < s.length(); i++) out.write((byte) s.charAt(i));
    }

    private static void writeLeShort(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
    }

    private static void writeLeInt(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
        out.write((v >> 16) & 0xFF);
        out.write((v >> 24) & 0xFF);
    }
}
