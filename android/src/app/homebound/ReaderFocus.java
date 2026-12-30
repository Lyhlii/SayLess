package app.homebound;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

/** One transient request per read. Never automatically resume after audio moves to another app. */
final class ReaderFocus {
    private final AudioManager audio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private AudioManager.OnAudioFocusChangeListener active;
    private Object modern;

    ReaderFocus(Context ctx) {
        audio = (AudioManager) ctx.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
    }

    @SuppressWarnings("deprecation")
    synchronized boolean acquire(final Runnable onLoss) {
        if (active != null) return true;
        if (audio == null) return false;
        active = new AudioManager.OnAudioFocusChangeListener() {
            @Override public void onAudioFocusChange(int change) {
                if (change >= 0) return;
                main.post(() -> {
                    synchronized (ReaderFocus.this) {
                        if (this != active) return;
                    }
                    onLoss.run();
                });
            }
        };
        try {
            int result;
            if (Build.VERSION.SDK_INT >= 26) {
                modern = Modern.create(active, main);
                result = Modern.ask(audio, modern);
            } else {
                result = audio.requestAudioFocus(active, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            }
            if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return true;
        } catch (RuntimeException ignored) { }
        active = null;
        modern = null;
        return false;
    }

    @SuppressWarnings("deprecation")
    synchronized void release() {
        AudioManager.OnAudioFocusChangeListener old = active;
        if (old == null) return;
        active = null;
        try {
            if (Build.VERSION.SDK_INT >= 26 && modern != null) Modern.drop(audio, modern);
            else audio.abandonAudioFocus(old);
        } catch (RuntimeException ignored) { }
        modern = null;
    }

    // Keep Android 8 types out of the signatures loaded by Android 7 devices.
    @android.annotation.TargetApi(26)
    private static final class Modern {
        static Object create(AudioManager.OnAudioFocusChangeListener listener, Handler handler) {
            AudioAttributes speech = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            return new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(speech).setWillPauseWhenDucked(true)
                    .setOnAudioFocusChangeListener(listener, handler).build();
        }
        static int ask(AudioManager m, Object request) {
            return m.requestAudioFocus((AudioFocusRequest) request);
        }
        static void drop(AudioManager m, Object request) {
            m.abandonAudioFocusRequest((AudioFocusRequest) request);
        }
    }
}
