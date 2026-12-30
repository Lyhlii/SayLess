package app.homebound;

import java.util.ArrayList;
import java.util.List;

/** Split on sentence boundaries. A short first phrase lowers the wait for the first sound. */
final class SpeechText {
    private static final String END = "。！？!?；;\n";
    private static final String SOFT = "，,、：:… \t";
    private static final String TRAIL = "”’」』】）\"'。！？!?…";
    static String[] split(String text, int first, int max) {
        List<String> out = new ArrayList<>();
        if (text == null) return new String[0];
        int n = text.length();
        for (int start = 0; start < n;) {
            while (start < n && Character.isWhitespace(text.charAt(start))) start++;
            if (start >= n) break;
            int limit = Math.min(n, start + (out.isEmpty() ? first : max));
            int end = limit;
            int soft = -1;
            for (int i = start; i < limit; i++) {
                char c = text.charAt(i);
                boolean number = i > start && i + 1 < n && Character.isDigit(text.charAt(i-1))
                        && Character.isDigit(text.charAt(i+1));
                if (END.indexOf(c) >= 0 || (c == '.' && !number)) {
                    int tail = i + 1;
                    while (tail < n && tail < limit && TRAIL.indexOf(text.charAt(tail)) >= 0) tail++;
                    end = tail;
                    break;
                }
                if (!number && SOFT.indexOf(c) >= 0 && i - start >= 5) soft = i + 1;
                if (i == limit - 1 && limit < n && soft > start) end = soft;
            }
            if (end < n && end > start + 1 && Character.isHighSurrogate(text.charAt(end - 1))) end--;
            String part = text.substring(start, end).trim();
            if (!part.isEmpty()) {
                boolean readable = false;
                for (int i = 0; i < part.length(); i++) {
                    if (Character.isLetterOrDigit(part.codePointAt(i))) { readable = true; break; }
                }
                if (readable) out.add(part);
                else if (!out.isEmpty()) {
                    int last = out.size() - 1;
                    if (out.get(last).length() + part.length() <= max + 4)
                        out.set(last, out.get(last) + part);
                }
            }
            start = end;
        }
        return out.toArray(new String[0]);
    }

    static float speed(String v) {
        float s = Float.parseFloat(v);
        if (!Float.isFinite(s)) throw new IllegalArgumentException("Invalid rate");
        return Math.max(.75f, Math.min(1.5f, s));
    }
}
