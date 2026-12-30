package app.homebound;

import android.os.Bundle;
import java.util.Arrays;

/** Short, acknowledged binder messages. No raw microphone data is written to a file. */
final class AsrClip {
    static final int LIMIT = 2 * 1024 * 1024;
    static final int CHUNK = 64 * 1024;
    private byte[] wave;
    private String request;
    private int used;

    static Bundle packet(String ticket, byte[] raw, int pos) {
        if (raw.length < 44 || raw.length > LIMIT || pos < 0 || pos >= raw.length)
            throw new IllegalArgumentException("Invalid audio length");
        Bundle b = new Bundle();
        b.putString("clip", ticket);
        b.putInt("size", raw.length);
        b.putInt("offset", pos);
        b.putByteArray("pcm", Arrays.copyOfRange(raw, pos, Math.min(pos + CHUNK, raw.length)));
        return b;
    }

    /** Called only by the recognition service's worker. Return a clip only when complete. */
    byte[] accept(Bundle b) {
        String ticket = b.getString("clip");
        int size = b.getInt("size"), pos = b.getInt("offset");
        byte[] bytes = b.getByteArray("pcm");
        if (size < 44 || size > LIMIT || pos < 0 || pos >= size || ticket == null ||
                bytes == null || bytes.length != Math.min(CHUNK, size - pos))
            throw new IllegalArgumentException("Invalid audio packet");
        if (pos == 0) {
            clear();
            request = ticket;
            wave = new byte[size];
        }
        if (!ticket.equals(request) || pos != used || wave == null || size != wave.length)
            throw new IllegalArgumentException("Stale audio packet");
        System.arraycopy(bytes, 0, wave, used, bytes.length);
        used += bytes.length;
        if (used < size) return null;
        byte[] result = wave;
        clear();
        return result;
    }

    void clear() {
        wave = null;
        request = null;
        used = 0;
    }
}
