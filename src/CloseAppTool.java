import java.util.List;
import java.util.Map;

public class CloseAppTool implements Tool {

    private final Backends backends;

    public CloseAppTool(Backends backends) { this.backends = backends; }

    public String name() { return "app.close"; }
    public String description() { return "Close/quit a Mac application by name, e.g. Spotify or Safari."; }
    public List<String> argNames() { return List.of("name"); }
    public Risk risk() { return Risk.SAFE; }   // a graceful quit (apps still prompt to save), like app.open

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object app = args.get("name");
        if (app == null) return ToolResult.fail("missing arg: name");

        String appName = app.toString().strip();
        if (appName.isEmpty()) return ToolResult.fail("empty app name");

        // graceful quit via AppleScript; escape any embedded quotes in the name
        String safe = appName.replace("\"", "\\\"");
        ToolResult r = backends.get("local").run("osascript -e 'quit app \"" + safe + "\"'");
        if (r.ok()) return ToolResult.ok("closed " + appName);
        return r;
    }
}
