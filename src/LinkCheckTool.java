import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * LinkCheckTool (link.check) - analyse a URL for phishing/scam signals and open a VISUAL safety report
 * inside Vyom (a WebView dashboard: risk gauge, reputation tiles, signal cards).
 *
 * It runs scripts/checklink.py in --html mode, which performs the analysis WITHOUT ever opening the link
 * in a browser or running its scripts (headers/HTML fetched read-only; everything else offline). The script
 * writes a self-contained HTML report to /tmp and prints a VYOM_LINKREPORT marker that the GUI turns into a
 * framed report window.
 *
 * Risk = SAFE: this is a read-only, defensive check (it never opens the link, never writes user files, never
 * touches system state). Keeping it SAFE means routine "is this link safe?" checks don't need Gate approval.
 * The URL is passed as a separate process argument (no shell), so a crafted URL cannot inject a command.
 */
public class LinkCheckTool implements Tool {

    public String name() { return "link.check"; }
    public String description() { return "Check if a URL is a phishing/scam/malicious link and open a visual safety report inside Vyom. Analyses the link safely WITHOUT opening it. Arg: url."; }
    public List<String> argNames() { return List.of("url"); }
    public List<String> requiredArgs() { return List.of("url"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object u = args.get("url");
        if (u == null) return ToolResult.fail("missing arg: url");
        String url = u.toString().strip();
        if (url.isEmpty()) return ToolResult.fail("empty url");

        String home = System.getProperty("user.home");
        File script = new File(home, "ALPHAP/ultron/scripts/checklink.py");
        if (!script.exists()) return ToolResult.fail("checklink.py not found at " + script.getPath());

        // a macOS .app bundle launched from Finder has a minimal PATH and can't resolve a bare
        // "python3", so find an absolute interpreter. checklink.py is stdlib-only, so any python3
        // works (system /usr/bin/python3 is always present as a last resort).
        String py = "python3";
        for (String cand : new String[]{"/opt/homebrew/bin/python3", "/usr/local/bin/python3", "/usr/bin/python3"}) {
            if (new File(cand).canExecute()) { py = cand; break; }
        }

        try {
            // separate args (no shell) -> a crafted URL cannot inject a command
            Process p = new ProcessBuilder(py, script.getPath(), "--html", url)
                    .redirectErrorStream(false)
                    .start();
            String out = new String(p.getInputStream().readAllBytes()).strip();
            String err = new String(p.getErrorStream().readAllBytes()).strip();
            if (!p.waitFor(90, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return ToolResult.fail("link check timed out after 90s");
            }
            if (out.contains("VYOM_LINKREPORT")) return ToolResult.ok(out);
            // no marker -> surface whatever we got so the user isn't left blind
            String msg = out.isBlank() ? err : out;
            return ToolResult.fail("could not build report: " + (msg.isBlank() ? "no output" : msg));
        } catch (Exception e) {
            return ToolResult.fail("link check error: " + e.getMessage());
        }
    }
}
