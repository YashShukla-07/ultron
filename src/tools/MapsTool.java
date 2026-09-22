import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * maps - open a place or directions in Apple Maps. Vyom had no geo/route capability at all. This builds a
 * maps:// URL and hands it to `open`, so it launches the native Maps app.
 *   query=<place>                 -> search/show a place
 *   from=<A> to=<B>               -> driving directions from A to B (query optional)
 * SAFE: it just opens Maps (like app.open) - no data leaves the machine beyond the place names in the URL,
 * which the user asked to look up.
 */
public class MapsTool implements Tool {

    public String name() { return "maps"; }
    public String description() {
        return "Open Apple Maps to a place or to directions. Args: query (a place/address to show), OR "
             + "from and to (for directions). Launches the Maps app.";
    }
    public List<String> argNames() { return List.of("query", "from", "to"); }
    public List<String> requiredArgs() { return List.of(); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() { return "use me to show a place or get directions in Maps"; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String query = Proc.str(args, "query");
        String from = Proc.str(args, "from");
        String to = Proc.str(args, "to");
        if (query == null && to == null)
            return ToolResult.fail("need 'query' (a place) or 'to' (a destination for directions)");
        if (!Proc.has("open")) return ToolResult.fail("'open' not available (macOS only)");

        String url;
        if (to != null) {
            StringBuilder u = new StringBuilder("maps://?daddr=").append(enc(to));
            if (from != null) u.append("&saddr=").append(enc(from));
            u.append("&dirflg=d");   // driving
            url = u.toString();
        } else {
            url = "maps://?q=" + enc(query);
        }
        ToolResult r = Proc.run(List.of("open", url), 15);
        if (!r.ok()) return r;
        return ToolResult.ok(to != null ? ("Opened directions to " + to + (from != null ? " from " + from : ""))
                                        : ("Opened Maps for \"" + query + "\""));
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
}
