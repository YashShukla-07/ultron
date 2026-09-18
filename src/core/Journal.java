import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Journal {

    private final Path logFile;
    private final Path planFile;

    public Journal(String runId) {
        this(Paths.get(AppDirs.workspace(), "runs"), runId);
    }

    /** Test seam: isolate a run's files in an explicit directory. */
    Journal(Path dir, String runId) {
        if (dir == null) throw new IllegalArgumentException("journal directory is required");
        if (runId == null || runId.isBlank()) throw new IllegalArgumentException("run id is required");
        this.logFile = dir.resolve(runId + ".log");
        this.planFile = dir.resolve(runId + ".plan");
    }

    public void record(int step, String tool, String status, String output) {
        try {
            Files.createDirectories(logFile.getParent());
            String safe = output == null ? "" : output.replace("\n", "\\n");
            Files.writeString(logFile, step + "|" + status + "|" + tool + "|" + safe + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.out.println("  journal write failed: " + e.getMessage());
        }
    }

    public Map<Integer, String> doneOutputs() {
        Map<Integer, String> done = new LinkedHashMap<>();
        if (!Files.exists(logFile)) return done;
        try {
            for (String line : Files.readAllLines(logFile)) {
                String[] p = line.split("\\|", 4);
                if (p.length >= 3 && p[1].equals("DONE")) {
                    String out = p.length == 4 ? p[3].replace("\\n", "\n") : "";
                    done.put(Integer.parseInt(p[0]), out);
                }
            }
        } catch (IOException e) {
            System.out.println("  journal read failed: " + e.getMessage());
        }
        return done;
    }

    public void savePlan(List<Step> steps) {
        try {
            Files.createDirectories(planFile.getParent());
            StringBuilder sb = new StringBuilder();
            for (Step s : steps) {
                sb.append(s.tool());
                for (Map.Entry<String, Object> e : s.args().entrySet()) {
                    String v = String.valueOf(e.getValue())
                            .replace("\\", "\\\\").replace("\n", "\\n").replace("|", "\\p");
                    sb.append("|").append(e.getKey()).append("=").append(v);
                }
                sb.append("\n");
            }
            Files.writeString(planFile, sb.toString());
        } catch (IOException e) {
            System.out.println("  plan save failed: " + e.getMessage());
        }
    }

    public List<Step> loadPlan() {
        List<Step> steps = new ArrayList<>();
        if (!Files.exists(planFile)) return steps;
        try {
            for (String line : Files.readAllLines(planFile)) {
                if (line.isBlank()) continue;
                String[] parts = line.split("\\|");
                String tool = parts[0];
                Map<String, Object> args = new LinkedHashMap<>();
                for (int i = 1; i < parts.length; i++) {
                    int eq = parts[i].indexOf('=');
                    if (eq <= 0) continue;
                    String key = parts[i].substring(0, eq);
                    String val = parts[i].substring(eq + 1)
                            .replace("\\p", "|").replace("\\n", "\n").replace("\\\\", "\\");
                    args.put(key, val);
                }
                steps.add(new Step(tool, args));
            }
        } catch (IOException e) {
            System.out.println("  plan load failed: " + e.getMessage());
        }
        return steps;
    }

    public boolean exists() { return Files.exists(planFile); }

    public static List<String> listRuns() {
        List<String> ids = new ArrayList<>();
        Path dir = Paths.get(AppDirs.workspace(), "runs");
        if (!Files.exists(dir)) return ids;
        try {
            Files.list(dir)
                 .filter(p -> p.toString().endsWith(".plan"))
                 .map(p -> p.getFileName().toString().replace(".plan", ""))
                 .sorted()
                 .forEach(ids::add);
        } catch (IOException ignored) {}
        return ids;
    }
}
