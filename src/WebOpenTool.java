import java.util.List;
import java.util.Map;

/**
 * WebOpenTool (web.open) - open a URL in Vyom's Chromium subsystem (a modern WebGL-capable browser) inside a
 * HUD frame. Like the media markers, the tool doesn't open anything itself: it returns a marker the GUI turns
 * into a Chromium WebFrame. SAFE (just views a page you asked for). Arg: url.
 */
public class WebOpenTool implements Tool {
    public String name() { return "web.open"; }
    public String description() { return "Open one OR MORE URLs in Vyom's Chromium browser (modern engine, WebGL), each in its own window. Arg: url (space- or comma-separated for several)."; }
    public List<String> argNames() { return List.of("url"); }
    public List<String> requiredArgs() { return List.of("url"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object u = args.get("url");
        if (u == null) return ToolResult.fail("missing arg: url");
        String raw = u.toString().strip();
        if (raw.isEmpty()) return ToolResult.fail("empty url");

        // Accept several URLs in one go (space- or comma-separated) -> one Chromium window each.
        StringBuilder out = new StringBuilder();
        int n = 0;
        for (String tok : raw.split("[\\s,]+")) {
            String url = tok.strip();
            if (url.isEmpty()) continue;
            if (n == 0) out.append("Opening in Chromium: ").append(raw).append("\n");
            out.append("VYOM_WEB\t").append(url).append("\n");
            n++;
        }
        if (n == 0) return ToolResult.fail("no usable url");
        String first = raw.split("[\\s,]+")[0].strip();
        if (GoldenEye.isUrl(first) || GoldenEye.isUrl(raw)) GoldenEye.ensureUp();
        return ToolResult.ok(out.toString().stripTrailing());
    }
}
