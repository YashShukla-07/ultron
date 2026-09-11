import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Playbook - success-driven learning: the positive mirror of {@link Lessons}. When a planned goal
 * SUCCEEDS, Vyom records a compact note of the approach that worked ("goal -> tool -> tool"), and the
 * most relevant notes are fed back into the planner so a NEW-but-similar goal reuses a proven approach
 * instead of re-deriving one. Lessons teach what to avoid; the Playbook teaches what works.
 *
 * Where PlanCache replays the exact same goal instantly, the Playbook generalises across similar goals.
 * Kept small and recent (rolling window), deduped, and persisted separately from user Memory and Lessons
 * so the three never pollute each other. Deterministic and instant - no model call to record.
 */
public class Playbook {

    private static final int MAX = 40;
    private final Path file;
    private final Deque<String> plays = new ArrayDeque<>();

    public Playbook() {
        this(Paths.get(AppDirs.workspace(), "playbook.txt"));
    }

    /** test seam: back the store with an explicit file so unit tests never touch the real one. */
    Playbook(Path file) {
        this.file = file;
        load();
    }

    /** record the tool-chain that satisfied a goal (deduped, most-recent-wins, capped). */
    public synchronized void record(String goal, List<Step> plan) {
        if (goal == null || plan == null || plan.isEmpty()) return;
        StringBuilder chain = new StringBuilder();
        for (int i = 0; i < plan.size(); i++)
            chain.append(i == 0 ? "" : " -> ").append(plan.get(i).tool());
        record("'" + goal.strip().replaceAll("\\s+", " ") + "' -> " + chain);
    }

    /** record a raw approach note (deduped, most-recent-wins, capped). */
    public synchronized void record(String play) {
        if (play == null) return;
        String p = play.strip().replaceAll("\\s+", " ");
        if (p.length() > 200) p = p.substring(0, 200) + " …";
        if (p.isEmpty()) return;
        plays.remove(p);                        // move a repeat to the front instead of duplicating
        plays.addLast(p);
        while (plays.size() > MAX) plays.removeFirst();
        save();
    }

    public synchronized boolean isEmpty() { return plays.isEmpty(); }

    /**
     * retrieval: the approaches most RELEVANT to the goal (by word overlap), capped at k. Unlike Lessons,
     * an approach that does NOT overlap the goal is never shown - a proven route for an unrelated task is
     * pure noise in the planner prompt, however few are stored.
     */
    public synchronized String forPrompt(String goal, int k) {
        if (plays.isEmpty()) return "";
        java.util.List<String> all = new java.util.ArrayList<>(plays);
        java.util.List<String> picked;
        if (goal == null || goal.isBlank()) {
            picked = all.size() <= k ? all : all.subList(all.size() - k, all.size());
        } else {
            java.util.Set<String> q = Relevance.tokens(goal);
            all.sort((a, b) -> Integer.compare(Relevance.score(b, q), Relevance.score(a, q)));
            picked = new java.util.ArrayList<>();
            for (String p : all) {
                if (Relevance.score(p, q) == 0 || picked.size() >= k) break;   // only what actually overlaps
                picked.add(p);
            }
            if (picked.isEmpty()) return "";
        }
        StringBuilder sb = new StringBuilder("\nApproaches that worked before (reuse when they fit the goal):\n");
        for (String p : picked) sb.append("- ").append(p).append("\n");
        return sb.toString();
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) if (!line.isBlank()) plays.addLast(line.strip());
            while (plays.size() > MAX) plays.removeFirst();
        } catch (IOException e) {
            System.out.println("  playbook load failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            AppDirs.writeAtomic(file, String.join("\n", plays) + (plays.isEmpty() ? "" : "\n"));
        } catch (IOException e) {
            System.out.println("  playbook save failed: " + e.getMessage());
        }
    }
}
