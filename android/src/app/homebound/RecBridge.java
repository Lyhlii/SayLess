package app.homebound;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Base64;
import android.webkit.JavascriptInterface;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

/**
 * 录音桥。
 *
 *   window.REC.micOK()      有没有录音权限
 *   window.REC.diag()       这台机器上录音到底卡在哪儿（一步步报）
 *   window.REC.check()      现在的状态
 *   window.REC.startRec()   开始录 → "OK" 或 "ERR:原因"
 *   window.REC.stopRec()    停止 → base64（wav 或 M4A:xxx）或 "ERR:原因"
 *   window.REC.cancelRec()  扔掉这段
 *
 * 为什么录 wav 不录 m4a：
 *   那家的语音识别只收 wav / mp3，m4a 直接 400。
 *   MediaRecorder 编不出 wav，所以主路用 AudioRecord 录裸 PCM 自己加 WAV 头。
 *   万一 AudioRecord 在某些机器上起不来，退回 MediaRecorder 录 m4a
 *   （前端看到 M4A: 前缀就知道怎么回事）。
 *
 * 为什么不用网页自带的麦克风：壳里是 file:// 源，浏览器当不安全上下文，
 * getUserMedia 直接被拒。所以录音必须走原生。
 */
public class RecBridge {

    private static final int RATE = 16000;
    private static final int CHANNEL = AudioFormat.CHANNEL_IN_MONO;
    private static final int ENCODING = AudioFormat.ENCODING_PCM_16BIT;

    private final Activity act;

    // AudioRecord 主路
    private boolean foreground = true;
    private volatile Thread worker;
    private volatile boolean recording;
    private ByteArrayOutputStream pcm;
    private static final class Meter { volatile int value; }
    private Meter meter;

    /** Return a 0..100 meter reading, never samples from the in-progress recording. */
    @JavascriptInterface
    public synchronized int level() {
        if (!recording) return 0;
        if (usingFallback) {
            try { return scaled(mr.getMaxAmplitude() / 2.0); }
            catch (RuntimeException e) { return 0; }
        }
        return meter == null ? 0 : meter.value;
    }

    // Display dynamic range roughly -54..-9 dBFS.
    private static int scaled(double amplitude) {
        if (amplitude <= 0) return 0;
        double db = 20 * Math.log10(amplitude / 32768.0);
        return (int) Math.round(Math.max(0, Math.min(100, (db + 54) * 100 / 45)));
    }

    static int pcmLevel(byte[] data, int length) {
        int n = Math.min(length, data.length) / 2;
        if (n <= 0) return 0;
        long squares = 0;
        for (int i = 0; i < n * 2; i += 2) {
            int value = (data[i] & 255) | (data[i + 1] << 8);
            squares += value * value;
        }
        return scaled(Math.sqrt((double) squares / n));
    }

    // MediaRecorder 兜底
    private MediaRecorder mr;
    private File mrFile;
    private volatile boolean usingFallback = false;

    public RecBridge(Activity activity) {
        this.act = activity;
    }

    @JavascriptInterface
    public boolean micOK() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return act.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** granted / prompt / denied，给设置页显示真实状态。 */
    @JavascriptInterface
    public String micState() {
        if (micOK()) return "granted";
        if (Build.VERSION.SDK_INT < 23) return "granted";
        SharedPreferences sp = act.getSharedPreferences("homebound", android.content.Context.MODE_PRIVATE);
        return sp.getBoolean("perm.mic.asked", false) ? "denied" : "prompt";
    }

