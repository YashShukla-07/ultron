import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * sync - mirror a directory to or from another machine (or another disk) with rsync, closing the "no
 * syncing of state/files across devices" gap. The remote is any rsync target: a local path, or
 * user@host:/path over SSH. A preview (dry-run) shows what would change before anything moves. WRITE
 * and can delete on the far side when mirror=true, so it is gated; reads/writes only what rsync does.
 */
public class SyncTool implements Tool {

    private final FileAccess access;
    public SyncTool(FileAccess access) { this.access = access; }

    public String name() { return "sync"; }

    public String description() {
        return "Sync a folder across devices with rsync. Args: op (push|pull|preview), local (path), "
             + "remote (rsync target: a path, or user@host:/path over SSH), optional mirror ('true' to "
             + "delete extraneous files on the destination). push = local->remote, pull = remote->local, "
             + "preview = dry-run push showing changes.";
    }

    public List<String> argNames() { return List.of("op", "local", "remote", "mirror"); }
    public List<String> requiredArgs() { return List.of("op", "local", "remote"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        if (!Proc.has("rsync")) return ToolResult.fail("rsync not installed");
        String op = Proc.str(args, "op");
        String localArg = Proc.str(args, "local");
        String remote = Proc.str(args, "remote");
        if (op == null || localArg == null || remote == null)
            return ToolResult.fail("need 'op', 'local' and 'remote'");

        Path localP = access.resolve(localArg);
        if (localP == null) return ToolResult.fail("cannot resolve local path: " + localArg);
        // trailing slash => sync contents of the dir, matching rsync's own convention
        String local = localP.toString();
        if (localArg.endsWith("/") && !local.endsWith("/")) local += "/";

        boolean mirror = "true".equalsIgnoreCase(Proc.str(args, "mirror"));
        List<String> cmd = new ArrayList<>(List.of("rsync", "-az", "--human-readable"));
        if (mirror) cmd.add("--delete");

        switch (op.toLowerCase()) {
            case "preview" -> { cmd.add("--dry-run"); cmd.add("-v"); cmd.add(local); cmd.add(remote); }
            case "push"    -> { cmd.add(local); cmd.add(remote); }
            case "pull"    -> { cmd.add(remote); cmd.add(local); }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }
        ToolResult r = Proc.run(cmd, null, 600);
        if (!r.ok()) return r;
        return ToolResult.ok((op.equalsIgnoreCase("preview") ? "dry-run:\n" : "synced:\n")
                + (r.output().isEmpty() ? "(in sync, nothing to transfer)" : r.output()));
    }
}
