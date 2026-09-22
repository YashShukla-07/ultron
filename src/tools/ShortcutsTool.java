import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * shortcuts - run the user's Apple Shortcuts. This is a force multiplier: a single tool bridges Vyom to the
 * user's entire existing automation library (and, through it, HomeKit and dozens of app actions) with no new
 * per-integration code. Over the `shortcuts` CLI:
 *   op=list                       -> the names of all installed shortcuts
 *   op=run name=… [input=…]        -> run a shortcut, optionally passing text input; returns its result
 * WRITE: a shortcut can do anything the user built it to do (send messages, toggle devices), so running one
 * is gated. Listing is read-only but shares the WRITE floor.
 */
public class ShortcutsTool implements Tool {

    public String name() { return "shortcuts"; }
    public String description() {
        return "Run the user's Apple Shortcuts. Args: op (list|run). list = names of installed shortcuts; "
             + "run name=… [input=…] = run one (optionally passing text input) and return its output. "
             + "Bridges to any automation or HomeKit scene the user has built as a Shortcut.";
    }
    public List<String> argNames() { return List.of("op", "name", "input"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() {
        return "use me when the user refers to one of THEIR shortcuts by name, or wants a HomeKit scene/automation they built";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (list|run)");
        if (!Proc.has("shortcuts")) return ToolResult.fail("the 'shortcuts' CLI isn't available (needs macOS 12+)");

        switch (op.toLowerCase()) {
            case "list" -> {
                return Proc.run(List.of("shortcuts", "list"), 30);
            }
            case "run" -> {
                String name = Proc.str(args, "name");
                if (name == null) return ToolResult.fail("run needs 'name' (a shortcut's exact name)");
                List<String> argv = new ArrayList<>(List.of("shortcuts", "run", name));
                String input = Proc.str(args, "input");
                if (input != null) { argv.add("--input-path"); argv.add("-"); }   // read input from stdin
                // shortcuts writes the result to stdout; feed input over stdin when given.
                ToolResult r = (input == null) ? Proc.run(argv, 120)
                                               : Proc.runWithInput(argv, input, 120);
                if (!r.ok()) return r;
                String out = r.output() == null ? "" : r.output().strip();
                return ToolResult.ok(out.isEmpty() ? ("ran shortcut \"" + name + "\"") : out);
            }
            default -> { return ToolResult.fail("unknown op: " + op + " (use list|run)"); }
        }
    }
}
