package app.homebound;

import android.app.Activity;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.webkit.JavascriptInterface;

import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** System voices are optional. A read belongs to one generation, even for long answers. */
public class TtsBridge {
    private final Activity act;
    private TextToSpeech tts;
    private volatile boolean ready, chineseOK;
    private String engineName = "", lastError = "", selected = "";
    private Voice defaultVoice;
    private boolean foreground = true;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final SystemReader reader;
    private final SystemReader.Speaker system = new SystemReader.Speaker() {
        public boolean play(String words, String id) {
            return tts != null && tts.speak(words, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS;
        }
        public void stop() { try { if (tts != null) tts.stop(); } catch (Exception ignored) { } }
    };

    public TtsBridge(Activity activity) {
        this.act = activity;
        reader = new SystemReader(system, new ReaderFocus(act));
        try {
            tts = new TextToSpeech(act, new TextToSpeech.OnInitListener() {
                @Override public void onInit(final int status) {
                    new android.os.Handler(act.getMainLooper()).post(new Runnable() {
                        @Override public void run() { init(status); }
                    });
                }
            });
        } catch (Exception e) { lastError = "系统语音无法启动"; }
    }
    private synchronized void init(int status) {
        if (tts == null || status != TextToSpeech.SUCCESS) {
            lastError = "系统语音不可用";
            return;
        }
        try {
            engineName = tts.getDefaultEngine();
            chineseOK = tts.setLanguage(Locale.CHINA) >= 0
                    || tts.setLanguage(Locale.SIMPLIFIED_CHINESE) >= 0;
            defaultVoice = tts.getVoice();
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { event(id, "playing", 0); }
                @Override public void onDone(String id) { event(id, "done", 0); }
                @Override public void onError(String id) { event(id, "error", 0); }
                @Override public void onStop(String id, boolean interrupted) { event(id, "idle", 0); }
                @Override public void onRangeStart(String id, int start, int end, int frame) {
                    event(id, "playing", start);
                }
            });
            ready = true;
        } catch (Exception e) { lastError = "系统语音无法初始化"; }
    }

    // Do not call another TTS binder method from its progress callback.
    private void event(String id, String state, int offset) {
        ui.post(() -> reader.event(id, state, offset));
    }
    @JavascriptInterface public boolean ok() { return ready && tts != null; }
    @JavascriptInterface public synchronized String check() {
        JSONObject s = reader.status();
        try {
            s.put("ready", ready).put("chinese", chineseOK).put("engine", engineName);
            if (!ready) s.put("error", lastError);
        } catch (Exception ignored) {}
        return s.toString();
    }

    private boolean chinese(Voice v) {
        return v != null && v.getLocale() != null && "zh".equalsIgnoreCase(v.getLocale().getLanguage());
    }
    @JavascriptInterface public synchronized String voices() {
        JSONArray list = new JSONArray();
        try {
            Set<Voice> all = ready ? tts.getVoices() : null;
            if (all != null) for (Voice v : all) if (chinese(v)) {
                list.put(new JSONObject().put("name", v.getName()).put("locale", v.getLocale().toLanguageTag())
                        .put("network", v.isNetworkConnectionRequired()));
            }
        } catch (Exception ignored) {}
        return list.toString();
    }

    @JavascriptInterface public synchronized String select(String name) {
        if (!ok()) return "ERR:NOT_READY";
        try {
            if (name == null || name.isEmpty()) {
                if (!selected.isEmpty() && defaultVoice != null) tts.setVoice(defaultVoice);
                selected = "";
                return "OK";
            }
            Set<Voice> all = tts.getVoices();
            if (all != null) for (Voice v : all) {
                if (chinese(v) && name.equals(v.getName()) && tts.setVoice(v) == TextToSpeech.SUCCESS) {
                    selected = name;
                    return "OK";
                }
            }
        } catch (Exception ignored) {}
        return "ERR:VOICE";
    }

    @JavascriptInterface public synchronized String speak(String text) {
        if (!foreground || !ok()) return "ERR:NOT_READY";
        if (!chineseOK && selected.isEmpty()) return "ERR:NOZH";
        return reader.read(text);
    }
    @JavascriptInterface public synchronized String stop() { return reader.stop(); }
    @JavascriptInterface public synchronized String pause() { return reader.pause(); }
    @JavascriptInterface public synchronized String resume() {
        return foreground && ok() ? reader.resume() : "ERR:BACKGROUND";
    }
    @JavascriptInterface public synchronized String rate(String v) {
        try {
            return tts != null && tts.setSpeechRate(SpeechText.speed(v)) == TextToSpeech.SUCCESS ? "OK" : "ERR:RATE";
        } catch (Exception e) { return "ERR:RATE"; }
    }
    synchronized void foreground(boolean on) { foreground = on; if (!on) stop(); }

    /** 打开系统里「安装语音数据」的界面，让用户自己去装中文语音包。 */
    @JavascriptInterface
    public String installVoice() {
        try {
            android.content.Intent i = new android.content.Intent();
            i.setAction("android.speech.tts.engine.INSTALL_TTS_DATA");
            act.startActivity(i);
            return "OK";
        } catch (Exception e) {
            try {
                android.content.Intent i = new android.content.Intent(
                        android.provider.Settings.ACTION_SETTINGS);
                act.startActivity(i);
                return "OK:settings";
            } catch (Exception e2) {
                return "ERR:" + e2.getMessage();
            }
        }
    }

    public synchronized void shutdown() {
        stop();
        try { if (tts != null) tts.shutdown(); } catch (Exception ignored) {}
        tts = null;
        ready = false;
    }
}
