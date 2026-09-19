import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * SmartTurn - portable end-of-turn (Pipecat Smart Turn idea, no extra model).
 *
 * Silence VAD alone cuts people off on "and then…". This looks at the transcript:
 * trailing fillers / incomplete grammar → WAIT; a finished command or punctuated
 * sentence → END. A hard silence cap still ends the turn so we never hang.
 *
 * Independent of any OS voice API. Optional ear-sidecar models can refine later.
 */
public final class SmartTurn {

    private static final Set<String> FILLER = Set.of(
            "and", "or", "but", "the", "a", "an", "um", "uh", "er", "ah",
            "like", "so", "to", "of", "if", "when", "because", "with", "for",
            "from", "into", "about");
    private static final Set<String> COMMAND = Set.of(
            "open", "close", "play", "stop", "search", "find", "show", "run",
            "write", "read", "list", "go", "set", "make", "create", "delete",
            "remind", "call", "send", "tell", "what's", "what", "who", "where");
    public static final int HARD_CAP_MS = 900;
    public static final int MIN_WAIT_MS = 240;
    /** prefix-stable live windows: long enough to sound like speech, short enough for first audio.
     *  The first window is short so the first audio lands fast; the rest are wide enough to carry
     *  prosody. Both are fixed, so a window that has already been spoken never changes width. */
    private static final int FIRST_WORDS = 5;
    private static final int LIVE_WORDS = 15;
    /** never cut a clause shorter than this at a comma - a one-word clause is a stutter, not a pause. */
    private static final int MIN_CLAUSE_WORDS = 3;

    private SmartTurn() {}

    public enum Decision { WAIT, END }

    /**
     * @param text        latest transcript (may be empty on pure silence)
     * @param silenceMs   how long the VAD has been in silence
     */
    public static Decision decide(String text, int silenceMs) {
        if (silenceMs >= HARD_CAP_MS) return Decision.END;
        if (text == null || text.isBlank())
            return silenceMs >= 420 ? Decision.END : Decision.WAIT;
        String s = text.toLowerCase(Locale.ROOT).strip();
        if (VaaniLex.isInterrupt(s)) return Decision.END;
        if (VaaniLex.wakeIndex(s) >= 0 && VaaniLex.stripWake(s).isEmpty()) return Decision.END;
        if (incomplete(s) && silenceMs < HARD_CAP_MS) return Decision.WAIT;
        char last = s.charAt(s.length() - 1);
        if (last == '.' || last == '!' || last == '?') return Decision.END;
        if (last == ',' || last == ';' || last == '-' || s.endsWith("...") || s.endsWith("…"))
            return silenceMs >= HARD_CAP_MS ? Decision.END : Decision.WAIT;
        String[] w = s.split("\\s+");
        String tail = w[w.length - 1].replaceAll("[^a-z']", "");
        if (FILLER.contains(tail)) return Decision.WAIT;
        if ((tail.equals("what") || tail.equals("how") || tail.equals("why") || tail.equals("when")
                || tail.equals("who") || tail.equals("where")) && silenceMs < 720)
            return Decision.WAIT;
        for (String tok : w) {
            String t = tok.replaceAll("[^a-z']", "");
            if (COMMAND.contains(t) && silenceMs >= MIN_WAIT_MS) return Decision.END;
        }
        return silenceMs >= 620 ? Decision.END : Decision.WAIT;
    }

    private static boolean incomplete(String s) {
        return s.endsWith(" i want") || s.endsWith(" i need") || s.endsWith(" i'd like")
                || s.equals("i want") || s.equals("i need") || s.equals("can you")
                || s.equals("could you")
                || (s.startsWith("i want to") && s.split("\\s+").length < 5)
                || (s.startsWith("can you") && s.split("\\s+").length < 4)
                || (s.startsWith("could you") && s.split("\\s+").length < 4)
                || (s.startsWith("please") && s.split("\\s+").length < 3);
    }

    /**
     * Streaming STT flush: the transcript has been stable across two partials.
     * Treat that as a short pause and commit if the thought looks finished.
     */
    public static boolean streamCommit(String text) {
        if (text == null || text.isBlank()) return false;
        if (VaaniLex.wakeIndex(text) >= 0 && VaaniLex.stripWake(text).isEmpty()) return false;
        return decide(text, 400) == Decision.END;
    }

    /** split reply into speakable clauses so TTS can start on the first sentence. */
    public static List<String> clauses(String text) {
        return pack(text, true);
    }

    /** clauses ready to speak while tokens still arrive (holds a short unfinished tail). */
    public static List<String> liveReady(String text) {
        return pack(text, false);
    }

    private static List<String> pack(String text, boolean includeTail) {
        if (text == null || text.isBlank()) return List.of();
        String t = text.strip();
        String[] raw = t.split("(?<=[.!?])\\s+");
        ArrayList<String> out = new ArrayList<>();
        for (int i = 0; i < raw.length; i++) {
            String s = raw[i].strip();
            if (s.isEmpty()) continue;
            boolean last = i == raw.length - 1;
            boolean complete = !last || t.endsWith(".") || t.endsWith("!") || t.endsWith("?");
            chunk(out, s, complete || includeTail);
        }
        if (includeTail && out.isEmpty()) out.add(t);
        return out;
    }

    /**
     * Cut one sentence into speakable windows.
     *
     * Every boundary is decided from text at or before it, so windows are append-only: a clause
     * already handed to TTS can never be re-partitioned when more tokens arrive. (The old version
     * switched a whole sentence to comma-splitting once it grew past a word count, which moved
     * boundaries under text that had already been spoken - the reply then repeated a phrase.)
     */
    private static void chunk(List<String> out, String s, boolean includeTail) {
        String[] words = s.split("\\s+");
        int i = 0;
        while (true) {
            int window = out.isEmpty() ? FIRST_WORDS : LIVE_WORDS;
            if (i + window > words.length) break;     // hold until a full window has arrived
            int end = commaCut(words, i, i + window);
            out.add(join(words, i, end));
            i = end;
        }
        if (i < words.length && includeTail) out.add(join(words, i, words.length));
    }

    /**
     * End a window at the sentence's own pause when there is one inside it, so the clause break
     * lands on a comma instead of mid-phrase. Looks only within the window, which is already
     * fixed by the time it is emitted - so the cut never moves.
     */
    private static int commaCut(String[] w, int from, int to) {
        for (int i = from + MIN_CLAUSE_WORDS - 1; i < to - 1; i++)
            if (w[i].endsWith(",")) return i + 1;
        return to;
    }

    private static String join(String[] w, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (i > from) sb.append(' ');
            sb.append(w[i]);
        }
        return sb.toString();
    }
}
