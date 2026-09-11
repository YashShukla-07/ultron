import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PhotoShowTool (photo.show) - preview an existing PHOTO inside Vyom's HUD frame (stage 1: images only).
 *
 * It only LOCATES a local image the user named and hands its path to the GUI, which displays it with the
 * existing image frame (VyomUI.revealImage -> JavaFX ImageView, dismissable). It reuses FileAccess (allowed
 * roots) and FindTool (typo-tolerant search) - no new file access, no generation, no analysis. Read-only, so
 * risk() is SAFE (the Gate passes it through like fs.find / fs.read).
 *
 * Output on a hit carries a marker line the HUD recognizes to PREVIEW (not save/discard) the file:
 *     Showing <name>
 *     VYOM_VIEW <absolute-path>
 * On a miss it returns a plain "no photo matching ..." line. Scope is photos only - no video, no YouTube.
 */
public class PhotoShowTool implements Tool {

    private static final Set<String> IMG_EXT = Set.of("jpg", "jpeg", "png", "gif", "webp");
    // words that must NOT drive a per-word filename search (generic nouns + bare extensions, which
    // would otherwise match EVERY image, e.g. "png"). A miss must stay a miss.
    private static final Set<String> STOP = Set.of(
        "photo", "photos", "image", "images", "picture", "pictures", "pic", "pics", "file", "open", "show", "the",
        "jpg", "jpeg", "png", "gif", "webp");

    private final FileAccess access;
    private final FindTool find;

    public PhotoShowTool(FileAccess access) {
        this.access = access;
        this.find = new FindTool(access);   // reuse the existing fuzzy finder
    }

    // image formats the HUD's JavaFX ImageView can actually render (VyomUI.VIEW_PATH matches these).
    private static final Set<String> SHOWABLE = Set.of("jpg", "jpeg", "png", "gif", "webp");

    // a query that points at the user's OWN files (possessive / self words) - keep it local, never web-search it.
    private static final Pattern SELF_REF = Pattern.compile("\\b(my|mine|our|your|yours|myself|selfie|me|us)\\b", Pattern.CASE_INSENSITIVE);

    public String name() { return "photo.show"; }
    public String description() { return "Show an image inside Vyom's frame - a LOCAL file (by name/path), an image from the WEB (an http(s) image URL), OR a SUBJECT to find online (e.g. \"the planet Mars\", \"a golden retriever\") which Vyom searches for and displays. Use this to actually SHOW pictures, never just link them. Arg: query."; }
    public List<String> argNames() { return List.of("query"); }
    public Risk risk() { return Risk.SAFE; }   // read-only display of an image the user named (local or a URL they gave)

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object q = args.get("query");
        if (q == null) return ToolResult.fail("missing arg: query");
        String query = q.toString().strip();
        if (query.isEmpty()) return ToolResult.fail("empty query");

        // a web image URL -> download it to a local cache file, then preview that (revealImage is local-file only)
        if (query.matches("(?i)^https?://\\S+")) {
            File dl = fetchWebImage(query.replaceAll("[)\\]}>,.\"']+$", ""));
            if (dl == null) return ToolResult.ok("couldn't fetch a showable image from " + query);
            return ToolResult.ok("Showing " + dl.getName() + "\nVYOM_VIEW " + dl.getAbsolutePath());
        }

        File hit = locate(query);
        if (hit != null)   // marker line tells the HUD to PREVIEW this file (not prompt to save it)
            return ToolResult.ok("Showing " + hit.getName() + "\nVYOM_VIEW " + hit.getAbsolutePath());

