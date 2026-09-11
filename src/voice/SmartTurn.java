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
    /** prefix-stable live windows: long enough to sound like speech, short enough for first audio. */
    private static final int LIVE_WORDS = 12;
    private static final int COMMA_SPLIT_WORDS = 18;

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

    private static void chunk(List<String> out, String s, boolean includeTail) {
        ArrayList<String> bits = new ArrayList<>();
        if (s.contains(", ") && s.split("\\s+").length > COMMA_SPLIT_WORDS) {
            int cut = s.indexOf(", ");
            while (cut > 0) {
                String head = s.substring(0, cut + 1).strip();
                if (!head.isEmpty()) bits.add(head);
                s = s.substring(cut + 1).strip();
                cut = s.indexOf(", ");
                if (bits.size() > 6) break;
            }
        }
        if (!s.isEmpty()) bits.add(s);
        for (int b = 0; b < bits.size(); b++) {
            String bit = bits.get(b);
            String[] words = bit.split("\\s+");
            int i = 0;
            while (i + LIVE_WORDS <= words.length) {
                out.add(join(words, i, i + LIVE_WORDS));
                i += LIVE_WORDS;
            }
            boolean lastBit = b == bits.size() - 1;
            if (i < words.length && (includeTail || !lastBit || words.length - i >= LIVE_WORDS))
                out.add(join(words, i, words.length));
        }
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
