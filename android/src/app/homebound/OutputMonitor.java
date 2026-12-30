package app.homebound;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Build;

/** Stop the current response if the OS is moving from private output to the speaker. */
final class OutputMonitor extends BroadcastReceiver {
    private final Context context;
    private final Runnable interrupt;
    private boolean registered;

    OutputMonitor(Context context, Runnable interrupt) {
        this.context = context;
        this.interrupt = interrupt;
    }
    void start() {
        if (registered) return;
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        try {
            if (Build.VERSION.SDK_INT >= 33)
                context.registerReceiver(this, filter, Context.RECEIVER_NOT_EXPORTED);
            else context.registerReceiver(this, filter);
            registered = true;
        } catch (RuntimeException ignored) { }
    }
    void stop() {
        if (!registered) return;
        registered = false;
        try { context.unregisterReceiver(this); } catch (RuntimeException ignored) { }
    }
    @Override public void onReceive(Context ctx, Intent intent) {
        if (registered && intent != null && AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction()))
            interrupt.run();
    }
}
