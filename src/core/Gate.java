import java.util.Scanner;
import java.util.Set;

public class Gate {

    /** The user's answer to an approval prompt. */
    public enum Decision { DENY, ALLOW_ONCE, ALLOW_ALWAYS }

    /** How approval is requested. The terminal uses stdin; the GUI supplies a dialog. */
    public interface Approver { Decision approve(Tool tool, Step step); }

    private final Scanner in;
    private Approver approver;   // null -> fall back to stdin (terminal)

    // "Allow always" memory: tool names the user has chosen to stop being asked about. Persisted so the choice
    // survives restarts. Only WRITE tools can be remembered (see approve) - DANGEROUS ones always re-confirm.
    private final Set<String> alwaysAllow = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.nio.file.Path allowFile;
    private final Svaraj svaraj;   // dynamic autonomy: may auto-approve a reversible, trusted, low-risk WRITE

    public Gate(Scanner in) {
        this(in, java.nio.file.Path.of(AppDirs.workspace(), "allowed_tools.txt"));
    }

    /** Test/advanced constructor: point the "always allow" store at a specific file. Svaraj's trust/audit
     *  stores live beside it, so tests (which pass a temp file) never touch the real ones. */
    Gate(Scanner in, java.nio.file.Path allowFile) {
        this.in = in;
        this.allowFile = allowFile;
        this.svaraj = new Svaraj(allowFile.resolveSibling("svaraj-trust.tsv"), allowFile.resolveSibling("svaraj-audit.txt"));
        loadAllow();
    }

    /** the dynamic-autonomy governor, for the HUD / an "autonomy" review. */
    public Svaraj svaraj() { return svaraj; }

    /** Route approval prompts somewhere other than stdin (e.g. a GUI dialog). */
    public void setApprover(Approver a) { this.approver = a; }

    /** tools the user has said "always allow" — for the HUD to show/manage. */
    public Set<String> alwaysAllowed() { return Set.copyOf(alwaysAllow); }

    /** forget an "always allow" grant (the user revokes it), so that tool asks again next time. */
    public void revokeAlways(String toolName) {
        if (alwaysAllow.remove(toolName)) saveAllow();
    }

    public boolean approve(Tool tool, Step step) {

        if (tool.risk() == Tool.Risk.SAFE) {
            return true;
        }

        // already granted a standing "always allow" for this tool -> don't ask again
        if (alwaysAllow.contains(tool.name())) {
            return true;
        }

        // ── VYOM BOUNDARY: total freedom inside his own domain ──────────────────
        // Vyom can self-upgrade, create tools, modify his own workspace without restriction.
        // Only operations OUTSIDE his boundary trigger approval. This is the foundational
        // contract: Vyom is Vyom — he governs his own world; the user governs theirs.
        if (isInsideVyomDomain(step)) {
            return true;
        }

        // Dynamic autonomy (Svaraj): a REVERSIBLE, well-trusted, low-risk WRITE may proceed WITHOUT asking -
        // trust earned from your past approvals, the action's risk re-checked here, and always undoable. It can
        // NEVER auto a DANGEROUS action (Svaraj returns false for anything but a reversible WRITE), so this only
        // ever skips an ask it had good, earned, reversible reason to skip. Every such action is audited.
        if (svaraj.autoApprove(tool.name(), tool.risk(), String.valueOf(step.args()))) {
            svaraj.recordAuto(tool.name(), String.valueOf(step.args()));
            System.out.println("  autonomy: acted on its own - " + tool.name() + " (reversible + trusted; undoable)");
            return true;
        }

        // GUI (or any custom) approver takes over when set
        if (approver != null) {
            Decision d = approver.approve(tool, step);
            if (d == Decision.DENY) svaraj.recordDenial(tool.name());   // a denial keeps this tool asking (no auto)
            else                    svaraj.recordApproval(tool.name()); // approvals earn trust toward autonomy
            if (d == Decision.ALLOW_ALWAYS) {
                // Only WRITE tools may be permanently trusted; DANGEROUS (shell.run, mac, fs.delete, tool.create,
                // console.run) always re-confirms even if "always" is chosen, so a standing grant can never green-
                // light arbitrary destructive actions later.
                if (tool.risk() == Tool.Risk.WRITE) { alwaysAllow.add(tool.name()); saveAllow(); }
                return true;
            }
            return d == Decision.ALLOW_ONCE;
        }

        // terminal fallback: ask on stdin (y = once, a = always, anything else = deny)
        System.out.println();
        System.out.println("  APPROVAL NEEDED");
        System.out.println("    tool: " + tool.name() + "  [" + tool.risk() + "]");
        System.out.println("    args: " + step.args());
        System.out.print("    allow? (y = once, a = always, n = no) ");

        if (!in.hasNextLine()) { svaraj.recordDenial(tool.name()); return false; }
        String answer = in.nextLine().strip().toLowerCase();
        if (answer.equals("a")) {
            svaraj.recordApproval(tool.name());
            if (tool.risk() == Tool.Risk.WRITE) { alwaysAllow.add(tool.name()); saveAllow(); }
            return true;
        }
        if (answer.equals("y")) { svaraj.recordApproval(tool.name()); return true; }
        svaraj.recordDenial(tool.name());
        return false;
    }

    /**
     * THE VYOM BOUNDARY: checks whether a step operates entirely within Vyom's own domain
     * (workspace, codebase, plugins). Inside → total freedom. Outside → must ask.
     */
    private static boolean isInsideVyomDomain(Step step) {
        if (step == null || step.args() == null) return false;
        String ws  = AppDirs.workspace().toLowerCase();
        String cwd = System.getProperty("user.dir", "").toLowerCase();
        String plugins = ws.contains("vyom-workspace") ? ws.replace("vyom-workspace", "plugins") : "";

        // Check all args for paths
        for (Object val : step.args().values()) {
            String v = String.valueOf(val).toLowerCase();
            // Only check values that look like absolute paths
            if (v.startsWith("/")) {
                boolean inside = v.startsWith(ws) || (!cwd.isEmpty() && v.startsWith(cwd))
                              || (!plugins.isEmpty() && v.startsWith(plugins));
                if (!inside) return false;   // any arg pointing outside → not in domain
            }
        }
        // If we got here, all paths (if any) are inside Vyom's domain
        // But only auto-approve if there IS at least one path arg (otherwise this isn't a file op)
        return step.args().values().stream()
                .anyMatch(v -> String.valueOf(v).toLowerCase().startsWith("/"));
    }

    private void loadAllow() {
        try {
            if (java.nio.file.Files.exists(allowFile))
                for (String line : java.nio.file.Files.readAllLines(allowFile)) {
                    String t = line.strip();
                    if (!t.isEmpty() && !t.startsWith("#")) alwaysAllow.add(t);
                }
        } catch (Exception ignored) {}
    }

    private void saveAllow() {
        try {
            java.nio.file.Files.createDirectories(allowFile.getParent());
            AppDirs.writeAtomic(allowFile, "# tools you chose to always allow (delete a line to be asked again)\n"
                    + String.join("\n", new java.util.TreeSet<>(alwaysAllow)) + "\n");
        } catch (Exception ignored) {}
    }
}
