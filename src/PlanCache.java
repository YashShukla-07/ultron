import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PlanCache {

    private final Path file;
    private final Map<String, List<Step>> cache = new LinkedHashMap<>();

    public PlanCache() {
        this.file = Paths.get(System.getProperty("user.home"), "vyom-workspace", "plancache.txt");
        load();
    }

    private String key(String goal) {
        return goal.strip().toLowerCase().replaceAll("\\s+", " ");
    }

    public List<Step> get(String goal) {
        return cache.get(key(goal));
    }

    public void put(String goal, List<Step> plan) {
        cache.put(key(goal), plan);
        save();
    }

    public int size() { return cache.size(); }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, List<Step>> e : cache.entrySet()) {
                sb.append(e.getKey()).append("\t").append(serialize(e.getValue())).append("\n");
            }
            Files.writeString(file, sb.toString());
        } catch (IOException e) {
            System.out.println("  plancache save failed: " + e.getMessage());
        }
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) {
                int tab = line.indexOf('\t');
                if (tab < 0) continue;
                String g = line.substring(0, tab);
                List<Step> steps = deserialize(line.substring(tab + 1));
                if (!steps.isEmpty()) cache.put(g, steps);
            }
        } catch (Exception e) {
            System.out.println("  plancache load failed: " + e.getMessage());
        }
    }

    private String serialize(List<Step> plan) {
        List<String> parts = new ArrayList<>();
        for (Step s : plan) {
            StringBuilder one = new StringBuilder(s.tool());
            for (Map.Entry<String, Object> a : s.args().entrySet()) {
                String v = String.valueOf(a.getValue())
                        .replace("\\", "\\\\").replace("\n", "\\n")
                        .replace("|", "\\p").replace(";;", "\\s");
                one.append("|").append(a.getKey()).append("=").append(v);
            }
            parts.add(one.toString());
        }
        return String.join(" ;; ", parts);
    }

    private List<Step> deserialize(String s) {
        List<Step> steps = new ArrayList<>();
        for (String chunk : s.split(" ;; ")) {
            String[] parts = chunk.split("\\|");
            if (parts.length == 0 || parts[0].isBlank()) continue;
            String tool = parts[0].strip();
            Map<String, Object> args = new LinkedHashMap<>();
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                if (eq <= 0) continue;
                String k = parts[i].substring(0, eq);
                String v = parts[i].substring(eq + 1)
                        .replace("\\s", ";;").replace("\\p", "|")
                        .replace("\\n", "\n").replace("\\\\", "\\");
                args.put(k, v);
            }
            steps.add(new Step(tool, args));
        }
        return steps;
    }
}
