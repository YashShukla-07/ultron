import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ToolAudit - an EXTREME, whole-app check that every registered tool is actually USABLE by Vyom, not just
 * present. It boots the real VyomCore (the same wiring the app uses) and, for every tool in the registry,
 * verifies the full path a planned step travels:
 *   1. metadata - non-blank name + description, non-null risk, requiredArgs ⊆ argNames (so the model can
 *      see it in the catalog and fill it), and no duplicate names.
 *   2. parse    - AiPlanner.parse() accepts a line naming the tool (this is the exact bug that silently
 *      dropped ~27 tools before: registered but not in parse()'s allowlist).
 *   3. validate - Validator accepts a well-formed step for it (registry-driven, so it should always agree).
 * Prints a per-tool table and exits non-zero if ANY tool is unreachable or malformed. Run manually:
 *   java ... ToolAudit
 */
public class ToolAudit {

    public static void main(String[] args) {
        VyomCore core = new VyomCore(new java.util.Scanner(""), s -> {});
        Registry reg = core.registry;
        // A fresh planner over the fully-populated registry: its constructor syncs parse()'s vocab to EVERY
        // registered tool (including ones registered after the app's own planner, e.g. agent.run).
        new AiPlanner(reg, core.memory, core.lessons, core.playbook, core.router, core.conversation);
        Validator validator = new Validator(reg);

        List<Tool> all = new ArrayList<>(reg.all());
        System.out.println("=== TOOL AUDIT — " + all.size() + " registered tools ===\n");
        System.out.printf("%-22s %-10s %-6s %-6s %-6s  %s%n", "tool", "risk", "parse", "valid", "meta", "args");
        System.out.println("-".repeat(90));

        Set<String> seen = new HashSet<>();
        List<String> problems = new ArrayList<>();

        for (Tool t : all) {
            String name = t.name();
            List<String> issues = new ArrayList<>();

            // 1. metadata
            if (name == null || name.isBlank()) issues.add("blank name");
            if (!seen.add(name)) issues.add("DUPLICATE name");
            if (t.description() == null || t.description().isBlank()) issues.add("blank description");
            if (t.risk() == null) issues.add("null risk");
            List<String> argNames = t.argNames() == null ? List.of() : t.argNames();
            for (String req : (t.requiredArgs() == null ? List.<String>of() : t.requiredArgs()))
                if (!argNames.contains(req)) issues.add("requiredArg '" + req + "' not in argNames");
            boolean metaOk = issues.isEmpty();

            // 2. parse — can the planner's parser keep a step naming this tool?
            List<Step> parsed = AiPlanner.parse(name + " | _probe=1");
            boolean parseOk = !parsed.isEmpty() && parsed.get(0).tool().equals(name);
            if (!parseOk) issues.add("PARSE DROPS IT (not in parse allowlist)");

            // 3. validate — build a minimal well-formed step (required args filled with a dummy value)
            Map<String, Object> a = new LinkedHashMap<>();
            for (String req : (t.requiredArgs() == null ? List.<String>of() : t.requiredArgs())) a.put(req, "x");
            List<String> vp = validator.check(List.of(new Step(name, a)));
            boolean validOk = vp.isEmpty();
            if (!validOk) issues.add("VALIDATOR rejects a minimal step: " + vp);

            System.out.printf("%-22s %-10s %-6s %-6s %-6s  %s%n",
                name, t.risk(), yn(parseOk), yn(validOk), yn(metaOk), argNames);
            if (!issues.isEmpty()) problems.add(name + " -> " + String.join("; ", issues));
        }

        System.out.println("\n" + "=".repeat(90));
        if (problems.isEmpty()) {
            System.out.println("ALL " + all.size() + " TOOLS OK — every registered tool is parseable, validatable, and well-formed.");
            System.exit(0);
        } else {
            System.out.println("PROBLEMS (" + problems.size() + "):");
            for (String p : problems) System.out.println("  ✗ " + p);
            System.exit(1);
        }
    }

    private static String yn(boolean b) { return b ? "ok" : "FAIL"; }
}
