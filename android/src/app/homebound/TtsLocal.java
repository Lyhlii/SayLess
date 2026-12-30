package app.homebound;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.webkit.JavascriptInterface;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** The Android bridge keeps the existing sherpa JNI types and WAV/MediaPlayer path. */
public class TtsLocal {
    private static final String MODEL_ASSET = "models/tts";
    private static final String[] MODEL_FILES = {
        "zh_CN-xiao_ya-medium.onnx", "tokens.txt", "lexicon.txt",
        "date.fst", "number.fst", "phone.fst"
    };
    private final Context ctx;
    private final LocalReader reader;
    private volatile float speed = 1f;
    private volatile SpeechTone tone = SpeechTone.NORMAL;
    @JavascriptInterface public String style(String v) { tone = SpeechTone.of(v); return "OK"; }

    public TtsLocal(Context c) {
        ctx = c.getApplicationContext();
        reader = new LocalReader(new Model(), new Player(), new ReaderFocus(ctx));
    }

    @JavascriptInterface public boolean ok() { return reader.ready(); }
    @JavascriptInterface public String load() { return reader.warmUp(); }
    @JavascriptInterface public String check() { return reader.status(); }
    @JavascriptInterface public String speak(String text) { return reader.start(text, speed, tone); }
    @JavascriptInterface public String pause() { return reader.pause(true); }
    @JavascriptInterface public String resume() { return reader.pause(false); }
    @JavascriptInterface public String stop() { reader.stop(); return "OK"; }
    @JavascriptInterface public String rate(String v) {
        try { speed = SpeechText.speed(v); return "OK"; }
        catch (Exception e) { return "ERR:RATE"; }
    }
    void foreground(boolean on) { reader.setForeground(on); }
    public void shutdown() { reader.shutdown(); }

    private class Model implements LocalReader.Engine {
        private OfflineTts tts;
        private final File cache = new File(ctx.getCacheDir(), "tts");

        @Override public void load() throws Exception {
            if (tts != null) return;
            if (!cache.isDirectory() && !cache.mkdirs()) throw new java.io.IOException();
            File[] files = cache.listFiles();
            if (files != null) for (File f : files) {
                String name = f.getName();
                if (name.equals("say.wav") || (name.startsWith("read-") && name.endsWith(".wav")
                        && System.currentTimeMillis() - f.lastModified() > 3600000L)) f.delete();
            }
            File dir = ensureModel();
            OfflineTtsVitsModelConfig vits = OfflineTtsVitsModelConfig.builder()
                    .setModel(new File(dir, MODEL_FILES[0]).getAbsolutePath())
                    .setTokens(new File(dir, MODEL_FILES[1]).getAbsolutePath())
                    .setLexicon(new File(dir, MODEL_FILES[2]).getAbsolutePath())
                    .setNoiseScale(.56f).setNoiseScaleW(.58f).build();
            OfflineTtsModelConfig mc = OfflineTtsModelConfig.builder()
                    .setVits(vits).setNumThreads(3).build();
            OfflineTtsConfig config = OfflineTtsConfig.builder()
                    .setModel(mc).setSilenceScale(.35f).build();
            tts = new OfflineTts(config);
        }
        private File ensureModel() throws Exception {
            File dir = new File(ctx.getFilesDir(), "tts-model");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException();
            byte[] buf = new byte[65536];
            for (String name : MODEL_FILES) {
                File out = new File(dir, name);
                try (InputStream in = ctx.getAssets().open(MODEL_ASSET + "/" + name)) {
                    // AssetInputStream.available() is the uncompressed length at offset 0.
                    int size = in.available();
                    if (size > 0 && out.length() == size) continue;
                    File saved = File.createTempFile("tts-", ".part", dir);
                    try {
                        try (FileOutputStream stream = new FileOutputStream(saved)) {
                            int n;
                            while ((n = in.read(buf)) > 0) stream.write(buf, 0, n);
                        }
                        if (saved.length() == 0 || !saved.renameTo(out)) throw new java.io.IOException();
                    } finally { saved.delete(); }
                }
            }
            return dir;
        }
        @Override public File render(String text, float rate, SpeechTone tone) throws Exception {
            GeneratedAudio audio = tts.generate(text, 0, tone.synthesisRate(rate));
            float[] samples = audio == null ? null : audio.getSamples();
            float peak = 0;
            if (samples != null) for (float sample : samples) peak = Math.max(peak, Math.abs(sample));
            if (!(peak > .0001f) || !Float.isFinite(peak)) throw new java.io.IOException("Silent audio");
            int sr = audio.getSampleRate();
            audio = new GeneratedAudio(tone.finish(samples, sr, text, rate), sr);
            File clip = File.createTempFile("read-", ".wav", cache);
            boolean valid = false;
            try {
                valid = audio.save(clip.getAbsolutePath()) && clip.length() >= 1000;
                if (!valid) throw new java.io.IOException("No audio");
                return clip;
            } finally { if (!valid) clip.delete(); }
        }
        @Override public void release() {
            if (tts != null) tts.release();
            tts = null;
        }
    }