    /** 让系统弹麦克风授权框。 */
    @JavascriptInterface
    public void requestMic() {
        if (Build.VERSION.SDK_INT < 23) return;
        try {
            SharedPreferences sp = act.getSharedPreferences("homebound", android.content.Context.MODE_PRIVATE);
            sp.edit().putBoolean("perm.mic.asked", true).apply();
            act.runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        act.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 2101);
                    } catch (Exception ignored) { }
                }
            });
        } catch (Exception ignored) { }
    }

    /** 系统里已经拒了，只能去应用详情页手动开。 */
    @JavascriptInterface
    public void openMicSettings() {
        try {
            act.runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + act.getPackageName()));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        act.startActivity(i);
                    } catch (Exception ignored) { }
                }
            });
        } catch (Exception ignored) { }
    }

    /** 一步一步报：这台机器上录音到底卡在哪儿。 */
    @JavascriptInterface
    public String diag() {
        StringBuilder sb = new StringBuilder();
        sb.append("权限=").append(micOK() ? "有" : "无");
        try {
            int min = AudioRecord.getMinBufferSize(RATE, CHANNEL, ENCODING);
            sb.append(" · 最小缓冲=").append(min);
            if (min <= 0) {
                sb.append("(不支持16k单声道)");
            } else {
                AudioRecord t = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE, CHANNEL, ENCODING,
                        Math.max(min, 4096));
                int st = t.getState();
                sb.append(" · State=").append(st)
                  .append(st == AudioRecord.STATE_INITIALIZED ? "(就绪)" : "(失败)");
                try { t.release(); } catch (Exception ignored) { }
            }
        } catch (Throwable e) {
            sb.append(" · 异常=").append(e.getClass().getSimpleName()).append(":").append(e.getMessage());
        }
        sb.append(" · 在录=").append(recording);
        return sb.toString();
    }

    @JavascriptInterface
    public String check() {
        String perm = micOK() ? "权限有" : "权限没有";
        String state = recording
                ? ("在录 " + (usingFallback ? "(兜底 m4a)" : "(wav)"))
                : "没在录";
        return perm + " · " + state;
    }

    @JavascriptInterface
    public synchronized String startRec() {
        if (!foreground) return "ERR:应用已切换到后台";
        if (recording) return "ERR:已经在录了";
        if (!micOK()) return "ERR:NOPERM";
        return startAudioRecord();
    }

    private String startAudioRecord() {
        try {
            int minBuf = AudioRecord.getMinBufferSize(RATE, CHANNEL, ENCODING);
            if (minBuf <= 0) return startRecFallback("这台机器不支持16k单声道");

            final AudioRecord r = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE, CHANNEL, ENCODING,
                    Math.max(minBuf, 4096));
            if (r.getState() != AudioRecord.STATE_INITIALIZED) {
                try { r.release(); } catch (Exception ignored) { }
                return startRecFallback("AudioRecord 初始化失败");
            }

            final ByteArrayOutputStream clip = new ByteArrayOutputStream();
            final Meter currentMeter = new Meter();
            meter = currentMeter;
            pcm = clip;
            recording = true;
            usingFallback = false;

            worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    byte[] buf = new byte[4096];
                    long deadline = android.os.SystemClock.elapsedRealtime() + 60000;
                    try {
                        if (worker != Thread.currentThread()) return;
                        r.startRecording();
                        while (worker == Thread.currentThread() && android.os.SystemClock.elapsedRealtime() < deadline) {
                            int n = r.read(buf, 0, buf.length);
                            if (n > 0) {
                                if (worker == Thread.currentThread()) {
                                    clip.write(buf, 0, n);
                                    currentMeter.value = pcmLevel(buf, n);
                                }
                            } else if (n < 0) {
                                break;
                            }
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        try { r.stop(); } catch (Exception ignored) { }
                        try { r.release(); } catch (Exception ignored) { }
                    }
                }
            }, "rec-worker");
            worker.setDaemon(true);
            worker.start();
            return "OK";
        } catch (Throwable e) {
            recording = false;
            return startRecFallback(e.getClass().getSimpleName() + ":" + e.getMessage());
        }
    }

    private String startRecFallback(String why) {
        try {
            mrFile = new File(act.getCacheDir(), "rec_" + System.currentTimeMillis() + ".m4a");
            mr = new MediaRecorder();
            mr.setAudioSource(MediaRecorder.AudioSource.MIC);
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mr.setAudioSamplingRate(RATE);
            mr.setAudioEncodingBitRate(32000);
            mr.setAudioChannels(1);
            mr.setOutputFile(mrFile.getAbsolutePath());
            mr.setMaxDuration(60000);
            mr.prepare();
            mr.start();
            recording = true;
            usingFallback = true;
            return "OK:FALLBACK(" + why + ")";
        } catch (Throwable e) {
            try { if (mr != null) mr.release(); } catch (Exception ignored) { }
            mr = null;
            clearFile();
            recording = false;
            return "ERR:录音起不来（" + why + " / " + e.getClass().getSimpleName() + ":" + e.getMessage() + "）";
        }
    }

    @JavascriptInterface
    public synchronized String stopRec() {
        if (!recording) return "ERR:没有在录";

        if (usingFallback) {
            usingFallback = false;
            recording = false;
            try {
                mr.stop();
            } catch (Exception e) {
                try { mr.release(); } catch (Exception ignored) { }
                mr = null;
                clearFile();
                return "ERR:录得太短了";
            }
            try { mr.release(); } catch (Exception ignored) { }
            mr = null;
            try {
                byte[] raw = readAll(mrFile);
                if (raw.length < 2000) return "ERR:录得太短了";
                return "M4A:" + Base64.encodeToString(raw, Base64.NO_WRAP);
            } catch (Exception e) {
                return "ERR:读不出来：" + e.getMessage();
            } finally { clearFile(); }
        }

        Thread finished = worker;
        worker = null;
        recording = false;
        try { if (finished != null) finished.join(450); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        byte[] raw = pcm == null ? new byte[0] : pcm.toByteArray();
        pcm = null;
        if (raw.length < RATE / 4) return "ERR:录得太短了";

        return Base64.encodeToString(pcmToWav(raw), Base64.NO_WRAP);
    }

    @JavascriptInterface
    public synchronized String cancelRec() {
        if (!recording) return "OK";
        if (usingFallback) {
            usingFallback = false;
            recording = false;
            try { mr.stop(); } catch (Exception ignored) { }
            try { mr.release(); } catch (Exception ignored) { }
            mr = null;
            clearFile();
            return "OK";
        }
        // An older worker owns its own buffer and can never write to the next clip.
        worker = null;
        recording = false;
        pcm = null;
        return "OK";
    }

    private void clearFile() {
        if (mrFile != null) mrFile.delete();
        mrFile = null;
    }

    synchronized void foreground(boolean on) {
        foreground = on;
        if (!on) cancelRec();
    }

    // ── 工具 ──

    private static byte[] readAll(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        }
    }

    /** 给裸 PCM 加 44 字节 WAV 头。 */
    private static byte[] pcmToWav(byte[] pcm) {
        int dataLen = pcm.length;
        int byteRate = RATE * 1 * 16 / 8;
        int blockAlign = 1 * 16 / 8;

        ByteArrayOutputStream o = new ByteArrayOutputStream(44 + dataLen);
        ascii(o, "RIFF");
        i32(o, 36 + dataLen);
        ascii(o, "WAVE");
        ascii(o, "fmt ");
        i32(o, 16);
        i16(o, 1);              // PCM
        i16(o, 1);              // 单声道
        i32(o, RATE);
        i32(o, byteRate);
        i16(o, blockAlign);
        i16(o, 16);
        ascii(o, "data");
        i32(o, dataLen);
        o.write(pcm, 0, dataLen);
        return o.toByteArray();
    }

    private static void ascii(ByteArrayOutputStream o, String s) {
        for (int i = 0; i < s.length(); i++) o.write(s.charAt(i) & 0xFF);
    }
    private static void i32(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >> 8) & 0xFF);
        o.write((v >> 16) & 0xFF);
        o.write((v >> 24) & 0xFF);
    }
    private static void i16(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >> 8) & 0xFF);
    }
}
