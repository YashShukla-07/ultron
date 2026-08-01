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

    public String forPrompt() {
        if (facts.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nKnown facts about the user and their setup:\n");
        for (String f : facts) sb.append("- ").append(f).append("\n");
        return sb.toString();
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