import java.util.List;
import java.util.Map;

/**
 * checkpoint - browse and roll back the automatic snapshots Vyom takes before every file mutation
 * (docs/JARVIS-ROADMAP.md, "Frontier gaps closed"). The engine snapshots a file's current bytes just before fs.write /
 * fs.edit / fs.delete / fs.move touches it; this tool is how those snapshots are used:
 *   op=list [n]       -> the most recent snapshots (id, when, tool, kind, path)
 *   op=diff  id=<id>  -> what restoring that snapshot would change back (a unified diff)
 *   op=restore id=<id>-> roll that file back to the saved state (or delete a file Vyom created)
 * WRITE: restore rewrites a file, so the whole tool is gated - the Gate asks before any rollback.
 */
public class CheckpointTool implements Tool {

    private final Checkpoints checkpoints;

    public CheckpointTool(Checkpoints checkpoints) { this.checkpoints = checkpoints; }

    public String name() { return "checkpoint"; }

    public String description() {
        return "Undo a file change Vyom made. Snapshots are taken automatically before every file "
             + "write/edit/delete/move. Args: op = list (recent snapshots, optional n = how many), "
             + "diff (id = an id from list -> shows what a restore would change back), "
             + "restore (id = an id from list -> rolls that file back, or deletes a file Vyom created).";
    }

    public List<String> argNames() { return List.of("op", "id", "n"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }   // restore mutates a file -> gated

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (list|diff|restore)");
        switch (op.toLowerCase()) {
            case "list" -> {
                int n = 20;
                String ns = Proc.str(args, "n");
                if (ns != null) try { n = Math.max(1, Math.min(200, Integer.parseInt(ns.trim()))); } catch (NumberFormatException ignored) {}
                return ToolResult.ok(checkpoints.list(n));
            }
            case "diff" -> {
                String id = Proc.str(args, "id");
                if (id == null) return ToolResult.fail("diff needs 'id' (from op=list)");
                return checkpoints.diff(id);
            }
            case "restore" -> {
                String id = Proc.str(args, "id");
                if (id == null) return ToolResult.fail("restore needs 'id' (from op=list)");
                return checkpoints.restore(id);
            }
            default -> { return ToolResult.fail("unknown op: " + op + " (use list|diff|restore)"); }
        }
    }
}
