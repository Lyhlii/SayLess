package app.homebound;

import org.json.JSONObject;

/**
 * Bound the system TTS queue to one phrase. Offsets from engines that provide
 * onRangeStart point to the current word. Other engines resume the short phrase.
 */
final class SystemReader {
    interface Speaker {
        boolean play(String phrase, String id);
        void stop();
    }
    private final Speaker speaker;
    private String[] parts;
    private String token, phase = "idle", error = "";
    private int index, total, start, cursor, completed, chars;
    private long generation;

    private final ReaderFocus focus;
    SystemReader(Speaker speaker) { this(speaker, null); }
    SystemReader(Speaker speaker, ReaderFocus focus) { this.speaker = speaker; this.focus = focus; }
    private void dropFocus() { if (focus != null) focus.release(); }

    synchronized String read(String text) {
        String[] phrases = SpeechText.split(text, 40, 64);
        if (phrases.length == 0) return "ERR:EMPTY";
        stop();
        parts = phrases;
        total = parts.length;
        index = cursor = completed = chars = 0;
        for (String phrase : parts) chars += phrase.length();
        return play();
    }

    private String play() {
        token = Long.toString(++generation);
        phase = "preparing";
        start = cursor;
        try {
            final String[] session = parts;
            if (focus != null && !focus.acquire(() -> {
                synchronized (SystemReader.this) { if (parts == session) stop(); }
            })) {
                fail();
                error = "当前音频被占用，请稍后再试";
                return "ERR:FOCUS";
            }
            if (speaker.play(parts[index].substring(start), token)) return "OK";
        } catch (RuntimeException ignored) { }
        fail();
        return "ERR:SYSTEM";
    }
    private void fail() {
        dropFocus();
        token = null;
        phase = "error";
        error = "系统语音播放失败";
        parts = null;
    }
    synchronized void event(String id, String state, int offset) {
        if (token == null || !token.equals(id) || parts == null) return;
        if ("error".equals(state)) { fail(); return; }
        if ("idle".equals(state)) { dropFocus(); token = null; phase = "idle"; parts = null; return; }
        if ("done".equals(state)) {
            token = null;
            completed += parts[index].length();
            cursor = 0;
            if (index + 1 == total) {
                dropFocus();
                phase = "done";
                parts = null;
            } else {
                index++;
                play();
            }
            return;
        }
        phase = "playing";
        int pos = start + offset;
        if (pos > cursor && pos < parts[index].length() && !Character.isLowSurrogate(parts[index].charAt(pos)))
            cursor = pos;
    }

    synchronized String pause() {
        if (!"playing".equals(phase)) return "ERR:NOT_PLAYING";
        token = null;
        phase = "paused";
        speaker.stop();
        dropFocus();
        return "OK";
    }
    synchronized String resume() {
        if (!"paused".equals(phase) || parts == null) return "ERR:NOT_PAUSED";
        return play();
    }
    synchronized String stop() {
        boolean running = token != null;
        token = null;
        index = total = cursor = chars = completed = 0;
        parts = null;
        phase = "idle";
        error = "";
        if (running) speaker.stop();
        dropFocus();
        return "OK";
    }
    synchronized JSONObject status() {
        JSONObject s = new JSONObject();
        double progress = (completed + cursor) / (double)Math.max(1, chars);
        try {
            s.put("phase", phase).put("index", index).put("total", total).put("progress", progress)
                    .put("id", generation).put("error", error);
        } catch (Exception ignored) { }
        return s;
    }
}
