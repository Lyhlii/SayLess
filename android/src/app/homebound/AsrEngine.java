package app.homebound;

import android.content.Context;
import android.util.Log;

import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Native sherpa-onnx worker. Only ever loaded inside the ":asr" process.
 * Uses the official java-api classes so the JNI field names match the .so.
 */
final class AsrEngine {

    private static final String TAG = "SayLessASR";
    private static final String DIR = "asr";
    private static final String[] FILES = {"model.int8.onnx", "tokens.txt"};

    private final Context ctx;
    private final Object lock = new Object();
    private volatile OfflineRecognizer rec = null;
    private volatile String state = "not loaded";

    AsrEngine(Context context) {
        this.ctx = context;
    }

    boolean ready() {
        return rec != null;
    }

    String state() {
        return state;
    }

    String load() {
        synchronized (lock) {
            if (rec != null) return "OK";
            try {
                File dir = ensureModel();
                if (dir == null) return "ERR:" + state;

                OfflineParaformerModelConfig para = OfflineParaformerModelConfig.builder()
                        .setModel(new File(dir, FILES[0]).getAbsolutePath())
                        .build();

                OfflineModelConfig mc = OfflineModelConfig.builder()
                        .setParaformer(para)
                        .setTokens(new File(dir, FILES[1]).getAbsolutePath())
                        .setNumThreads(1)
                        .setDebug(false)
                        .setProvider("cpu")
                        .build();

                OfflineRecognizerConfig cfg = OfflineRecognizerConfig.builder()
                        .setOfflineModelConfig(mc)
                        .setDecodingMethod("greedy_search")
                        .build();

                rec = new OfflineRecognizer(cfg);
                state = "ready";
                return "OK";
            } catch (Throwable e) {
                state = "load failed: " + e.getClass().getSimpleName() + ":" + e.getMessage();
                Log.e(TAG, "load failed", e);
                return "ERR:" + state;
            }
        }
    }

    String recognize(byte[] wav) {
        if (rec == null) {
            String r = load();
            if (!r.equals("OK")) return r;
        }
        try {
            float[] samples = wavToFloat(wav);
            if (samples.length < 1600) return "ERR:too short";

            OfflineStream s = rec.createStream();
            try {
                s.acceptWaveform(samples, 16000);
                rec.decode(s);
                String text = rec.getResult(s).getText();
                return text == null ? "" : text.trim();
            } finally { s.release(); }
        } catch (Throwable e) {
            state = "decode failed: " + e.getClass().getSimpleName() + ":" + e.getMessage();
            Log.e(TAG, "decode failed", e);
            return "ERR:" + state;
        }
    }

    private static float[] wavToFloat(byte[] wav) {
        int off = 0;
        if (wav.length > 44 && wav[0] == 'R' && wav[1] == 'I') {
            for (int i = 12; i < Math.min(wav.length - 8, 200); i++) {
                if (wav[i] == 'd' && wav[i + 1] == 'a' && wav[i + 2] == 't' && wav[i + 3] == 'a') {
                    off = i + 8;
                    break;
                }
            }
        }
        int n = (wav.length - off) / 2;
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            int lo = wav[off + i * 2] & 0xFF;
            int hi = wav[off + i * 2 + 1];
            short v = (short) ((hi << 8) | lo);
            out[i] = v / 32768.0f;
        }
        return out;
    }

    private File ensureModel() {
        File dir = new File(ctx.getFilesDir(), DIR);
        if (!dir.exists()) dir.mkdirs();
        boolean all = true;
        for (String f : FILES) {
            File t = new File(dir, f);
            if (!t.exists() || t.length() == 0) { all = false; break; }
            if (f.endsWith(".onnx") && t.length() < 50L * 1024 * 1024) { all = false; break; }
        }
        if (all) return dir;

        state = "unpacking model";
        try {
            for (String f : FILES) {
                File t = new File(dir, f);
                boolean good = t.exists() && t.length() > 0
                        && (!f.endsWith(".onnx") || t.length() >= 50L * 1024 * 1024);
                if (good) continue;
                if (t.exists()) { try { t.delete(); } catch (Exception ignored) { } }
                InputStream in = ctx.getAssets().open("models/asr/" + f);
                FileOutputStream out = new FileOutputStream(t);
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.close();
                in.close();
            }
            state = "model ready";
            return dir;
        } catch (Throwable e) {
            state = "unpack failed: " + e.getMessage();
            return null;
        }
    }
}

