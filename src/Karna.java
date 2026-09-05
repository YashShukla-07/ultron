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
}
