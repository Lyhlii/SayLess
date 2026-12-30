package app.homebound;

/** Gentle formant/tempo differences on the bundled single-speaker model. */
enum SpeechTone {
    NORMAL(1f, 1f, .165f), WARM(.945f, .94f, .24f), FRESH(1.045f, 1.08f, .12f);
    final float pitch, tempo, gap;
    SpeechTone(float pitch, float tempo, float gap) {
        this.pitch = pitch;
        this.tempo = tempo;
        this.gap = gap;
    }
    static SpeechTone of(String key) {
        return "warm".equals(key) ? WARM : "fresh".equals(key) ? FRESH : NORMAL;
    }
    float synthesisRate(float multiplier) {
        return multiplier * tempo / pitch;
    }
    /** Preserve 22.05 kHz in WAV headers for OEM decoders. Ignore leading silence for the next chunk. */
    float[] finish(float[] samples, int sampleRate, String phrase, float multiplier) {
        int n = samples.length;
        if (n == 0) return samples;
        int last = n - 1;
        while (last > 0 && Math.abs(samples[last]) < .006f) last--;
        int length = Math.round(n / pitch);
        boolean sentence = "。！？!?；;.".indexOf(phrase.charAt(phrase.length() - 1)) >= 0;
        float target = gap * (sentence ? 1f : .42f) / multiplier;
        int pad = Math.max(0, Math.round((target + .033f) * sampleRate - (n - last) / pitch));
        if (pitch == 1f) return java.util.Arrays.copyOf(samples, length + pad);
        float[] out = new float[length + pad];
        for (int j = 0; j < length; j++) {
            double at = j * (double) pitch;
            int k = Math.min(n - 1, (int) at);
            float blend = (float) (at - k);
            out[j] = samples[k] + (samples[Math.min(k + 1, n - 1)] - samples[k]) * blend;
        }
        return out;
    }
}
