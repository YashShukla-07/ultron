import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * oauth - acquire OAuth 2.0 access tokens so the agent can reach cloud APIs on the user's behalf,
 * closing the "cannot handle OAuth flows / token refresh" gap. Supports the two flows that suit an
 * assistant: client-credentials (machine-to-machine) and the device-authorization flow (user approves
 * in a browser, no redirect server needed), plus refresh-token exchange. Pairs with {@link HttpTool}
 * (http.request) to actually call the API with the returned bearer token. WRITE: performs a token
 * exchange with a remote authorization server.
 */
public class OAuthTool implements Tool {

    public String name() { return "oauth"; }

    public String description() {
        return "Get an OAuth 2.0 token. Args: op = "
             + "client-credentials (tokenUrl, clientId, clientSecret, optional scope); "
             + "device-start (deviceUrl, clientId, optional scope) -> user_code + verification_uri to open; "
             + "device-poll (tokenUrl, clientId, deviceCode) -> the token once the user approves; "
             + "refresh (tokenUrl, clientId, refreshToken, optional clientSecret). "
             + "Returns the raw JSON token response.";
    }

    public List<String> argNames() {
        return List.of("op", "tokenUrl", "deviceUrl", "clientId", "clientSecret", "scope", "deviceCode", "refreshToken");
    }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op'");

        try {
            return switch (op.toLowerCase()) {
                case "client-credentials" -> clientCredentials(args);
                case "device-start"       -> deviceStart(args);
                case "device-poll"        -> devicePoll(args);
                case "refresh"            -> refresh(args);
                default -> ToolResult.fail("unknown op: " + op);
            };
        } catch (Exception e) {
            return ToolResult.fail("oauth error: " + e.getMessage());
        }
    }

    private ToolResult clientCredentials(Map<String, Object> args) throws Exception {
        String url = req(args, "tokenUrl"), id = req(args, "clientId"), secret = req(args, "clientSecret");
        StringBuilder form = form("grant_type", "client_credentials", "client_id", id, "client_secret", secret);
        String scope = Proc.str(args, "scope");
        if (scope != null) append(form, "scope", scope);
        return post(url, form.toString());
    }

    private ToolResult deviceStart(Map<String, Object> args) throws Exception {
        String url = req(args, "deviceUrl"), id = req(args, "clientId");
        StringBuilder form = form("client_id", id);
        String scope = Proc.str(args, "scope");
        if (scope != null) append(form, "scope", scope);
        return post(url, form.toString());
    }

    private ToolResult devicePoll(Map<String, Object> args) throws Exception {
        String url = req(args, "tokenUrl"), id = req(args, "clientId"), code = req(args, "deviceCode");
        StringBuilder form = form(
            "grant_type", "urn:ietf:params:oauth:grant-type:device_code",
            "device_code", code, "client_id", id);
        return post(url, form.toString());
    }

    private ToolResult refresh(Map<String, Object> args) throws Exception {
        String url = req(args, "tokenUrl"), id = req(args, "clientId"), rt = req(args, "refreshToken");
        StringBuilder form = form("grant_type", "refresh_token", "refresh_token", rt, "client_id", id);
        String secret = Proc.str(args, "clientSecret");
        if (secret != null) append(form, "client_secret", secret);
        return post(url, form.toString());
    }

    private static ToolResult post(String url, String body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .timeout(java.time.Duration.ofSeconds(20))   // bound a stalled response (Http.CLIENT sets only a connect timeout)
                .build();
        HttpResponse<String> resp = Http.CLIENT.send(req, HttpResponse.BodyHandlers.ofString());
        String out = resp.body();
        return resp.statusCode() < 400 ? ToolResult.ok(out)
                                       : ToolResult.fail("HTTP " + resp.statusCode() + ": " + out);
    }

    private static StringBuilder form(String... kv) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 1 < kv.length; i += 2) append(sb, kv[i], kv[i + 1]);
        return sb;
    }
    private static void append(StringBuilder sb, String k, String v) {
        if (sb.length() > 0) sb.append('&');
        sb.append(enc(k)).append('=').append(enc(v));
    }
    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private static String req(Map<String, Object> args, String key) {
        String v = Proc.str(args, key);
        if (v == null) throw new IllegalArgumentException("missing '" + key + "'");
        return v;
    }
}
