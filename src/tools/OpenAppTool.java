import java.util.List;
import java.util.Map;

public class OpenAppTool implements Tool {

    private final Backends backends;

    public OpenAppTool(Backends backends) { this.backends = backends; }

    public String name() { return "app.open"; }
    public String description() { return "Open a Mac application by name, e.g. Safari or Calculator."; }
    public List<String> argNames() { return List.of("name"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object app = args.get("name");
        if (app == null) return ToolResult.fail("missing arg: name");

        String appName = app.toString().strip();
        if (appName.isEmpty()) return ToolResult.fail("empty app name");

        ToolResult r = backends.get("local").run("open -a \"" + appName + "\"");
        if (r.ok()) return ToolResult.ok("opened " + appName);
        return r;
    }
}
