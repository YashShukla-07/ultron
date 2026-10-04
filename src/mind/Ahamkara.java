import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Ahamkara (अहंकार - "the I-maker", the sense of self) - Vyom's metacognition and self-model: the faculty
 * that watches his OWN thinking. Where Buddhi answers, Ahamkara asks "how sure am I of that answer, really?"
 * and - crucially - "what did I just fail to know?". It is the missing keystone of self-directed learning:
 *
 *   1. SELF-ASSESSMENT - after every answer, {@link #assess} grades Vyom's confidence in his own words
 *      (deterministic, model-free: it reads the answer for hedging and disclaimers). LOW / MEDIUM / HIGH.
 *
 *   2. LEARNING FROM ITS OWN IGNORANCE - when Vyom hedges or says he isn't sure, that question is filed as a
 *      GAP: an open thing he doesn't yet know. {@link Gyan} then prioritises researching the gaps over random
 *      seed topics, so the next time the same ground comes up, {@link Knowledge} grounds a confident answer.
 *      This is the human loop: notice what you don't know -> go find out -> know it next time. Vyom gets
 *      smarter exactly where he was weakest, not at random.
 *
 *   3. CALIBRATION / SELF-KNOWLEDGE - a running tally of how often he is sure vs. hedging vs. unsure, so Vyom
 *      carries a rough self-model of his own reliability ({@link #selfSummary}).
 *
 * Pure + static assessment (unit-testable without a model); the gap list and calibration persist atomically
 * under workspace/ahamkara, mirroring {@link Knowledge}. Deterministic and instant - it never calls a model,
 * so watching his own thinking never adds latency to a turn.
 */
public class Ahamkara {

    public enum Confidence { LOW, MEDIUM, HIGH }

    /** strong disclaimers -> Vyom does NOT actually know this: LOW confidence, and worth learning. */
    private static final List<String> UNSURE = List.of(
        "not sure", "i'm not sure", "im not sure", "i am not sure", "not certain", "i'm not certain",
        "i don't know", "i dont know", "i do not know", "no idea", "couldn't find", "could not find",
        "couldn't determine", "i cannot", "i can't", "unable to", "i'm unable", "don't have enough",
        "can't be sure", "hard to say", "unclear", "i'm uncertain", "i have no", "beyond my knowledge");

    /** softer hedges -> MEDIUM: an answer given, but qualified. Not a gap, just not rock-solid. */
    private static final List<String> HEDGE = List.of(
        "i think", "i believe", "probably", "perhaps", "likely", "might be", "may be", "possibly",
        "generally", "typically", "roughly", "approximately", "as far as i", "if i recall", "seems to",
        "i'd guess", "i would guess", "to some extent");

    private static final int MAX_GAPS = 400;

    private final Path dir;
    private final Deque<String> gaps = new ArrayDeque<>();   // open questions Vyom was unsure about (Gyan drains)
    private int nLow = 0, nMed = 0, nHigh = 0;               // calibration tally (persisted)

    public Ahamkara() { this(Paths.get(AppDirs.workspace(), "ahamkara")); }

    /** test seam: back the self-model with an explicit directory so unit tests never touch the real one. */
    Ahamkara(Path dir) {
        this.dir = dir;
        load();
    }

    /**
     * Grade the confidence of an answer from its own wording. Pure + static so it's fully unit-testable.
     * A strong disclaimer ("I'm not sure", "couldn't find") is LOW; a soft hedge ("probably", "I think") is
     * MEDIUM; a plain declarative answer with no hedging is HIGH. Blank / trivially short answers are LOW.
     */
    public static Confidence assess(String answer) {
        if (answer == null) return Confidence.LOW;
        String a = answer.strip().toLowerCase();
        if (a.length() < 3) return Confidence.LOW;
        if (Words.hasAny(a, UNSURE)) return Confidence.LOW;
        if (Words.hasAny(a, HEDGE))  return Confidence.MEDIUM;
        return Confidence.HIGH;
    }

    /**
     * Evidence-aware confidence: grade the wording, then correct it against whether the answer actually had
     * SUPPORT (grounded knowledge / live web / cited sources). Wording alone is fooled by a confident
     * hallucination and by an over-hedged but well-grounded answer; this closes both gaps a little:
     *   - reads HIGH but had NO support  -> capped at MEDIUM (a confident claim with nothing behind it),
     *   - reads LOW  but WAS supported   -> lifted to MEDIUM (hedged, yet actually grounded - trust it more).
     * Pure + static, so the calibration is unit-testable without a model.
     */
    public static Confidence assess(String answer, boolean supported) {
        Confidence base = assess(answer);
        if (base == Confidence.HIGH && !supported) return Confidence.MEDIUM;
        if (base == Confidence.LOW  &&  supported) return Confidence.MEDIUM;
        return base;
    }

    /** a rough 0..1 confidence, derived from {@link #assess} - handy for callers that want a number. */
    public static double score(String answer) {
        switch (assess(answer)) {
            case HIGH: return 0.9;
            case MEDIUM: return 0.6;
            default: return 0.2;
        }
    }

    /** evidence-aware 0..1 confidence (from {@link #assess(String, boolean)}): a confident-but-UNBACKED claim is
     *  capped to MEDIUM (0.6) — it carries real doubt a check could resolve — while a hedged-but-SUPPORTED answer
     *  is lifted to MEDIUM. This is the {@code confidence} input the Phase-5 EVC gate feeds to
     *  {@link Dhyaan#expectedValueOfControl}, so a confident hallucination (HIGH words, no backing) still scores
     *  as doubtful enough to be worth checking on a substantial turn. Pure + static. */
    public static double score(String answer, boolean supported) {
        switch (assess(answer, supported)) {
            case HIGH: return 0.9;
            case MEDIUM: return 0.6;
            default: return 0.2;
        }
    }

    /**
     * SURFACE the uncertainty: a short, honest calibration line to append when Vyom is genuinely UNSURE of an
     * answer, so the user knows how much to trust it - a reliable "trust badge" even when the answer's own
     * wording rambles. Returns "" (add nothing) unless ALL hold: the answer is LOW confidence, it is NOT a
     * fresh-data grounded synthesis (that's already trustworthy), the question is a real fact worth checking
     * (not a greeting, an opinion, or a "who are you"), and the answer does not already frame a check itself
     * (so it never double-flags). Pure + static, so the surfacing is unit-testable without a model.
     */
    public static String uncertaintyNote(String question, String answer, boolean grounded) {
        if (grounded || answer == null || answer.isBlank()) return "";
        if (assess(answer) != Confidence.LOW) return "";
        if (!worthFlagging(question)) return "";
        String a = answer.toLowerCase();
        if (a.contains("verify") || a.contains("double-check") || a.contains("double check")
                || a.contains("look it up") || a.contains("confirm this") || a.contains("want me to check")) return "";
        return "I'm not fully certain of this, so I'd double-check it before relying on it.";
    }

    /**
     * Evidence-aware surfacing: like {@link #uncertaintyNote(String, String, boolean)}, but an answer that only
     * read LOW from hedging yet WAS actually supported (grounded knowledge / live web) is lifted and no longer
     * nags the user, while a confident-but-unbacked claim still gets the honest caveat. Pure + static.
     */
    public static String uncertaintyNote(String question, String answer, boolean grounded, boolean supported) {
        if (grounded || answer == null || answer.isBlank()) return "";
        if (assess(answer, supported) != Confidence.LOW) return "";
        if (!worthFlagging(question)) return "";
        String a = answer.toLowerCase();
        if (a.contains("verify") || a.contains("double-check") || a.contains("double check")
                || a.contains("look it up") || a.contains("confirm this") || a.contains("want me to check")) return "";
        return "I'm not fully certain of this, so I'd double-check it before relying on it.";
    }

    /** a real, checkable factual question - not a greeting/command, not about Vyom himself, not a pure opinion. */
    private static boolean worthFlagging(String question) {
        if (question == null) return false;
        String q = question.strip();
        if (q.length() < 8) return false;
        String l = q.toLowerCase();
        return !l.matches(".*\\b(who are you|your name|how are you|what are you|what should i"
                + "|what do you think|in your opinion|should i)\\b.*");
    }

    /**
     * Watch one answer: grade it, update the calibration tally, and - if Vyom was UNSURE - file the question
     * as a gap to research later. Returns the confidence so the caller can react. The question is only stored
     * as a gap when it looks like a real, researchable knowledge question (a plain length gate keeps out
     * greetings and giant web-synthesis blobs). Never throws.
     */
    public synchronized Confidence noteAnswer(String question, String answer) {
        Confidence c = assess(answer);
        switch (c) {
            case HIGH: nHigh++; break;
            case MEDIUM: nMed++; break;
            default: nLow++;
        }
        if (c == Confidence.LOW) addGap(question);
        saveCalibration();
        return c;
    }

    /** file an open question Vyom couldn't confidently answer (deduped, capped, persisted). */
    private synchronized void addGap(String question) {
        if (question == null) return;
        String q = question.strip().replaceAll("\\s+", " ");
        if (q.length() < 8 || q.length() > 160) return;   // skip trivial ("hi") and giant grounded blobs
        gaps.remove(q);
        gaps.addLast(q);
        while (gaps.size() > MAX_GAPS) gaps.removeFirst();
        saveGaps();
    }

    public synchronized boolean hasGaps() { return !gaps.isEmpty(); }

    /** Gyan consumes a gap to research it: the oldest open gap, removed so it isn't re-researched forever. */
    public synchronized String takeGap() {
        String g = gaps.pollFirst();
        if (g != null) saveGaps();
        return g;
    }

    /** immutable snapshot of the open gaps (for the HUD / tests). */
    public synchronized List<String> gaps() { return new ArrayList<>(gaps); }

    /** Vyom's self-model in one line: how sure he tends to be, and how many things he knows he doesn't know. */
    public synchronized String selfSummary() {
        return "self: sure " + nHigh + " · hedged " + nMed + " · unsure " + nLow
             + (gaps.isEmpty() ? "" : " · " + gaps.size() + " open gap" + (gaps.size() == 1 ? "" : "s"));
    }

    // ---- persistence (atomic, mirrors Knowledge) ----

    private void load() {
        try {
            Path g = dir.resolve("gaps.txt");
            if (Files.exists(g))
                for (String line : Files.readAllLines(g)) if (!line.isBlank()) gaps.addLast(line.strip());
            while (gaps.size() > MAX_GAPS) gaps.removeFirst();
            Path c = dir.resolve("calibration.txt");
            if (Files.exists(c)) {
                for (String line : Files.readAllLines(c)) {
                    String[] kv = line.split("=", 2);
                    if (kv.length != 2) continue;
                    int v = safeInt(kv[1].strip());
                    switch (kv[0].strip()) {
                        case "high": nHigh = v; break;
                        case "medium": nMed = v; break;
                        case "low": nLow = v; break;
                        default: break;
                    }
                }
            }
        } catch (IOException e) {
            System.out.println("  ahamkara load failed: " + e.getMessage());
        }
    }

    private void saveGaps() {
        try {
            Files.createDirectories(dir);
            AppDirs.writeAtomic(dir.resolve("gaps.txt"),
                    String.join("\n", gaps) + (gaps.isEmpty() ? "" : "\n"));
        } catch (IOException e) {
            System.out.println("  ahamkara gaps save failed: " + e.getMessage());
        }
    }

    private void saveCalibration() {
        try {
            Files.createDirectories(dir);
            AppDirs.writeAtomic(dir.resolve("calibration.txt"),
                    "high=" + nHigh + "\nmedium=" + nMed + "\nlow=" + nLow + "\n");
        } catch (IOException e) {
            System.out.println("  ahamkara calibration save failed: " + e.getMessage());
        }
    }

    private static int safeInt(String s) {
        try { return Math.max(0, Integer.parseInt(s)); } catch (NumberFormatException e) { return 0; }
    }
}
