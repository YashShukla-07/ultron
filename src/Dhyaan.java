import java.util.List;

/**
 * Dhyaan (ध्यान - "attention / focus") - Vyom's salience faculty: how much something deserves focus right now,
 * and how much it is worth holding onto. A brain isn't a flat recorder - it weights. An emotionally-charged or
 * genuinely hard moment burns in; idle small talk washes over. Dhyaan is that weighting, as one number.
 *
 * {@link #salience} scores a moment 0..1 from what really shapes attention: how hard it is (Vivek), how it feels
 * (Manas) - the emotion->memory wire, since a stressed or urgent turn should stick - and explicit emphasis in
 * the words ("important", "remember this"). That score is written into the {@link Chetana} workspace so every
 * faculty shares it, and it decides what {@link Smriti} keeps - so what Vyom remembers is what mattered, not
 * everything. Pure + static and deterministic, so attention costs nothing and is fully testable.
 */
public class Dhyaan {

    /** explicit "this matters" cues from the user - a strong pull on attention and memory. */
    private static final List<String> EMPHASIS = List.of(
        "important", "remember this", "remember that", "don't forget", "dont forget", "critical",
        "crucial", "urgent", "note this", "key point", "make sure", "!!!", "pay attention", "this matters");

    /** how much this moment deserves focus / is worth remembering, 0..1. Pure + static, word-bounded. */
    public static double salience(String text, Manas.Mood mood, Vivek.Level level) {
        double s = 0.20;   // baseline
        if (level == Vivek.Level.HARD) s += 0.30;
        else if (level == Vivek.Level.MEDIUM) s += 0.15;
        if (mood == Manas.Mood.URGENT || mood == Manas.Mood.FRUSTRATED
            || mood == Manas.Mood.ANXIOUS || mood == Manas.Mood.SAD) s += 0.35;   // strong feeling burns in
        else if (mood == Manas.Mood.GRATEFUL || mood == Manas.Mood.HAPPY) s += 0.15;
        if (text != null) {
            String t = text.toLowerCase();
            if (Words.hasAny(t, EMPHASIS)) s += 0.30;
            if (!t.isBlank() && t.split("\\s+").length >= 12) s += 0.10;   // a substantive ask, not a quip
        }
        return s < 0 ? 0 : (s > 1 ? 1 : s);
    }

    /** a moment salient enough to hold onto in the episodic timeline. */
    public static boolean worthKeeping(double salience) { return salience >= 0.5; }
}
