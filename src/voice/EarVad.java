/**
 * EarVad - local voice-activity detector for Vaani.
 *
 * Combines the useful bits of Silero VAD (hangover / start-stop hysteresis) and
 * WebRTC VAD (energy + zero-crossing + high-band flux) without an ONNX runtime.
 * Runs on 16 kHz 16-bit mono PCM, 32 ms frames (1024 bytes) - whisper's native
 * format. Adaptive noise floor so a quiet room and a noisy one both work.
 */
public final class EarVad {

    public enum Mark { SILENCE, START, SPEECH, END }

    private static final int END_SIL_MS = 320;
    private static final int START_FRAMES = 2;   // ~64 ms of voiced audio to enter speech
    private static final int MIN_SPEECH_MS = 180;

    private double floor = 0.005;
    private double prevRms = 0;
    private boolean inSpeech = false;
    private int voicedRun = 0, silMs = 0, speechMs = 0;
    private double lastRms = 0;
    private boolean fastOnset = false;
    private double threshMul = 1;

    /**
     * Dual-pass barge-in: while TTS plays, two voiced frames (~64 ms) enter speech;
     * after a flush, raise the floor so room resonance does not re-trigger.
     */
    public void configure(boolean speakingOverTts, boolean postFlushGuard) {
        fastOnset = speakingOverTts;
        threshMul = postFlushGuard ? 2.4 : (speakingOverTts ? 1.2 : 1.0);
    }

    public void reset() {
        floor = 0.005; prevRms = 0; inSpeech = false;
        voicedRun = 0; silMs = 0; speechMs = 0; lastRms = 0;
        fastOnset = false; threshMul = 1;
    }

    public double lastRms() { return lastRms; }
    public boolean inSpeech() { return inSpeech; }

    /** Feed one PCM chunk. {@code n} is bytes. Returns the mark for this frame. */
    public Mark feed(byte[] buf, int n) {
        if (n < 4) return inSpeech ? Mark.SPEECH : Mark.SILENCE;
        int chunkMs = Math.max(1, n / 32);   // 16 kHz * 2 bytes = 32 bytes/ms
        double rms = rms(buf, n);
        double zcr = zcr(buf, n);
        double flux = Math.abs(rms - prevRms);
        prevRms = rms;
        lastRms = rms;

        // voiced = loud vs floor, AND not a click (high zcr + tiny duration handled by hangover)
        double thresh = Math.max(0.007, floor * 2.4) * threshMul;
        boolean voiced = rms > thresh && zcr < 0.45 && (rms > 0.012 * threshMul || flux > 0.004);
        int needStart = START_FRAMES;   // ~64 ms even over TTS — coughs do not park

        if (!voiced) floor += (rms - floor) * 0.04;

        if (voiced) {
            voicedRun++;
            silMs = 0;
            if (!inSpeech && voicedRun >= needStart) {
                inSpeech = true; speechMs = voicedRun * chunkMs;
                return Mark.START;
            }
            if (inSpeech) { speechMs += chunkMs; return Mark.SPEECH; }
            return Mark.SILENCE;
        }

        voicedRun = 0;
        if (!inSpeech) return Mark.SILENCE;
        speechMs += chunkMs;
        silMs += chunkMs;
        if (silMs >= END_SIL_MS) {
            boolean keep = speechMs >= MIN_SPEECH_MS;
            inSpeech = false; silMs = 0; speechMs = 0;
            return keep ? Mark.END : Mark.SILENCE;
        }
        return Mark.SPEECH;
    }

    static double rms(byte[] buf, int n) {
        double sum = 0; int samples = n / 2;
        for (int i = 0; i + 1 < n; i += 2) {
            int s = (buf[i + 1] << 8) | (buf[i] & 0xFF);
            double v = s / 32768.0; sum += v * v;
        }
        return Math.sqrt(sum / Math.max(1, samples));
    }

    /** zero-crossing rate 0..1 (fraction of adjacent samples that change sign). */
    static double zcr(byte[] buf, int n) {
        int crosses = 0, samples = n / 2, prev = 0;
        for (int i = 0; i + 1 < n; i += 2) {
            int s = (buf[i + 1] << 8) | (buf[i] & 0xFF);
            if (i > 0 && ((prev ^ s) < 0) && (Math.abs(s) > 80 || Math.abs(prev) > 80)) crosses++;
            prev = s;
        }
        return crosses / (double) Math.max(1, samples - 1);
    }
}
