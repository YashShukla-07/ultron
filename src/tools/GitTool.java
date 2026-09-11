import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * git - native version control without shelling out to an interactive command. Runs the real git
 * binary with an explicit argv (no shell -> no injection) in a chosen repo directory. Read ops
 * (status/log/diff/branch/show/remote) are harmless; write ops (add/commit/checkout/pull/init/clone)
 * and the shared-state op (push) run through the Gate like any WRITE tool. Fills the "no native VCS,
 * only raw shell" gap with a structured, planner-legible interface.
 */
public class GitTool implements Tool {

    public String name() { return "git"; }

    public String description() {
        return "Run a git operation in a repository. Args: op (status|log|diff|branch|show|remote|"
             + "add|commit|checkout|switch|pull|push|init|clone|stash), optional dir (repo path, default cwd), "
             + "message (for commit), name (branch/remote/url), and extra (extra raw flags). "
             + "Reads are safe; anything that changes the tree or pushes asks for approval first.";
    }

    public List<String> argNames() { return List.of("op", "dir", "message", "name", "extra"); }
    public List<String> requiredArgs() { return List.of("op"); }

    // One static risk per tool; git can modify the working tree and push, so gate it as WRITE.
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        if (!Proc.has("git")) return ToolResult.fail("git not installed");

        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op'");
        op = op.toLowerCase();

        String dir = Proc.str(args, "dir");
        File repo = dir != null ? new File(dir) : new File(System.getProperty("user.dir"));

        List<String> cmd = new ArrayList<>();
        cmd.add("git");
        switch (op) {
            case "status"  -> { cmd.add("status"); cmd.add("--short"); cmd.add("--branch"); }
            case "log"     -> { cmd.add("log"); cmd.add("--oneline"); cmd.add("-n"); cmd.add("20"); }
            case "diff"    -> cmd.add("diff");
            case "branch"  -> { cmd.add("branch"); cmd.add("-vv"); }
            case "remote"  -> { cmd.add("remote"); cmd.add("-v"); }
            case "show"    -> cmd.add("show");
            case "stash"   -> cmd.add("stash");
            case "add" -> {
                cmd.add("add");
                String n = Proc.str(args, "name");
                cmd.add(n != null ? n : "-A");
            }
            case "commit" -> {
                String msg = Proc.str(args, "message");
                if (msg == null) return ToolResult.fail("commit needs 'message'");
                cmd.addAll(List.of("commit", "-m", msg));
            }
            case "checkout", "switch" -> {
                String n = Proc.str(args, "name");
                if (n == null) return ToolResult.fail(op + " needs 'name' (branch)");
                cmd.add(op); cmd.add(n);
            }
            case "pull" -> cmd.add("pull");
            case "push" -> cmd.add("push");
            case "init" -> cmd.add("init");
            case "clone" -> {
                String url = Proc.str(args, "name");
                if (url == null) return ToolResult.fail("clone needs 'name' (repo url)");
                cmd.add("clone"); cmd.add(url);
            }
            default -> { return ToolResult.fail("unknown git op: " + op); }
        }
        String extra = Proc.str(args, "extra");
        if (extra != null) for (String tok : extra.split("\\s+")) if (!tok.isBlank()) cmd.add(tok);

        return Proc.run(cmd, repo, 60);
    }
}
