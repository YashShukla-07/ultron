import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

    public String name() { return "photo.show"; }
    public String description() { return "Preview an existing photo/image file inside Vyom's frame. Arg: query (file name or path)."; }
    public List<String> argNames() { return List.of("query"); }
    public Risk risk() { return Risk.SAFE; }   // read-only display of a local file the user named

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object q = args.get("query");
        if (q == null) return ToolResult.fail("missing arg: query");
        String query = q.toString().strip();
        if (query.isEmpty()) return ToolResult.fail("empty query");

        File hit = locate(query);
        if (hit == null) return ToolResult.ok("no photo matching '" + query + "'");

        // marker line tells the HUD to PREVIEW this file (not prompt to save it)
        return ToolResult.ok("Showing " + hit.getName() + "\nVYOM_VIEW " + hit.getAbsolutePath());
    }

    /** direct path -> whole-query fuzzy find -> per-word fuzzy find; first real IMAGE file wins. */
    private File locate(String query) {
        String qy = query.replaceAll("^['\"]|['\"]$", "").strip();

        // 1) an explicit path inside an allowed root
        Path direct = access.resolve(qy);
        if (direct != null && isImage(direct.toString()) && Files.isRegularFile(direct)) return direct.toFile();

        // 2) fuzzy find by the whole query
        File f = firstImageFrom(find.run(Map.of("name", qy)));
        if (f != null) return f;

        // 3) retry on each significant word (handles "the beach photo" -> beach)
        int tries = 0;
        for (String w : qy.toLowerCase().split("[^a-z0-9]+")) {
            if (w.length() < 3 || STOP.contains(w) || tries >= 4) continue;
            tries++;
            f = firstImageFrom(find.run(Map.of("name", w)));
            if (f != null) return f;
        }
        return null;
    }

    /** first existing IMAGE path in a FindTool result (skips its "  (close match)" suffix), or null. */
    private File firstImageFrom(ToolResult r) {
        if (r == null || !r.ok()) return null;
        String out = r.output();
        if (out == null || out.startsWith("no files matching")) return null;
        for (String line : out.split("\n")) {
            String path = line.replaceAll("\\s*\\(close match\\)\\s*$", "").strip();
            if (path.isEmpty() || !isImage(path)) continue;
            File f = new File(path);
            if (f.isFile()) return f;
        }
        return null;
    }

    private static boolean isImage(String path) {
        int dot = path.lastIndexOf('.');
        if (dot < 0) return false;
        return IMG_EXT.contains(path.substring(dot + 1).toLowerCase());
    }
}
