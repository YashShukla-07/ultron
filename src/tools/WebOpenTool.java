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

        // Golden Eye special-case FIRST: block until the dev server is actually up, then
        // build the marker with the RESOLVED URL (port might be 5173, 4000, etc - GoldenEye
        // auto-detects whichever port the dev server ends up binding to).
        String first = raw.split("[\\s,]+")[0].strip();
        boolean isGolden = GoldenEye.isUrl(first) || GoldenEye.isUrl(raw);
        if (isGolden) {
            if (!GoldenEye.ensureUp()) {
                return ToolResult.fail(
                    "Golden Eye dev server didn't come up. Check " + GoldenEye.LOG
                    + " for npm errors, or start it manually: "
                    + "cd ~/ALPHAP/ultron/runtime/golden_gods_eye && npm run dev");
            }
            // Rewrite the request to use the port the server actually bound to.
            raw = GoldenEye.url();
        }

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
        return ToolResult.ok(out.toString().stripTrailing());
    }
}
