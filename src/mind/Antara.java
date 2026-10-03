import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Antara (अन्तर - "the inner sense of another") - Vyom's THEORY OF MIND about Yash: a model not of the world, nor
 * of durable facts ({@link Memory}), nor of what happened ({@link Smriti}), but of what Yash already KNOWS. A
 * good assistant doesn't re-explain what you understand, nor gloss over what's new to you - it pitches to where
 * your head is. This is that faculty: the difference between a script and someone who actually knows you.
 *
 * It learns cheaply and deterministically - no model call. Every real question Yash asks deposits its topic
 * words ({@link Relevance#tokens}); a word he keeps returning to becomes "established" (he's worked in that area),
 * and {@link #read} then reads a new question against that map: heavy overlap with established ground -> he knows
 * this, be concise; all-new words -> it's fresh for him, explain from the ground up; anything in between -> stay
 * out of the way (empty). The directive is woven into the answer prompt, so depth tracks Yash, not a default.
 *
 * Persisted, capped, and decayed lightly over time so stale areas fade. A complete no-op until he's asked enough
 * to have a knowledge profile at all. Owned by {@link Buddhi}; pure scoring core so it's fully unit-testable.
 */
public class Antara {

    private static final int MAX_TOPICS   = 5000;   // cap the profile
    private static final int FAMILIAR_MIN = 3;     // a topic word seen this often is "established" for Yash

    private final Path file;
    private final Map<String, Integer> topics = new LinkedHashMap<>();   // topic word -> how often Yash has engaged it

    public Antara() { this(Paths.get(AppDirs.workspace(), "antara", "topics.txt")); }

    /** test seam: back the profile with an explicit file so unit tests never touch the real one. */
    Antara(Path file) { this.file = file; load(); }

    /** learn from a real question Yash asked: its topic words deepen his knowledge profile. Deterministic, instant. */
    public synchronized void note(String goal) {
        if (goal == null) return;
        for (String t : Relevance.tokens(goal)) topics.merge(t, 1, Integer::sum);
        while (topics.size() > MAX_TOPICS) evictLowest();
        save();
    }

    /**
     * Read how familiar Yash is with a question's subject, and return the depth directive - or "" when there's no
     * clear signal (most turns). Pure over the current profile, so it's deterministic and testable.
     */
    public synchronized String read(String question) {
        Set<String> q = Relevance.tokens(question);
        if (q.size() < 2) return "";                    // too little to judge
        int profileDepth = 0;                           // how much of a model of Yash we actually have yet
        for (int c : topics.values()) if (c >= FAMILIAR_MIN) profileDepth++;
        if (profileDepth < 3) return "";                // too thin to pitch depth - stay neutral until he has a profile
        int established = 0;
        for (String t : q) if (topics.getOrDefault(t, 0) >= FAMILIAR_MIN) established++;
        double frac = established / (double) q.size();
        if (established >= 2 && frac >= 0.5)
            return "Yash already knows this area well - he's worked in it before, so be concise and skip the basics unless he asks.";
        if (established == 0 && q.size() >= 3)
            return "This area looks new for Yash - explain it properly, from the ground up.";
        return "";
    }

    /**
     * true once Vyom has an actual model of Yash — at least three established topics (count >= FAMILIAR_MIN).
     * The cheap precondition for the theory-of-mind enrichment to <b>fire</b> at all (Phase 2, BRAIN-ROADMAP
     * §D Phase 2 acceptance #1: "Antara only with a profile"): below this, {@link #read} always returns "", so
     * firing would only ever empty-inject — default-closed until a profile exists (Part 15, the dedicated
     * user-model). Pure over the current profile, so it's deterministic and matches {@link #read}'s own gate.
     */
    public synchronized boolean hasProfile() {
        int depth = 0;
        for (int c : topics.values()) if (c >= FAMILIAR_MIN) depth++;
        return depth >= 3;
    }

    /** immutable snapshot of the established topics (count >= FAMILIAR_MIN), for the HUD / tests. */
    public synchronized List<String> established() {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : topics.entrySet()) if (e.getValue() >= FAMILIAR_MIN) out.add(e.getKey());
        return out;
    }

    private void evictLowest() {
        String lowest = null; int min = Integer.MAX_VALUE;
        for (Map.Entry<String, Integer> e : topics.entrySet())
            if (e.getValue() < min) { min = e.getValue(); lowest = e.getKey(); }
        if (lowest != null) topics.remove(lowest);
    }

    // ---- persistence (atomic, mirrors his other faculties) ----
    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) {
                int eq = line.lastIndexOf('=');
                if (eq <= 0) continue;
                try { topics.put(line.substring(0, eq).strip(), Math.max(0, Integer.parseInt(line.substring(eq + 1).strip()))); }
                catch (NumberFormatException ignore) {}
            }
        } catch (IOException e) {
            System.out.println("  antara load failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> e : topics.entrySet()) sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
            AppDirs.writeAtomic(file, sb.toString());
        } catch (IOException e) {
            System.out.println("  antara save failed: " + e.getMessage());
        }
    }
}
