import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * journal - observability over Vyom's own runs (docs/JARVIS-ROADMAP.md, "Frontier gaps closed"). Every run
 * is journaled step-by-step (see {@link Journal}); this tool reads that history back so Vyom (and Yash) can
 * answer "what did you just do?", "why did that fail?", and "how often does X actually work?":
 *   op=list  [n]      -> recent runs, newest first, each with its outcome + step count
 *   op=show  id=<id>  -> the full step-by-step trace of one run (tool, status, output)
 *   op=stats [n]      -> an eval summary across all runs: completion/failure rates + the busiest tools
 * SAFE and read-only. A run's .log holds one `step|status|tool|output` line per step.
 */
public class JournalTool implements Tool {

    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final Path runsDir;

    public JournalTool() { this(Path.of(AppDirs.workspace(), "runs")); }
    /** test seam: read runs from an explicit directory. */
    JournalTool(Path runsDir) { this.runsDir = runsDir; }

    public String name() { return "journal"; }
    public String description() {
        return "Look back at Vyom's own runs. Args: op = list (recent runs + their outcome, optional n), "
             + "show (id = a run id from list -> its full step-by-step trace), or stats (optional n -> "
             + "completion & failure rates across all runs, plus the most-used tools). Read-only.";
    }
    public List<String> argNames() { return List.of("op", "id", "n"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (list|show|stats)");
        switch (op.toLowerCase()) {
            case "list" -> { return list(intArg(args, "n", 20, 200)); }
            case "show" -> {
                String id = Proc.str(args, "id");
                if (id == null) return ToolResult.fail("show needs 'id' (from op=list)");
                return show(id);
            }
            case "stats" -> { return stats(intArg(args, "n", 8, 50)); }
            default -> { return ToolResult.fail("unknown op: " + op + " (use list|show|stats)"); }
        }
    }

    private static int intArg(Map<String, Object> args, String k, int def, int max) {
        String s = Proc.str(args, k);
        if (s == null) return def;
        try { return Math.max(1, Math.min(max, Integer.parseInt(s.trim()))); } catch (NumberFormatException e) { return def; }
    }

    /** the .log files, newest first. */
    private List<File> logs() {
        File[] fs = runsDir.toFile().listFiles((d, n) -> n.endsWith(".log"));
        List<File> out = new ArrayList<>();
        if (fs != null) { out.addAll(List.of(fs)); out.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified())); }
        return out;
    }

    private ToolResult list(int n) {
        List<File> logs = logs();
        if (logs.isEmpty()) return ToolResult.ok("no runs journaled yet");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < logs.size() && i < n; i++) {
            File f = logs.get(i);
            List<String[]> rows = rows(f);
            sb.append(id(f)).append("  ").append(WHEN.format(Instant.ofEpochMilli(f.lastModified())))
              .append("  ").append(outcome(rows)).append("  ").append(rows.size()).append(" steps\n");
        }
        return ToolResult.ok(sb.toString().strip());
    }

    private ToolResult show(String id) {
        File f = runsDir.resolve(id + ".log").toFile();
        if (!f.isFile()) return ToolResult.fail("no run with id " + id + " (use op=list)");
        List<String[]> rows = rows(f);
        StringBuilder sb = new StringBuilder("run " + id + "  (" + outcome(rows) + ")\n");
        for (String[] r : rows) {
            String out = r.length >= 4 ? r[3].replace("\\n", " ") : "";
            if (out.length() > 200) out = out.substring(0, 200) + "…";
            sb.append("  ").append(r[0]).append(". ").append(r[1]).append("  ").append(r[2]);
            if (!out.isBlank()) sb.append("  — ").append(out);
            sb.append("\n");
        }
        return ToolResult.ok(sb.toString().strip());
    }

    private ToolResult stats(int topN) {
        List<File> logs = logs();
        if (logs.isEmpty()) return ToolResult.ok("no runs journaled yet");
        int completed = 0, failed = 0, declined = 0, stopped = 0;
        int stepsTotal = 0, stepsDone = 0;
        Map<String, Integer> toolUse = new LinkedHashMap<>();
        Map<String, Integer> toolFail = new LinkedHashMap<>();
        for (File f : logs) {
            List<String[]> rows = rows(f);
            switch (outcome(rows)) {
                case "ok" -> completed++;
                case "FAILED" -> failed++;
                case "DECLINED" -> declined++;
                case "STOPPED" -> stopped++;
                default -> {}
            }
            for (String[] r : rows) {
                stepsTotal++;
                if (r[1].equals("DONE")) stepsDone++;
                toolUse.merge(r[2], 1, Integer::sum);
                if (r[1].equals("FAILED")) toolFail.merge(r[2], 1, Integer::sum);
            }
        }
        int runs = logs.size();
        StringBuilder sb = new StringBuilder();
        sb.append(runs).append(" runs — ")
          .append(pct(completed, runs)).append(" completed, ")
          .append(pct(failed, runs)).append(" failed, ")
          .append(pct(declined, runs)).append(" declined");
        if (stopped > 0) sb.append(", ").append(pct(stopped, runs)).append(" stopped");
        sb.append("\nstep success: ").append(pct(stepsDone, stepsTotal)).append(" (").append(stepsDone).append("/").append(stepsTotal).append(")\n");
        sb.append("busiest tools:\n");
        toolUse.entrySet().stream()
               .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
               .limit(topN)
               .forEach(e -> sb.append("  ").append(e.getKey()).append("  ").append(e.getValue()).append(" uses")
                       .append(toolFail.getOrDefault(e.getKey(), 0) > 0 ? "  (" + toolFail.get(e.getKey()) + " failed)" : "")
                       .append("\n"));
        return ToolResult.ok(sb.toString().strip());
    }

    private static String pct(int part, int whole) {
        if (whole == 0) return "0%";
        return Math.round(100.0 * part / whole) + "%";
    }

    private static String id(File log) { return log.getName().replaceFirst("\\.log$", ""); }

    private List<String[]> rows(File log) {
        List<String[]> out = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(log.toPath())) {
                if (line.isBlank()) continue;
                String[] p = line.split("\\|", 4);
                if (p.length >= 3) out.add(p);
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** a run's overall outcome from its step statuses: any FAILED -> FAILED, else DECLINED/STOPPED, else ok. */
    private static String outcome(List<String[]> rows) {
        if (rows.isEmpty()) return "empty";
        boolean failed = false, declined = false, stopped = false, anyDone = false;
        for (String[] r : rows) {
            switch (r[1]) {
                case "FAILED" -> failed = true;
                case "DECLINED" -> declined = true;
                case "STOPPED" -> stopped = true;
                case "DONE" -> anyDone = true;
                default -> {}
            }
        }
        if (failed) return "FAILED";
        if (declined) return "DECLINED";
        if (stopped) return "STOPPED";
        return anyDone ? "ok" : "empty";
    }
}
