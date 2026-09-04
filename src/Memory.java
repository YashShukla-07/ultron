import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class Memory {

    private final Path file;
    private final List<String> facts = new ArrayList<>();
    private final SemanticIndex semantic;   // meaning-based recall when an embed model is present; else lexical

    public Memory() {
        this.file = Paths.get(AppDirs.workspace(), "memory.txt");
        this.semantic = new SemanticIndex(Paths.get(AppDirs.workspace(), "memvec.txt"));
        load();
    }

    private static final int MAX = 200;   // cap so the store (dumped/retrieved each turn) can't grow forever

    public synchronized void remember(String fact) {
        if (fact == null) return;
        String f = fact.strip();
        if (f.isEmpty()) return;
        facts.remove(f);                  // dedup: a repeat moves to the most-recent end, not a duplicate
        facts.add(f);
        while (facts.size() > MAX) facts.remove(0);
        save();
    }

    public synchronized boolean forget(int index) {
        if (index < 1 || index > facts.size()) return false;
        facts.remove(index - 1);
        save();
        return true;
    }

    public synchronized List<String> all() { return new ArrayList<>(facts); }

    public synchronized boolean isEmpty() { return facts.isEmpty(); }

    /** an immutable snapshot of the current facts (for Manthan's background consolidation). */
    public synchronized List<String> snapshot() { return new ArrayList<>(facts); }

    /**
     * Replace the ENTIRE fact list with a consolidated one (used by Manthan). Deduped, capped, persisted.
     * A best-effort backup of the previous file is written first so a bad consolidation is recoverable.
     */
    public synchronized void replaceAll(List<String> newFacts) {
        if (newFacts == null) return;
        backup();
        facts.clear();
        for (String f : newFacts) {
            if (f == null) continue;
            String s = f.strip();
            if (s.isEmpty()) continue;
            facts.remove(s);
            facts.add(s);
        }
        while (facts.size() > MAX) facts.remove(0);
        save();
    }

    /** copy the current memory file to memory.bak (best-effort; never throws). */
    private void backup() {
        try {
            if (Files.exists(file))
                Files.copy(file, file.resolveSibling("memory.bak"),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ignored) {}
    }

    public String forPrompt() { return forPrompt(null, Integer.MAX_VALUE); }

    /**
     * #4 retrieval: return only the top-k facts most RELEVANT to the goal (by word overlap) instead of
     * dumping the whole list - so memory scales as it grows. Small lists (<=k) or no goal return everything.
     */
    public synchronized String forPrompt(String goal, int k) {
        if (facts.isEmpty()) return "";
        java.util.List<String> picked = relevant(goal, k);
        if (picked.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nKnown facts about the user and their setup:\n");
        for (String f : picked) sb.append("- ").append(f).append("\n");
        return sb.toString();
    }

    private java.util.List<String> relevant(String goal, int k) {
        if (goal == null || goal.isBlank() || facts.size() <= k) return new java.util.ArrayList<>(facts);
        // semantic recall first (by meaning); returns null when no embed model is available -> lexical below.
        java.util.List<String> sem = semantic.topK(goal, new java.util.ArrayList<>(facts), k);
        if (sem != null) return sem;
        java.util.Set<String> q = Relevance.tokens(goal);
        java.util.List<String> sorted = new java.util.ArrayList<>(facts);
        sorted.sort((a, b) -> Integer.compare(Relevance.score(b, q), Relevance.score(a, q)));
        if (Relevance.score(sorted.get(0), q) == 0)                       // nothing matched -> most recent k
            return new java.util.ArrayList<>(facts.subList(Math.max(0, facts.size() - k), facts.size()));
        return new java.util.ArrayList<>(sorted.subList(0, k));
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) {
                if (!line.isBlank()) facts.add(line.strip());
            }
        } catch (IOException e) {
            System.out.println("  memory load failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            AppDirs.writeAtomic(file, String.join("\n", facts) + (facts.isEmpty() ? "" : "\n"));
        } catch (IOException e) {
            System.out.println("  memory save failed: " + e.getMessage());
        }
    }
}