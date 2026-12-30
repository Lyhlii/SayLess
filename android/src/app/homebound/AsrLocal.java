package app.homebound;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Message;
import android.util.Base64;
import android.os.Messenger;
import android.os.RemoteException;
import android.webkit.JavascriptInterface;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Offline ASR client. The native model lives in a separate ":asr" process,
 * so a native abort in sherpa-onnx cannot kill the WebView UI.
 */
public class AsrLocal {

    static final int MSG_LOAD = 1;
    static final int MSG_RECOGNIZE = 2;
    static final int MSG_STATE = 3;
    static final int MSG_READY = 4;

    private final Activity act;
    private final Object lock = new Object();
    private final HandlerThread replyThread;
    private final Messenger replyMessenger;

    private Messenger remote = null;
    private boolean binding = false;
    private volatile boolean closed;
    private volatile boolean bound;
    private final ExecutorService queue = Executors.newSingleThreadExecutor();
    private Future<?> pending;
    private int generation;
    private String response = "";
    private boolean foreground = true;
    private volatile boolean dead = false;
    private volatile String state = "not connected";
    // 这个进程起来一次死一次的时候，别再一遍遍等它
    private volatile int deaths = 0;

    public AsrLocal(Activity activity) {
        this.act = activity;
        replyThread = new HandlerThread("asr-reply");
        replyThread.start();
        replyMessenger = new Messenger(new Handler(replyThread.getLooper()));
        bind();
    }

    private void bind() {
        synchronized (lock) {
            if (remote != null || binding || closed) return;
            binding = true;
        }
        try {
            Intent i = new Intent(act, AsrService.class);
            bound = act.bindService(i, conn, Context.BIND_AUTO_CREATE);
            if (!bound) synchronized (lock) { binding = false; }
            if (closed) detach();
        } catch (Throwable e) {
            synchronized (lock) { binding = false; }
            state = "bind failed: " + e.getClass().getSimpleName();
        }
    }

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder service) {
            synchronized (lock) {
                if (closed) return;
                remote = new Messenger(service);
                binding = false;
                dead = false;
            }
            state = "connected";
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            synchronized (lock) {
                remote = null;
                binding = false;
                dead = true;
                deaths++;
            }
            state = "asr process died";
        }
    };

    @JavascriptInterface
    public boolean ready() {
        return "OK".equals(call(MSG_READY, "", 8));
    }

    @JavascriptInterface
    public String state() {
        String s = call(MSG_STATE, "", 3);
        return (s != null && s.length() > 0) ? s : state;
    }

    @JavascriptInterface
    public void warm() {
        // Kept for old pages; no preload on press.
    }

    @JavascriptInterface
    public String load() {
        return call(MSG_LOAD, "", 45);
    }

    /** The WebView must be free to repaint, cancel or switch chats while ASR runs. */
    @JavascriptInterface
    public synchronized String begin(final String b64) {
        if (closed || !foreground || b64 == null || b64.isEmpty()) return "ERR:unavailable";
        cancel();
        final int request = generation;
        pending = queue.submit(() -> {
            String result;
            try { result = call(MSG_RECOGNIZE, b64, 60); }
            catch (RuntimeException e) { result = "ERR:recognizer"; }
            synchronized (AsrLocal.this) {
                if (closed || generation != request) return;
                response = result == null || result.isEmpty() ? "ERR:no speech" : result;
                pending = null;
            }
        });
        return Integer.toString(request);
    }

    @JavascriptInterface
    public synchronized String poll(String ticket) {
        if (!Integer.toString(generation).equals(ticket)) return "ERR:cancelled";
        return response;
    }

    @JavascriptInterface
    public synchronized void cancel() {
        ++generation;
        if (pending != null) pending.cancel(true);
        pending = null;
        response = "";
    }

    synchronized void foreground(boolean on) {
        foreground = on;
        if (!on) cancel();
    }
    private synchronized void detach() {
        if (bound) try { act.unbindService(conn); } catch (Exception ignored) { }
        bound = false;
    }
    synchronized void shutdown() {
        closed = true;
        cancel();
        queue.shutdownNow();
        detach();
        replyThread.quitSafely();
    }

    private String call(int what, String arg, int timeoutSec) {
        if (closed) return "ERR:closed";
        if (deaths >= 2) return "ERR:本机识别在这台手机上起不来，先用键盘";
        ensureBound();
        if (closed || Thread.currentThread().isInterrupted()) return "ERR:cancelled";
        Messenger r;
        synchronized (lock) { r = remote; }
        if (r == null) return "ERR:" + state;

        if (what != MSG_RECOGNIZE) return exchange(r, what, new Bundle(), timeoutSec);
        if (arg == null || arg.length() > AsrClip.LIMIT * 4 / 3 + 4) return "ERR:audio size";
        byte[] raw = Base64.decode(arg, Base64.NO_WRAP);
        String ticket = java.util.UUID.randomUUID().toString();
        for (int i = 0; i < raw.length; i += AsrClip.CHUNK) {
            if (closed || Thread.currentThread().isInterrupted()) return "ERR:cancelled";
            boolean last = i + AsrClip.CHUNK >= raw.length;
            String answer = exchange(r, what, AsrClip.packet(ticket, raw, i), last ? timeoutSec : 8);
            if (last || !"NEXT".equals(answer)) return answer;
        }
        return "ERR:empty";
    }

    private String exchange(Messenger r, int what, Bundle b, int timeoutSec) {
        final CountDownLatch done = new CountDownLatch(1);
        final String[] out = new String[] { "ERR:asr no reply" };
        Handler h = new Handler(replyThread.getLooper(), new Handler.Callback() {
            @Override public boolean handleMessage(Message msg) {
                String s = "";
                if (msg.getData() != null) s = msg.getData().getString("text", "");
                out[0] = s;
                done.countDown();
                return true;
            }
        });

        Message m = Message.obtain(null, what);
        m.replyTo = new Messenger(h);
        try {
            if (closed || Thread.currentThread().isInterrupted()) return "ERR:cancelled";
            m.setData(b);
            r.send(m);
        } catch (RemoteException e) {
            dead = true;
            return "ERR:asr unavailable";
        } catch (Throwable e) {
            return "ERR:" + e.getClass().getSimpleName();
        }

        long deadline = System.currentTimeMillis() + timeoutSec * 1000L;
        try {
            while (System.currentTimeMillis() < deadline) {
                if (done.await(200, TimeUnit.MILLISECONDS)) break;
                if (dead) break;
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        if (done.getCount() > 0 && dead) return "ERR:" + state;
        return out[0];
    }

    private void ensureBound() {
        synchronized (lock) { if (remote != null || closed) return; }
        bind();
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            synchronized (lock) { if (remote != null || closed) return; }
            try { Thread.sleep(100); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
        }
    }
}


