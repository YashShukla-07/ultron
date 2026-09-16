import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * The live {@link Tool} behind a no-code {@link PluginSpec}. A SHELL spec runs its command template on the
 * local backend; an HTTP spec issues the authored request and returns the response. {@code {arg}} placeholders
 * in the templated fields are this tool's arguments — substituted at call time (URL values are URL-encoded).
 *
 * Risk is whatever the author set, so every use is Gate-checked at that level (a POST that mutates remote
 * state should be authored as WRITE/DANGEROUS). HTTP output is capped so a large body can't flood the transcript.
 */
public class PluginTool implements Tool {

    private static final int MAX_OUT = 8000;

    private final PluginSpec spec;
    private final List<String> args;
    private final Backends backends;

    public PluginTool(PluginSpec spec, Backends backends) {
        this.spec = spec;
        this.args = spec.args();
        this.backends = backends;
    }

    public PluginSpec spec() { return spec; }
    public String name() { return spec.name; }
    public String description() { return spec.description; }
    public Risk risk() { return spec.risk; }
    public List<String> argNames() { return args; }

    public ToolResult run(Map<String, Object> a) {
        if (Abort.stopped()) return Abort.stoppedResult();
        return spec.kind == PluginSpec.Kind.HTTP ? runHttp(a) : runShell(a);
    }

    private ToolResult runShell(Map<String, Object> a) {
        String cmd = spec.cmd;
        for (String arg : args) {
            Object v = a.get(arg);
            if (v == null) return ToolResult.fail("missing arg: " + arg);
            cmd = cmd.replace("{" + arg + "}", v.toString());
        }
        return backends.get("local").run(cmd);
    }

    private ToolResult runHttp(Map<String, Object> a) {
        String url = subst(spec.url, a, true);
        if (url == null) return ToolResult.fail("missing arg in url");
        String headers = subst(spec.headers, a, false);
        String body = subst(spec.body, a, false);
        if (headers == null || body == null) return ToolResult.fail("missing arg in request");
        try {
            HttpRequest.BodyPublisher pub = body.isBlank()
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body);
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .method(spec.method, pub);

            boolean hasUa = false, hasCt = false;
            for (String line : headers.split("[\\n;]")) {
                int c = line.indexOf(':');
                if (c <= 0) continue;
                String k = line.substring(0, c).strip(), v = line.substring(c + 1).strip();
                if (k.equalsIgnoreCase("user-agent")) hasUa = true;
                if (k.equalsIgnoreCase("content-type")) hasCt = true;
                try { b.header(k, v); } catch (IllegalArgumentException ignore) { /* restricted header, skip */ }
            }
            if (!hasUa) b.header("User-Agent", Http.nextUa());
            if (!body.isBlank() && !hasCt) b.header("Content-Type", "application/json");

            HttpResponse<String> resp = Http.CLIENT.send(b.build(), HttpResponse.BodyHandlers.ofString());
            String out = "HTTP " + resp.statusCode() + "\n" + cap(resp.body());
            return resp.statusCode() < 400 ? ToolResult.ok(out) : ToolResult.fail(out);
        } catch (Exception e) {
            return ToolResult.fail("request failed: " + e.getMessage());
        }
    }

    /** Substitute every {@code {arg}} placeholder; when {@code url} is true each value is URL-encoded.
     *  Returns null if a placeholder's argument was not supplied. */
    private String subst(String tpl, Map<String, Object> a, boolean url) {
        if (tpl == null || tpl.isEmpty()) return tpl == null ? "" : tpl;
        String out = tpl;
        for (String arg : args) {
            if (!out.contains("{" + arg + "}")) continue;
            Object v = a.get(arg);
            if (v == null) return null;
            String s = v.toString();
            if (url) s = URLEncoder.encode(s, StandardCharsets.UTF_8);
            out = out.replace("{" + arg + "}", s);
        }
        return out;
    }

    private static String cap(String s) {
        if (s == null) return "";
        return s.length() <= MAX_OUT ? s : s.substring(0, MAX_OUT) + "\n… (" + (s.length() - MAX_OUT) + " more chars)";
    }
}
