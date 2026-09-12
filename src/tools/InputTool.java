import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * input - coordinate-level mouse & keyboard control (docs/JARVIS-ROADMAP.md, "Frontier gaps closed":
 * computer-use / vision-grounded GUI control). Vyom could read the screen (screen.read) and script apps
 * that expose AppleScript/accessibility (mac, a11y), but had no way to just CLICK a point or TYPE into
 * whatever's focused - the thing computer-use agents do. This adds it, on top of `cliclick`:
 *   op=click|doubleclick|rightclick|move  x= y=
 *   op=drag                               x= y= x2= y2=
 *   op=type                               text=
 *   op=key                                key=   (e.g. return, esc, tab, space, arrow-down)
 * Pair it with screen.read to find WHERE to act, then act. WRITE: it drives the real cursor/keyboard, so
 * every call is gated. Honest when unavailable: it names the one-line install if `cliclick` is missing.
 */
public class InputTool implements Tool {

    public String name() { return "input"; }
    public String description() {
        return "Control the mouse and keyboard by coordinate (computer-use). Args: op = click / doubleclick / "
             + "rightclick / move (x, y) · drag (x, y, x2, y2) · type (text) · key (key, e.g. return, esc, tab). "
             + "Use screen.read first to find where to act. Needs cliclick (brew install cliclick).";
    }
    public List<String> argNames() { return List.of("op", "x", "y", "x2", "y2", "text", "key"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }   // drives the real cursor/keyboard -> gated

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (click|doubleclick|rightclick|move|drag|type|key)");
        op = op.toLowerCase();

        // Build the cliclick command, validating THIS op's required args first (so arg errors are
        // deterministic whether or not cliclick is installed - the missing-args message never depends on it).
        List<String> cmd = new ArrayList<>();
        switch (op) {
            case "click", "doubleclick", "rightclick", "move" -> {
                Integer x = intArg(args, "x"), y = intArg(args, "y");
                if (x == null || y == null) return ToolResult.fail(op + " needs integer x and y");
                String verb = switch (op) { case "doubleclick" -> "dc"; case "rightclick" -> "rc"; case "move" -> "m"; default -> "c"; };
                cmd.add(verb + ":" + x + "," + y);
            }
            case "drag" -> {
                Integer x = intArg(args, "x"), y = intArg(args, "y"), x2 = intArg(args, "x2"), y2 = intArg(args, "y2");
                if (x == null || y == null || x2 == null || y2 == null) return ToolResult.fail("drag needs x, y, x2, y2");
                cmd.add("dd:" + x + "," + y);   // drag down at start
                cmd.add("du:" + x2 + "," + y2); // drag up at end
            }
            case "type" -> {
                String text = Proc.str(args, "text");
                if (text == null) return ToolResult.fail("type needs 'text'");
                cmd.add("t:" + text);
            }
            case "key" -> {
                String key = Proc.str(args, "key");
                if (key == null) return ToolResult.fail("key needs 'key' (e.g. return, esc, tab, space, arrow-down)");
                cmd.add("kp:" + key.toLowerCase());
            }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }

        if (!Proc.has("cliclick"))
            return ToolResult.fail("cliclick isn't installed - run: brew install cliclick (needed for coordinate mouse/keyboard control)");

        List<String> argv = new ArrayList<>();
        argv.add("cliclick");
        argv.addAll(cmd);
        ToolResult r = Proc.run(argv, null, 20);
        if (r.ok()) return ToolResult.ok(op + " done");
        // cliclick present but refused -> almost always the macOS Accessibility permission for this app.
        String err = r.error() == null ? "" : r.error();
        if (err.toLowerCase().contains("not allowed") || err.toLowerCase().contains("accessibility"))
            return ToolResult.fail("blocked by macOS - grant Vyom Accessibility control in System Settings > Privacy & Security > Accessibility");
        return ToolResult.fail(err.isBlank() ? "input failed" : err);
    }

    private static Integer intArg(Map<String, Object> args, String k) {
        String s = Proc.str(args, k);
        if (s == null) return null;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return null; }
    }
}
