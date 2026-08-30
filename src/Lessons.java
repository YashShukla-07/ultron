import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Lessons - error-driven learning (docs/JARVIS-ROADMAP.md #6). When an attempt fails, Vyom records a short
 * lesson; those lessons are fed back into the planner so it avoids repeating the same mistake. Kept small
 * and recent (a rolling window) and persisted, separate from user Memory so the two never pollute each other.
 * Deterministic and instant - no model call to record a lesson.
 */
public class Lessons {

    private static final int MAX = 40;
    private final Path file;
    private final Deque<String> lessons = new ArrayDeque<>();

    public Lessons() {
        this.file = Paths.get(System.getProperty("user.home"), "vyom-workspace", "lessons.txt");
        load();
    }

    /** record a failure lesson (deduped, most-recent-wins, capped). */
    public synchronized void record(String lesson) {
        if (lesson == null) return;
        String l = lesson.strip().replaceAll("\\s+", " ");
        if (l.isEmpty() || l.length() > 200) { if (l.length() > 200) l = l.substring(0, 200) + " …"; }
        if (l.isEmpty()) return;
        lessons.remove(l);                       // move a repeat to the front instead of duplicating
        lessons.addLast(l);
        while (lessons.size() > MAX) lessons.removeFirst();
        save();
    }

    public synchronized boolean isEmpty() { return lessons.isEmpty(); }

    public String forPrompt() { return forPrompt(null, Integer.MAX_VALUE); }

    /** #4 retrieval: the lessons most RELEVANT to the goal (by word overlap), not the whole store. */
    public synchronized String forPrompt(String goal, int k) {
        if (lessons.isEmpty()) return "";
        java.util.List<String> all = new java.util.ArrayList<>(lessons);
        java.util.List<String> picked;
        if (goal == null || goal.isBlank() || all.size() <= k) {
            picked = all;
        } else {
            java.util.Set<String> q = Relevance.tokens(goal);
            all.sort((a, b) -> Integer.compare(Relevance.score(b, q), Relevance.score(a, q)));
            picked = Relevance.score(all.get(0), q) == 0
                    ? new java.util.ArrayList<>(lessons).subList(Math.max(0, lessons.size() - k), lessons.size())
                    : all.subList(0, k);
        }
        StringBuilder sb = new StringBuilder("\nLessons from past attempts (avoid repeating these mistakes):\n");
        for (String l : picked) sb.append("- ").append(l).append("\n");
        return sb.toString();
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) if (!line.isBlank()) lessons.addLast(line.strip());
            while (lessons.size() > MAX) lessons.removeFirst();
        } catch (IOException e) {
            System.out.println("  lessons load failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, String.join("\n", lessons) + (lessons.isEmpty() ? "" : "\n"));
        } catch (IOException e) {
            System.out.println("  lessons save failed: " + e.getMessage());
        }
    }
}
