import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * http.request - a general authenticated REST client for cloud-service APIs (AWS/GCP/Azure REST
 * endpoints, SaaS APIs, internal services), closing the "no cloud API clients" gap in a
 * provider-agnostic way. Supports any method, a bearer token or arbitrary headers, and a request
 * body. Pairs with {@link OAuthTool} for the token. WRITE: non-GET methods mutate remote state and
 * even GETs hit external services, so it is gated.
 */
public class HttpTool implements Tool {

    public String name() { return "http.request"; }

    public String description() {
        return "Call a REST/cloud API. Args: url (required), method (GET|POST|PUT|PATCH|DELETE, default GET), "
             + "bearer (token for Authorization: Bearer), headers ('K: V' lines separated by newlines or ';'), "
             + "body (request body), and contentType (default application/json). Returns status + response body.";
    }

    public List<String> argNames() { return List.of("url", "method", "bearer", "headers", "body", "contentType"); }
    public List<String> requiredArgs() { return List.of("url"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String url = Proc.str(args, "url");
        if (url == null) return ToolResult.fail("need 'url'");
        String method = Proc.str(args, "method"); if (method == null) method = "GET";
        method = method.toUpperCase();
        String body = Proc.str(args, "body");
        String contentType = Proc.str(args, "contentType"); if (contentType == null) contentType = "application/json";

        try {
            HttpRequest.BodyPublisher pub = body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body);
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .method(method, pub);

            if (body != null) b.header("Content-Type", contentType);
            String bearer = Proc.str(args, "bearer");
            if (bearer != null) b.header("Authorization", "Bearer " + bearer);
            String headers = Proc.str(args, "headers");
            if (headers != null) {
                for (String line : headers.split("[\\n;]")) {
                    int c = line.indexOf(':');
                    if (c > 0) b.header(line.substring(0, c).strip(), line.substring(c + 1).strip());
                }
            }

            HttpResponse<String> resp = Http.CLIENT.send(b.build(), HttpResponse.BodyHandlers.ofString());
            // The generic HTTP tool keeps its status line ("is this site up?" needs the 200) and declares the response
            // machine data, so the engine always turns it into an answer instead of showing it raw.
            String out = "HTTP " + resp.statusCode() + "\n" + resp.body();
            return resp.statusCode() < 400 ? ToolResult.data(out) : ToolResult.fail(out);
        } catch (Exception e) {
            return ToolResult.fail("request failed: " + e.getMessage());
        }
    }
}
