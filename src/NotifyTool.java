import java.util.List;
import java.util.Map;

/**
 * notify.send - post a native macOS Notification Center banner, optionally with a sound. Uses
 * osascript's `display notification`. Fills part of the "no OS notifications" gap. SAFE: it only
 * shows the user a banner, nothing destructive or outbound.
 */
public class NotifyTool implements Tool {

    public String name() { return "notify.send"; }

    public String description() {
        return "Show a macOS notification banner. Args: message (required), optional title "
             + "(default 'Vyom'), subtitle, and sound (e.g. 'Glass', 'Ping') to play a chime.";
    }

    public List<String> argNames() { return List.of("message", "title", "subtitle", "sound"); }
    public List<String> requiredArgs() { return List.of("message"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String msg = Proc.str(args, "message");
        if (msg == null) return ToolResult.fail("need 'message'");
        String title = Proc.str(args, "title"); if (title == null) title = "Vyom";
        String subtitle = Proc.str(args, "subtitle");
        String sound = Proc.str(args, "sound");

        StringBuilder s = new StringBuilder("display notification ")
                .append(Osa.quote(msg))
                .append(" with title ").append(Osa.quote(title));
        if (subtitle != null) s.append(" subtitle ").append(Osa.quote(subtitle));
        if (sound != null) s.append(" sound name ").append(Osa.quote(sound));

        ToolResult r = Proc.run(List.of("osascript", "-e", s.toString()), 10);
        return r.ok() ? ToolResult.ok("notified") : r;
    }
}
