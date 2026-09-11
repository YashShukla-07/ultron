import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * docker - container lifecycle management (ps, images, run, start, stop, restart, rm, logs, pull,
 * build, exec). This is broader than DockerBackend, which only execs commands inside one already-
 * running container; this tool creates/starts/stops/removes containers. WRITE-gated because most ops
 * change machine state; read ops (ps/images/logs) are harmless but share the same gate for simplicity.
 * Fills the "no container lifecycle management" gap.
 */
public class DockerTool implements Tool {

    public String name() { return "docker"; }

    public String description() {
        return "Manage Docker containers and images. Args: op (ps|images|run|start|stop|restart|rm|"
             + "logs|pull|exec), target (container name/id or image), command (for run/exec), and "
             + "extra (extra raw flags). 'ps' lists running containers; add extra='-a' for all.";
    }

    public List<String> argNames() { return List.of("op", "target", "command", "extra"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        if (!Proc.has("docker")) return ToolResult.fail("docker not installed or not on PATH");

        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op'");
        op = op.toLowerCase();
        String target  = Proc.str(args, "target");
        String command = Proc.str(args, "command");

        List<String> cmd = new ArrayList<>(List.of("docker"));
        switch (op) {
            case "ps"     -> { cmd.add("ps"); }
            case "images" -> { cmd.add("images"); }
            case "logs" -> {
                if (target == null) return ToolResult.fail("logs needs 'target'");
                cmd.addAll(List.of("logs", "--tail", "200", target));
            }
            case "start", "stop", "restart", "rm" -> {
                if (target == null) return ToolResult.fail(op + " needs 'target'");
                cmd.add(op); cmd.add(target);
            }
            case "pull" -> {
                if (target == null) return ToolResult.fail("pull needs 'target' (image)");
                cmd.add("pull"); cmd.add(target);
            }
            case "run" -> {
                if (target == null) return ToolResult.fail("run needs 'target' (image)");
                cmd.addAll(List.of("run", "-d"));   // detached; extra can override
                cmd.add(target);
                if (command != null) for (String t : command.split("\\s+")) if (!t.isBlank()) cmd.add(t);
            }
            case "exec" -> {
                if (target == null || command == null) return ToolResult.fail("exec needs 'target' and 'command'");
                cmd.addAll(List.of("exec", target, "sh", "-c", command));
            }
            default -> { return ToolResult.fail("unknown docker op: " + op); }
        }
        String extra = Proc.str(args, "extra");
        if (extra != null) {
            // insert flags right after the subcommand (index 2) so they apply to it
            int at = Math.min(2, cmd.size());
            List<String> flags = new ArrayList<>();
            for (String t : extra.split("\\s+")) if (!t.isBlank()) flags.add(t);
            cmd.addAll(at, flags);
        }
        return Proc.run(cmd, null, 120);
    }
}
