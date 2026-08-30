import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class Memory {

    private final Path file;
    private final List<String> facts = new ArrayList<>();

    public Memory() {
        this.file = Paths.get(System.getProperty("user.home"), "vyom-workspace", "memory.txt");
        load();
    }

    public void remember(String fact) {
        facts.add(fact);
        save();
    }

    public boolean forget(int index) {
        if (index < 1 || index > facts.size()) return false;
        facts.remove(index - 1);
        save();
        return true;
    }

    public List<String> all() { return facts; }

    public boolean isEmpty() { return facts.isEmpty(); }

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
            Files.createDirectories(file.getParent());
            Files.writeString(file, String.join("\n", facts) + (facts.isEmpty() ? "" : "\n"));
        } catch (IOException e) {
            System.out.println("  memory save failed: " + e.getMessage());
        }
    }
}