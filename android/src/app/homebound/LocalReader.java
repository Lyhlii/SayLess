package app.homebound;

import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import org.json.JSONObject;

/**
 * One model worker, one active player and at most one prefetched clip.
 * Commands invalidate older work synchronously. Player operations run on the main looper,
 * model init/generate/release on the same worker, never concurrently.
 */
final class LocalReader {
    interface Engine {
        void load() throws Exception;
        File render(String text, float rate, SpeechTone tone) throws Exception;
        void release();
    }
    interface Output {
        void open(File clip, Callback callback) throws Exception;
        void play();
        void pause();
        int position();
        int duration();
        void close();
    }
    interface Callback {
        void prepared();
        void complete();
        void failed();
    }

    private final Engine engine;
    private final Output output;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor(new ThreadFactory() {
        public Thread newThread(Runnable task) {
            Thread t = new Thread(task, "sayless-reader");
            t.setDaemon(true);
            return t;
        }
    });
    private volatile boolean ready, loading, closed;
    private volatile long generation;
    private boolean foreground = true;
    private String phase = "idle", error = "";
    private int index, total, position, duration, doneChars, partChars, chars;
    // Accessed only from main, while holding the same short lock as start/stop.
    private String[] parts;
    private File playing, next;
    private boolean prepared, paused;
    private float speed;
    private SpeechTone style;

    private final ReaderFocus focus;
    LocalReader(Engine engine, Output output) { this(engine, output, null); }
    LocalReader(Engine engine, Output output, ReaderFocus focus) {
        this.engine = engine;
        this.output = output;
        this.focus = focus;
    }
    private boolean claim(final long id) {
        if (focus == null || focus.acquire(() -> {
            synchronized (LocalReader.this) { if (id == generation) stop(); }
        })) return true;
        fail("当前音频被占用，请稍后再试");
        return false;
    }
    private void dropFocus() { if (focus != null) focus.release(); }
    boolean ready() { return ready; }
    synchronized String warmUp() {
        if (closed) return "ERR:CLOSED";
        if (ready) return "OK";
        if (loading) return "LOADING";
        loading = true;
        worker.execute(new Runnable() {
            @Override public void run() {
                try { ensureLoaded(); }
                catch (Throwable t) { /* A subsequent speak can retry. */ }
                finally { loading = false; }
            }
        });
        return "LOADING";
    }
    private void ensureLoaded() throws Exception {
        if (ready || closed) return;
        loading = true;
        try { engine.load(); ready = !closed; }
        finally { loading = false; }
    }

    synchronized String start(String text, final float rate, final SpeechTone tone) {
        if (closed || !foreground) return "ERR:BACKGROUND";
        final String[] lines = SpeechText.split(text, 24, 54);
        if (lines.length == 0) return "ERR:EMPTY";
        final long id = ++generation;
        total = lines.length;
        chars = 0;
        for (String line : lines) chars += line.length();
        position = duration = index = doneChars = partChars = 0;
        error = "";
        phase = "preparing";
        main.post(new Runnable() {
            @Override public void run() {
                synchronized (LocalReader.this) {
                    if (id != generation) return;
                    clear();
                    parts = lines;
                    speed = rate;
                    style = tone;
                    render(id, 0);
                }
            }
        });
        return "OK";
    }

