package app.homebound;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

/**
 * Runs in a separate ":asr" process. Keeps native sherpa-onnx out of the UI
 * process; a native crash here only kills this service.
 */
public class AsrService extends Service {

    private AsrEngine engine;
    private HandlerThread worker;
    private Messenger messenger;

    @Override public void onCreate() {
        super.onCreate();
        engine = new AsrEngine(this);
        worker = new HandlerThread("asr-native");
        worker.start();
        final AsrClip pending = new AsrClip();
        final Handler expiry = new Handler(worker.getLooper());
        final Runnable discard = pending::clear;
        Handler h = new Handler(worker.getLooper(), new Handler.Callback() {
            @Override public boolean handleMessage(Message msg) {
                String out;
                try {
                    if (msg.what == AsrLocal.MSG_LOAD) out = engine.load();
                    else if (msg.what == AsrLocal.MSG_RECOGNIZE) {
                        byte[] wav = pending.accept(msg.getData());
                        expiry.removeCallbacks(discard);
                        if (wav == null) {
                            expiry.postDelayed(discard, 15000);
                            out = "NEXT";
                        } else out = engine.recognize(wav);
                    }
                    else if (msg.what == AsrLocal.MSG_STATE) out = engine.state();
                    else if (msg.what == AsrLocal.MSG_READY) out = engine.ready() ? "OK" : "NO";
                    else out = "ERR:unknown";
                } catch (Throwable e) {
                    out = "ERR:" + e.getClass().getSimpleName() + ":" + e.getMessage();
                }
                if (msg.replyTo != null) {
                    Message reply = Message.obtain(null, msg.what);
                    Bundle b = new Bundle();
                    b.putString("text", out);
                    reply.setData(b);
                    try { msg.replyTo.send(reply); } catch (RemoteException ignored) { }
                }
                return true;
            }
        });
        messenger = new Messenger(h);
    }

    @Override public IBinder onBind(Intent intent) {
        return messenger.getBinder();
    }

    @Override public void onDestroy() {
        try { if (worker != null) worker.quitSafely(); } catch (Throwable ignored) { }
        super.onDestroy();
    }
}