        // No local file - but a real-world SUBJECT ("the planet Mars", "a red panda") should still be SHOWN, not
        // refused. Search the web for a matching image and preview the first one that actually renders. Skipped
        // for self-referential queries ("my selfie") where a stock photo would be wrong, not helpful.
        if (!SELF_REF.matcher(query).find() && query.replaceAll("[^a-z0-9]", "").length() >= 3) {
            for (String cand : searchWebImages(query)) {
                File dl = fetchWebImage(cand);
                if (dl != null)
                    return ToolResult.ok("Showing " + dl.getName() + " (found on the web)\nVYOM_VIEW " + dl.getAbsolutePath());
            }
        }
        return ToolResult.ok("no photo matching '" + query + "'");
    }

    /** Find candidate direct-image URLs for a subject, key-free: Wikimedia Commons file search first (reliable,
     *  CC-licensed real files), then Openverse as a fallback. Returns up to 8 URLs, best-first; empty on failure. */
    static List<String> searchWebImages(String query) {
        List<String> out = new ArrayList<>();
        String enc = URLEncoder.encode(query, StandardCharsets.UTF_8);
        collect(httpGet("https://commons.wikimedia.org/w/api.php?action=query&generator=search"
                + "&gsrsearch=" + enc + "&gsrnamespace=6&gsrlimit=8&prop=imageinfo&iiprop=url%7Cmime"
                + "&iiurlwidth=1200&format=json"), "\"thumburl\":\"(https:[^\"]+)\"", out);
        if (out.size() < 3)
            collect(httpGet("https://api.openverse.org/v1/images/?q=" + enc + "&page_size=8"),
                    "\"url\":\"(https://[^\"]+)\"", out);
        return out;
    }

    private static void collect(String json, String regex, List<String> out) {
        if (json == null) return;
        Matcher m = Pattern.compile(regex).matcher(json);
        while (m.find() && out.size() < 8) {
            String u = m.group(1).replace("\\/", "/");
            if (!out.contains(u)) out.add(u);
        }
    }

    /** GET a URL's body as text through Kavach (SSRF/size guarded), or null on any failure/non-200. */
    private static String httpGet(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url))
                    .timeout(Duration.ofSeconds(12)).header("User-Agent", Http.nextUa())
                    .header("Accept", "application/json").GET().build();
            HttpResponse<String> r = Kavach.I.browse(Http.CLIENT, req, HttpResponse.BodyHandlers.ofString());
            return r.statusCode() == 200 ? r.body() : null;
        } catch (Exception e) { return null; }
    }

    /** Fetch a web image (SSRF-guarded, size-capped via Kavach.browse) into the workspace cache and return the
     *  saved file, or null if the URL isn't a renderable image. Format is decided by content-type / magic bytes /
     *  URL extension, and restricted to what the HUD frame can display. */
    static File fetchWebImage(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", Http.nextUa())
                    .header("Accept", "image/*")
                    .GET().build();
            HttpResponse<byte[]> res = Kavach.I.browse(Http.CLIENT, req, HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() != 200) return null;
            byte[] b = res.body();
            if (b == null || b.length == 0) return null;

            String ct = res.headers().firstValue("content-type").orElse("").toLowerCase(Locale.ROOT);
            String ext = imageKind(url, ct, b);
            if (ext == null || !SHOWABLE.contains(ext)) return null;   // not a renderable image

            Path dir = Paths.get(AppDirs.workspace(), "images", "web");
            Files.createDirectories(dir);
            Path out = dir.resolve("web-" + Integer.toHexString(url.hashCode()) + "." + ext);
            Files.write(out, b);
            return out.toFile();
        } catch (Exception e) {
            return null;   // network/kavach failure -> treated as "couldn't fetch"
        }
    }

    /** Renderable image kind (jpg/png/gif/webp) from content-type, URL extension, or magic bytes; null if not one. */
    private static String imageKind(String url, String ct, byte[] b) {
        if (ct.contains("jpeg") || ct.contains("jpg")) return "jpg";
        if (ct.contains("png")) return "png";
        if (ct.contains("gif")) return "gif";
        if (ct.contains("webp")) return "webp";
        if (b.length >= 4 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        if (b.length >= 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8) return "jpg";
        if (b.length >= 4 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F') return "gif";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        int dot = url.replaceAll("[?#].*$", "").lastIndexOf('.');
        if (dot >= 0) {
            String e = url.replaceAll("[?#].*$", "").substring(dot + 1).toLowerCase(Locale.ROOT);
            if (e.equals("jpeg")) return "jpg";
            if (SHOWABLE.contains(e)) return e;
        }
        return null;
    }

    /** direct path -> whole-query fuzzy find -> per-word fuzzy find; first real IMAGE file wins. */
    private File locate(String query) {
        String qy = query.replaceAll("^['\"]|['\"]$", "").strip();

        // 1) an explicit path inside an allowed root
        Path direct = access.resolve(qy);
        if (direct != null && isImage(direct.toString()) && Files.isRegularFile(direct)) return direct.toFile();

        // 2) fuzzy find by the whole query
        File f = firstImageFrom(find.run(Map.of("name", qy)), qy);
        if (f != null) return f;

        // 3) retry on each significant word (handles "the beach photo" -> beach)
        int tries = 0;
        for (String w : qy.toLowerCase().split("[^a-z0-9]+")) {
            if (w.length() < 3 || STOP.contains(w) || tries >= 4) continue;
            tries++;
            f = firstImageFrom(find.run(Map.of("name", w)), w);
            if (f != null) return f;
        }
        return null;
    }

    /** first existing IMAGE in a FindTool result whose NAME actually contains the search term - so a loose fuzzy
     *  "(close match)" on an unrelated file (e.g. a stray Downloads icon for "taj mahal") is rejected, letting the
     *  caller fall through to a web image search instead of showing the wrong picture. */
    private File firstImageFrom(ToolResult r, String term) {
        if (r == null || !r.ok()) return null;
        String out = r.output();
        if (out == null || out.startsWith("no files matching")) return null;
        String needle = term == null ? "" : term.toLowerCase().replaceAll("[^a-z0-9]", "");
        for (String line : out.split("\n")) {
            String path = line.replaceAll("\\s*\\(close match\\)\\s*$", "").strip();
            if (path.isEmpty() || !isImage(path)) continue;
            File file = new File(path);
            if (!file.isFile()) continue;
            String base = file.getName().toLowerCase().replaceAll("[^a-z0-9]", "");
            // accept only if the filename genuinely contains the term (or the term contains the filename stem),
            // never a distant fuzzy match. Empty term (shouldn't happen) is permissive.
            if (needle.isEmpty() || base.contains(needle) || needle.contains(base.replaceAll("(jpe?g|png|gif|webp)$", "")))
                return file;
        }
        return null;
    }

    private static boolean isImage(String path) {
        int dot = path.lastIndexOf('.');
        if (dot < 0) return false;
        return IMG_EXT.contains(path.substring(dot + 1).toLowerCase());
    }
}