    private static class Player implements LocalReader.Output {
        private MediaPlayer active;

        @Override public void open(File clip, final LocalReader.Callback cb) throws Exception {
            final MediaPlayer mp = new MediaPlayer();
            active = mp;
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer who) { if (active == who) cb.prepared(); }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer who) { if (active == who) cb.complete(); }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer who, int what, int extra) {
                    if (active == who) cb.failed();
                    return true;
                }
            });
            mp.setDataSource(clip.getAbsolutePath());
            mp.prepareAsync();
        }
        @Override public void play() { active.start(); }
        @Override public void pause() { active.pause(); }
        @Override public int position() { return active.getCurrentPosition(); }
        @Override public int duration() { return active.getDuration(); }
        @Override public void close() {
            MediaPlayer old = active;
            active = null;
            if (old != null) old.release();
        }
    }

    /**
     * 播一段系统提示音。
     * 用来分清「代码放不出声」和「这台手机根本不出声」。
     */
    @JavascriptInterface
    public String beep() {
        try {
            android.net.Uri uri = android.media.RingtoneManager.getDefaultUri(
                    android.media.RingtoneManager.TYPE_NOTIFICATION);
            if (uri == null) return "ERR:系统没有默认提示音";
            android.media.Ringtone r = android.media.RingtoneManager.getRingtone(ctx, uri);
            if (r == null) return "ERR:拿不到提示音对象";
            r.play();
            return "OK:提示音已开始播放";
        } catch (Throwable e) {
            return "ERR:" + e.getMessage();
        }
    }

    /** 打包进去的试听音频（只放结果，不放可克隆的样本）。 */
    private String demoVoice = null;

    @JavascriptInterface
    public String demoVoice() {
        if (demoVoice != null) return demoVoice;
        try {
            InputStream in = ctx.getAssets().open("demo/voice-demo.mp3");
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            byte[] raw = bos.toByteArray();
            String b64 = android.util.Base64.encodeToString(raw, android.util.Base64.NO_WRAP);
            demoVoice = "data:audio/mpeg;base64," + b64;
            return demoVoice;
        } catch (Throwable e) {
            return "ERR:" + e.getMessage();
        }
    }

    /** 手机现在的媒体音量是多少（0 就是静音）。 */
    @JavascriptInterface
    public String volume() {
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                    ctx.getSystemService(Context.AUDIO_SERVICE);
            int cur = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
            int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
            int mode = am.getRingerMode();
            return "{\"volume\":" + cur + ",\"max\":" + max + ",\"mode\":" + mode + "}";
        } catch (Throwable e) {
            return "{\"error\":\"" + String.valueOf(e.getMessage()).replace("\"", "") + "\"}";
        }
    }
}