    /** Called from main. Do not write to playback state from a native model callback. */
    private void render(final long id, final int at) {
        if (at >= parts.length || closed || id != generation) return;
        final String phrase = parts[at];
        final float pace = speed;
        final SpeechTone tone = style;
        worker.execute(new Runnable() {
            @Override public void run() {
                if (id != generation) return;
                try {
                    ensureLoaded();
                    if (id != generation) return;
                    final File clip = engine.render(phrase, pace, tone);
                    if (id != generation) { remove(clip); return; }
                    main.post(new Runnable() {
                        @Override public void run() {
                            synchronized (LocalReader.this) {
                                if (id != generation) { remove(clip); return; }
                                if (playing == null) open(id, at, clip);
                                else next = clip;
                            }
                        }
                    });
                } catch (Throwable t) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            synchronized (LocalReader.this) {
                                if (id == generation) fail("这段文字合成失败，请换用系统语音");
                            }
                        }
                    });
                }
            }
        });
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            synchronized (LocalReader.this) {
                if (!prepared || paused || !"playing".equals(phase)) return;
                try { position = Math.max(0, output.position()); } catch (Exception ignored) {}
                main.postDelayed(this, 125);
            }
        }
    };
    private void open(final long id, final int at, final File clip) {
        playing = clip;
        index = at;
        partChars = parts[at].length();
        position = duration = 0;
        phase = "preparing";
        try {
            output.open(clip, new Callback() {
                private boolean valid() { return id == generation && clip == playing; }
                @Override public void prepared() {
                    synchronized (LocalReader.this) {
                        if (!valid() || prepared) return;
                        try {
                            prepared = true;
                            duration = Math.max(1, output.duration());
                            if (!claim(id)) return;
                            output.play();
                            phase = "playing";
                            main.post(tick);
                            render(id, at + 1);
                        } catch (Exception e) { fail("无法播放这段语音"); }
                    }
                }
                @Override public void complete() {
                    synchronized (LocalReader.this) {
                        if (!valid()) return;
                        doneChars += partChars;
                        releasePlayer();
                        if (at + 1 == total) {
                            dropFocus();
                            phase = "done";
                            parts = null;
                        } else {
                            phase = "preparing";
                            index = at + 1;
                            partChars = position = duration = 0;
                            if (next != null) {
                                File queued = next;
                                next = null;
                                open(id, at + 1, queued);
                            }
                        }
                    }
                }
                @Override public void failed() {
                    synchronized (LocalReader.this) {
                        if (valid()) fail("播放器没有正常启动");
                    }
                }
            });
        } catch (Exception e) { fail("无法打开语音片段"); }
    }

    synchronized String pause(final boolean value) {
        if (!prepared || closed || !foreground) return "ERR:NOT_PLAYING";
        final long id = generation;
        main.post(new Runnable() {
            @Override public void run() {
                synchronized (LocalReader.this) {
                    if (generation != id || !prepared || paused == value) return;
                    try {
                        paused = value;
                        main.removeCallbacks(tick);
                        if (value) {
                            output.pause();
                            dropFocus();
                            position = output.position();
                            phase = "paused";
                        } else {
                            if (!claim(id)) return;
                            output.play();
                            phase = "playing";
                            main.post(tick);
                        }
                    } catch (Exception e) { fail("播放已中断"); }
                }
            }
        });
        return "OK";
    }
    synchronized String status() {
        JSONObject s = new JSONObject();
        double progress = (doneChars + (duration > 0 ? Math.min(1d, (double) position / duration) * partChars : 0)) / Math.max(1, chars);
        try {
            s.put("phase", phase).put("index", index).put("total", total).put("id", generation)
                    .put("ready", ready).put("loading", loading).put("position", position).put("duration", duration)
                    .put("progress", phase.equals("done") ? 1 : Math.min(.999d, progress))
                    .put("error", error).put("state", phase.equals("error") ? error : phase);
        } catch (Exception ignored) {}
        return s.toString();
    }

    synchronized void setForeground(boolean value) {
        foreground = value;
        if (!value) stop();
    }
    synchronized void stop() {
        ++generation;
        phase = "idle";
        error = "";
        doneChars = position = duration = partChars = index = total = chars = 0;
        if (Looper.myLooper() == main.getLooper()) clear();
        else main.post(new Runnable() {
            @Override public void run() { synchronized (LocalReader.this) { clear(); } }
        });
    }
    private void fail(String why) {
        ++generation;
        phase = "error";
        error = why;
        clear();
    }
    private static void remove(File f) {
        if (f != null) try { f.delete(); } catch (Exception ignored) {}
    }
    private void releasePlayer() {
        main.removeCallbacks(tick);
        prepared = paused = false;
        File old = playing;
        playing = null;
        if (old != null) try { output.close(); } catch (Exception ignored) {}
        remove(old);
    }
    private void clear() {
        releasePlayer();
        dropFocus();
        remove(next);
        next = null;
        parts = null;
    }
    synchronized void shutdown() {
        if (closed) return;
        closed = true;
        stop();
        worker.execute(new Runnable() {
            @Override public void run() {
                try { engine.release(); } finally { ready = false; }
            }
        });
        worker.shutdown();
    }
}
