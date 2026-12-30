package app.homebound;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.webkit.JavascriptInterface;

import java.util.ArrayList;

/** Only the last, completed recognition can become a chat message. */
public class SpeechBridge {
    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean foreground = true;
    private int generation;
    private boolean listening;
    private int level = -1;
    private String result = "";
    // Only touched by the main looper.
    private SpeechRecognizer recognizer;
    private int owner;

    public SpeechBridge(Activity activity) { act = activity; }

    @JavascriptInterface
    public boolean available() {
        try { return SpeechRecognizer.isRecognitionAvailable(act); }
        catch (RuntimeException e) { return false; }
    }

    @JavascriptInterface
    public synchronized String info() {
        return "语音服务=" + available() + " · 在听=" + listening + " · SDK=" + Build.VERSION.SDK_INT;
    }

    @JavascriptInterface
    public synchronized String start() {
        if (!foreground) return "ERR:应用已切换到后台";
        if (listening) return "ERR:已经在听了";
        if (!available()) return "ERR:NOSERVICE";
        result = "";
        listening = true;
        level = -1;
        int ticket = ++generation;
        ui.post(() -> open(ticket));
        return "OK";
    }

    private synchronized boolean active(int ticket) {
        return foreground && listening && ticket == generation;
    }

    private void open(final int ticket) {
        if (!active(ticket)) return;
        release(true);
        owner = ticket;
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(act);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle p) { }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) {
                    synchronized (SpeechBridge.this) {
                        if (active(ticket)) level = Math.max(0, Math.min(100, Math.round(v * 10)));
                    }
                }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onEvent(int type, Bundle b) { }
                @Override public void onPartialResults(Bundle b) { }
                @Override public void onError(int code) { finish(ticket, "ERR:" + errText(code)); }
                @Override public void onResults(Bundle b) {
                    ArrayList<String> list = b == null ? null
                            : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String text = list != null && !list.isEmpty() ? list.get(0) : null;
                    finish(ticket, text == null || text.trim().isEmpty() ? "ERR:没听清" : text.trim());
                }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            if (active(ticket)) recognizer.startListening(i);
            else release(true);
        } catch (RuntimeException e) {
            finish(ticket, "ERR:无法启动语音服务");
        }
    }

    private synchronized void finish(int ticket, String text) {
        if (!active(ticket)) return;
        result = text;
        listening = false;
        ui.post(() -> { if (owner == ticket) release(false); });
    }

    @JavascriptInterface
    public synchronized String stop() {
        final int ticket = generation;
        ui.post(() -> {
            if (recognizer == null || owner != ticket || !active(ticket)) return;
            try { recognizer.stopListening(); }
            catch (RuntimeException e) { finish(ticket, "ERR:识别结束失败"); }
        });
        return "OK";
    }

    @JavascriptInterface
    public synchronized int level() { return listening ? level : -1; }

    @JavascriptInterface
    public synchronized boolean finished() { return !listening && !result.isEmpty(); }

    @JavascriptInterface
    public synchronized String result() { return listening ? "" : result; }

    @JavascriptInterface
    public synchronized String cancel() {
        int ticket = generation++;
        result = "";
        listening = false;
        act.runOnUiThread(() -> { if (owner == ticket) release(true); });
        return "OK";
    }

    synchronized void foreground(boolean on) {
        foreground = on;
        if (!on) cancel();
    }

    private void release(boolean cancel) {
        SpeechRecognizer r = recognizer;
        recognizer = null;
        if (r == null) return;
        if (cancel) try { r.cancel(); } catch (RuntimeException ignored) { }
        try { r.destroy(); } catch (RuntimeException ignored) { }
    }

    private static String errText(int code) {
        switch (code) {
            case SpeechRecognizer.ERROR_AUDIO: return "录音出错";
            case SpeechRecognizer.ERROR_CLIENT: return "客户端出错";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "没有麦克风权限";
            case SpeechRecognizer.ERROR_NETWORK: return "网络出错";
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "网络超时";
            case SpeechRecognizer.ERROR_NO_MATCH: return "没听懂";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: return "识别器正忙";
            case SpeechRecognizer.ERROR_SERVER: return "服务端出错";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "没听到声音";
            default: return "识别失败（" + code + "）";
        }
    }
}
