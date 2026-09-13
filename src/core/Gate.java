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

    public Gate(Scanner in) {
        this(in, java.nio.file.Path.of(AppDirs.workspace(), "allowed_tools.txt"));
    }

    /** Test/advanced constructor: point the "always allow" store at a specific file. */
    Gate(Scanner in, java.nio.file.Path allowFile) {
        this.in = in;
        this.allowFile = allowFile;
        loadAllow();
    }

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

        // GUI (or any custom) approver takes over when set
        if (approver != null) {
            Decision d = approver.approve(tool, step);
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

        if (!in.hasNextLine()) return false;
        String answer = in.nextLine().strip().toLowerCase();
        if (answer.equals("a")) {
            if (tool.risk() == Tool.Risk.WRITE) { alwaysAllow.add(tool.name()); saveAllow(); }
            return true;
        }
        return answer.equals("y");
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
