import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * spotlight - system-wide search by CONTENT, over macOS's mdfind (the Spotlight index). fs.find only walks
 * Vyom's allowed folders by filename; this finds a file anywhere Spotlight indexes, by what's INSIDE it or
 * by name - "the invoice that mentions Acme", "that screenshot from last week".
 *   query=<text>            (required) - Spotlight query string
 *   onlyin=<dir>            (optional) - restrict to a folder
 *   max=<n>                 (optional, default 25) - cap the results
 * SAFE: read-only. Returns matching paths (one per line).
 */
public class SpotlightTool implements Tool {

    public String name() { return "spotlight"; }
    public String description() {
        return "Search the whole Mac by CONTENT or name via Spotlight (mdfind) - finds a file anywhere by "
             + "what's inside it, not just its name. Args: query (required), optional onlyin (a folder to "
             + "restrict to), optional max (default 25). Read-only; returns matching file paths.";
    }
    public List<String> argNames() { return List.of("query", "onlyin", "max"); }
    public List<String> requiredArgs() { return List.of("query"); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() {
        return "reach for me to locate a file ANYWHERE on the Mac by its contents (fs.find only searches allowed folders by name)";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String query = Proc.str(args, "query");
        if (query == null) return ToolResult.fail("spotlight needs 'query'");
        if (!Proc.has("mdfind")) return ToolResult.fail("mdfind not available (macOS only)");

        int max = 25;
        String m = Proc.str(args, "max");
        if (m != null) try { max = Math.max(1, Math.min(500, Integer.parseInt(m.strip()))); } catch (NumberFormatException ignore) {}

        List<String> argv = new ArrayList<>(List.of("mdfind"));
        String onlyin = Proc.str(args, "onlyin");
        if (onlyin != null) { argv.add("-onlyin"); argv.add(onlyin.replaceFirst("^~", System.getProperty("user.home"))); }
        argv.add(query);

        ToolResult r = Proc.run(argv, 30);
        if (!r.ok()) return r;
        String out = r.output() == null ? "" : r.output().strip();
        if (out.isEmpty()) return ToolResult.ok("(no files matched \"" + query + "\")");
        String[] lines = out.split("\\R");
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(lines.length, max);
        for (int i = 0; i < shown; i++) sb.append(lines[i]).append('\n');
        if (lines.length > shown) sb.append("… and ").append(lines.length - shown).append(" more");
        return ToolResult.ok(sb.toString().strip());
    }
}
