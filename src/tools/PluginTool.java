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
    private static final java.util.regex.Pattern SECRET = java.util.regex.Pattern.compile("\\$\\{(\\w+)\\}");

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
        java.util.List<String> missing = new java.util.ArrayList<>();
        String cmd = expandSecrets(spec.cmd, missing);
        if (!missing.isEmpty()) return secretFail(missing);
        for (String arg : args) {
            Object v = a.get(arg);
            if (v == null) return ToolResult.fail("missing arg: " + arg);
            cmd = cmd.replace("{" + arg + "}", v.toString());
        }
        return backends.get("local").run(cmd);
    }

    private ToolResult runHttp(Map<String, Object> a) {
        java.util.List<String> missing = new java.util.ArrayList<>();
        String url = expandSecrets(spec.url, missing);
        String headers = expandSecrets(spec.headers, missing);
        String body = expandSecrets(spec.body, missing);
        if (!missing.isEmpty()) return secretFail(missing);
        url = subst(url, a, true);
        if (url == null) return ToolResult.fail("missing arg in url");
        headers = subst(headers, a, false);
        body = subst(body, a, false);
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
            // A no-code plugin is a CONTENT API (a joke, a quote, a rate): on success its output is the payload itself,
            // declared as machine data so the engine always turns it into an answer — and a later ${n} step receives
            // just the content. A failure keeps its status (it carries the meaning).
            int code = resp.statusCode();
            if (code >= 200 && code < 300) return ToolResult.data(cap(resp.body()));
            String out = "HTTP " + code + "\n" + cap(resp.body());
            return code < 400 ? ToolResult.data(out) : ToolResult.fail(out);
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

    /** Replace every {@code ${VAR}} with its value from keys.env / the environment (via {@link Env}); any
     *  VAR that is unset is collected into {@code missing} so the caller can fail with a clear message. */
    private String expandSecrets(String tpl, java.util.List<String> missing) {
        if (tpl == null || tpl.isEmpty()) return tpl == null ? "" : tpl;
        java.util.regex.Matcher m = SECRET.matcher(tpl);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String var = m.group(1);
            String val = Env.get(var);
            if (val == null || val.isBlank()) { if (!missing.contains(var)) missing.add(var); val = ""; }
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(val));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static ToolResult secretFail(java.util.List<String> missing) {
        return ToolResult.fail("missing secret" + (missing.size() == 1 ? "" : "s") + ": "
            + String.join(", ", missing) + " — add " + (missing.size() == 1 ? "it" : "them")
            + " to keys.env (KEY=value), then reload.");
    }

    private static String cap(String s) {
        if (s == null) return "";
        return s.length() <= MAX_OUT ? s : s.substring(0, MAX_OUT) + "\n… (" + (s.length() - MAX_OUT) + " more chars)";
    }
}
