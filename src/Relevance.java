import java.util.HashSet;
import java.util.Set;

/**
 * Relevance - tiny lexical scoring for retrieval (docs/JARVIS-ROADMAP.md #4). Not true semantic embeddings,
 * but a zero-cost, no-model way to rank stored memories/lessons by word overlap with the current goal, so
 * only the relevant ones are fed to the planner instead of the whole list.
 */
public final class Relevance {

    private Relevance() {}

    /** significant lowercase word tokens (>= 3 chars) of a string. */
    public static Set<String> tokens(String s) {
        Set<String> out = new HashSet<>();
        if (s == null) return out;
        for (String w : s.toLowerCase().split("[^a-z0-9]+"))
            if (w.length() >= 3) out.add(w);
        return out;
    }

    /** how many of the query tokens appear in the text (case-insensitive substring). */
    public static int score(String text, Set<String> query) {
        if (text == null || query.isEmpty()) return 0;
        String t = text.toLowerCase();
        int n = 0;
        for (String w : query) if (t.contains(w)) n++;
        return n;
    }
}
