/**
 * Karna (कर्ण - "the ear") - Vyom's hearing beyond the words: prosody. Netra gives him eyes and Vaani a voice,
 * but nothing let him hear HOW something is said - that you're tired or on edge even when the words are neutral.
 * Karna reads the tone from the sound itself and hands it to {@link Manas}, so his feel for your state comes
 * from voice, not just text.
 *
 * It works on simple prosodic features the voice front-end already has or can cheaply derive - loudness
 * (energy), how much the pitch moves (variability), speech rate, and how much of the utterance is pause - each
 * roughly normalised to 0..1. From those it classifies a {@link Tone}, and {@link #blend} combines it with the
 * text reading: explicit words win, but when the words are flat, Vyom trusts what he HEARD. Pure + static and
 * deterministic, so it's fully testable without audio; the live feature feed is the voice daemon's to provide.
 */
public class Karna {

    public enum Tone { NEUTRAL, CALM, STRESSED, TIRED, EXCITED }

    /**
     * Classify vocal tone from prosody. All inputs ~0..1: energy (loudness), pitchVar (how much pitch moves),
     * rate (speech speed), pauseRatio (fraction that is silence). Pure + static.
     */
    public static Tone read(double energy, double pitchVar, double rate, double pauseRatio) {
        if (energy > 0.60 && rate > 0.60 && pitchVar > 0.50) return Tone.STRESSED;   // loud, fast, jumpy
        if (energy > 0.60 && rate > 0.60)                     return Tone.EXCITED;    // loud, fast, steadier
        if (energy < 0.35 && (rate < 0.40 || pauseRatio > 0.50)) return Tone.TIRED;   // quiet, slow, halting
        if (energy < 0.50 && pitchVar < 0.40)                 return Tone.CALM;       // low, even
        return Tone.NEUTRAL;
    }

    /** the feeling a tone implies, in Manas terms, so a heard tone can shape the reply. */
    public static Manas.Mood toMood(Tone t) {
        switch (t) {
            case STRESSED: return Manas.Mood.ANXIOUS;
            case TIRED:    return Manas.Mood.SAD;
            case EXCITED:  return Manas.Mood.HAPPY;
            default:       return Manas.Mood.NEUTRAL;   // CALM / NEUTRAL carry no override
        }
    }

    /**
     * Combine what he read in the words with what he heard in the voice: explicit wording wins (if the text
     * already carries a clear feeling, trust it), but when the words are flat, trust the tone - hearing that
     * you're stressed or tired even though you said "it's fine".
     */
    public static Manas.Mood blend(Manas.Mood textMood, Tone heard) {
        if (textMood != Manas.Mood.NEUTRAL) return textMood;
        return toMood(heard);
    }

    // ---- live hearing: the voice layer sets the last-heard tone; the answer path blends it in while fresh ----

    private static final long FRESH_MS = 15_000;   // a heard tone only colours the turn that immediately follows it
    private static volatile Tone lastTone = Tone.NEUTRAL;
    private static volatile long  lastAt  = 0L;

    /** the voice layer reports the tone it just heard (from {@link #readPcm}). */
    public static void heard(Tone t) {
        if (t == null) return;
        Tone prev = lastTone;
        lastTone = t;
        lastAt = System.currentTimeMillis();
        // Phase 12 (salience-driven reorienting, Part 19 §10 "a transient switch that reassigns control on salient
        // change"): the ONSET of a salient tone — a sharp change in HOW the user sounds (stress/excitement) — is a
        // salient EXTERNAL event that reorients the arbiter (an instant, transient yield, visible in the mode trace),
        // the way a sudden sight or sound grabs attention. EDGE-triggered (only on the transition INTO salience) so a
        // sustained stressed voice fires once, not a thrash; a steady tone never reorients.
        boolean salient = (t == Tone.STRESSED || t == Tone.EXCITED);
        boolean wasSalient = (prev == Tone.STRESSED || prev == Tone.EXCITED);
        if (salient && !wasSalient) { try { Dwar.I.arbitrate(false, true); } catch (Throwable ignore) {} }
    }

    /** the tone heard in the last spoken utterance, if recent; NEUTRAL for text turns or once it's gone stale. */
    public static Tone recent() { return (System.currentTimeMillis() - lastAt < FRESH_MS) ? lastTone : Tone.NEUTRAL; }

    // ---- Phase 12 (perception into the gate): the RAW last-heard tone + its capture time, published as an AGED
    //      percept through Dwar. The GATE (not Karna's own FRESH_MS) ages it, so hearing obeys the one Freshness
    //      Contract like every other channel — a tone older than the gate's horizon is withheld, never asserted as now.
    /** the raw last-heard tone (un-gated; the Dwar gate ages it). NEUTRAL when nothing has been heard. */
    public static Tone lastHeardTone() { return lastTone; }
    /** the capture time (tSensed) of the last-heard tone, 0 when nothing has been heard. */
    public static long lastHeardAt()   { return lastAt; }
    /** test seam: inject a heard tone stamped at a chosen capture time, to exercise the gate's freshness. */
    public static void heardAtForTest(Tone t, long at) { if (t != null) { lastTone = t; lastAt = at; } }
    /** test seam: clear the last-heard percept so one test does not leak into the next. */
    public static void clearForTest() { lastTone = Tone.NEUTRAL; lastAt = 0L; }

    /**
     * Read tone straight from 16 kHz / 16-bit signed little-endian mono PCM: loudness (RMS energy), how much it
     * moves (energy variability), how much is silence (pauses), and a rough syllable rate (voiced onsets/sec).
     * Pure + static, so it's unit-testable on synthetic PCM without a microphone.
     */
    public static Tone readPcm(byte[] pcm) {
        if (pcm == null || pcm.length < 1280) return Tone.NEUTRAL;   // < ~40ms of audio
        int frame = 320;                                             // 20 ms at 16 kHz
        int frames = (pcm.length / 2) / frame;
        if (frames < 2) return Tone.NEUTRAL;
        double[] rms = new double[frames];
        double mean = 0;
        for (int f = 0; f < frames; f++) {
            double sum = 0;
            for (int i = 0; i < frame; i++) {
                int idx = (f * frame + i) * 2;
                short s = (short) ((pcm[idx] & 0xff) | (pcm[idx + 1] << 8));
                sum += (double) s * s;
            }
            rms[f] = Math.sqrt(sum / frame);
            mean += rms[f];
        }
        mean /= frames;
        double var = 0; for (double r : rms) var += (r - mean) * (r - mean); var /= frames;
        double sd = Math.sqrt(var);
        double silThresh = Math.max(150.0, mean * 0.35);
        int silent = 0, onsets = 0; boolean prevVoiced = false;
        for (double r : rms) {
            boolean voiced = r > silThresh;
            if (!voiced) silent++;
            if (voiced && !prevVoiced) onsets++;   // a silence->voice transition ~ a syllable onset
            prevVoiced = voiced;
        }
        double durationSec = (pcm.length / 2.0) / 16000.0;
        double energy      = clamp01(mean / 3000.0);
        double variability = clamp01(mean > 1 ? sd / mean : 0);
        double pauseRatio  = clamp01((double) silent / frames);
        double rate        = clamp01((onsets / Math.max(0.5, durationSec)) / 5.0);
        return read(energy, variability, rate, pauseRatio);
    }

    private static double clamp01(double v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
}
