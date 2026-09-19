import java.util.List;
import java.util.Map;

/**
 * learn.background - turn Vyom's CONSTANT background learning on or off. When ON, Vyom keeps gathering and
 * consolidating knowledge even with the app window closed - a headless {@link VyomLearn} daemon runs the mind's
 * daemons for the whole login session (installed as a macOS LaunchAgent), until it's turned off or the Mac shuts
 * down. WRITE-risk because turning it on installs a login agent (a real system change), so the Gate confirms it.
 */
public class LearnTool implements Tool {

    public String name() { return "learn.background"; }
    public String description() {
        return "Turn Vyom's constant background learning on or off. Arg: state (on | off | status). ON keeps Vyom "
             + "gathering and consolidating knowledge even when the app is closed, until turned off or the Mac shuts down.";
    }
    public List<String> argNames() { return List.of("state"); }
    public Risk risk() { return Risk.WRITE; }   // ON installs a login agent - a real system change; gate it
    public String planHint() { return "turn Vyom's always-on background learning on or off (keeps learning with the app closed)"; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String s = Proc.str(args, "state");
        if (s == null || s.isBlank() || s.equalsIgnoreCase("status"))
            return ToolResult.ok("Background learning is currently " + (BackgroundLearning.enabled() ? "ON." : "OFF."));
        String v = s.strip().toLowerCase();
        boolean on  = v.equals("on") || v.equals("true") || v.equals("enable") || v.equals("start") || v.equals("yes");
        boolean off = v.equals("off") || v.equals("false") || v.equals("disable") || v.equals("stop") || v.equals("no");
        if (!on && !off) return ToolResult.fail("say 'on', 'off', or 'status'");
        return ToolResult.ok(BackgroundLearning.setEnabled(on));
    }
}
