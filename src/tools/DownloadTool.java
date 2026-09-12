import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * download - save a file from the web to disk (docs/JARVIS-ROADMAP.md, "Frontier gaps closed"). web.fetch
 * reads a page's text and photo.show caches an image, but Vyom had no way to just SAVE a URL - a PDF, a zip,
 * a dataset, an installer - as a real local file. This adds it, routed through Kavach's browse guard (SSRF
 * protection + size cap + egress logging), so a download is exactly as controlled as any other web access.
 * WRITE: it both reaches the network and writes a file, so it's gated. Files land in an allowed folder only.
 */
public class DownloadTool implements Tool {

    private final FileAccess access;
    public DownloadTool(FileAccess access) { this.access = access; }

    public String name() { return "download"; }
    public String description() {
        return "Download a file from the web to disk. Args: url (http/https) and optional path (where to save; "
             + "defaults to ~/Downloads with the URL's filename). Saves inside an allowed folder only.";
    }
    public List<String> argNames() { return List.of("url", "path"); }
    public List<String> requiredArgs() { return List.of("url"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String url = Proc.str(args, "url");
        if (url == null) return ToolResult.fail("need 'url' to download");

        // up-front validation (deterministic, before any network): scheme + destination inside the sandbox.
        URI uri;
        try { uri = URI.create(url.strip()); } catch (Exception e) { return ToolResult.fail("not a valid URL: " + url); }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")))
            return ToolResult.fail("only http/https URLs can be downloaded");

        String custom = Proc.str(args, "path");
        Path out;
        if (custom != null) {
            out = access.resolve(custom);
        } else {
            String home = System.getProperty("user.home");
            out = access.resolve(home + "/Downloads/" + filename(uri));
        }
        if (out == null) return ToolResult.fail("that save path is outside the allowed folders");

        try {
            HttpRequest req = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(120))
                    .header("User-Agent", Http.nextUa())
                    .GET().build();
            HttpResponse<byte[]> res = Kavach.I.browse(Http.CLIENT, req, HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() != 200) return ToolResult.fail("download failed: HTTP " + res.statusCode());
            byte[] body = res.body();
            if (body == null || body.length == 0) return ToolResult.fail("the download was empty");
            Files.createDirectories(out.getParent());
            Files.write(out, body);
            return ToolResult.ok("downloaded " + (body.length / 1024) + " KiB -> " + out);
        } catch (Exception e) {
            return ToolResult.fail("download failed: " + e.getMessage());
        }
    }

    /** the filename from a URL's path, or a sensible default. */
    private static String filename(URI uri) {
        String p = uri.getPath();
        if (p == null || p.isBlank() || p.endsWith("/")) return "download";
        String name = p.substring(p.lastIndexOf('/') + 1);
        return name.isBlank() ? "download" : name;
    }
}
