/**
 * WakeSpot - cheap portable wake gate (no OS speech APIs).
 *
 * Always-on whisper is expensive. This looks at the energy envelope of a VAD
 * segment: "hey vyom" is two short syllables in ~0.4–1.8s. Ambient rumble and
 * single clicks fail. A miss still falls through to STT when the user is armed.
 */
public final class WakeSpot {

    private WakeSpot() {}

    public static boolean likely(byte[] pcm) {
        if (pcm == null) return false;
        int samples = pcm.length / 2;
        int ms = samples / 16;   // 16 kHz
        if (ms < 220 || ms > 2800) return false;
        int frame = 320;   // 20 ms
        int frames = Math.max(1, samples / frame);
        double[] e = new double[frames];
        double peak = 0, mean = 0;
        for (int f = 0; f < frames; f++) {
            double s = 0;
            int i0 = f * frame, i1 = Math.min(samples, i0 + frame);
            for (int i = i0; i < i1; i++) {
                int v = (pcm[i * 2 + 1] << 8) | (pcm[i * 2] & 0xFF);
                double x = v / 32768.0; s += x * x;
            }
            e[f] = Math.sqrt(s / Math.max(1, i1 - i0));
            peak = Math.max(peak, e[f]);
            mean += e[f];
        }
        mean /= frames;
        if (peak < 0.018) return false;
        double thr = Math.max(0.012, peak * 0.35);
        int peaks = 0;
        boolean over = false;
        for (double v : e) {
            if (!over && v > thr) { peaks++; over = true; }
            else if (over && v < thr * 0.55) over = false;
        }
        // one or two humps (bare "vyom" / "hey vyom"); more is chatter
        return peaks >= 1 && peaks <= 3 && peak > mean * 1.2;
    }
}
