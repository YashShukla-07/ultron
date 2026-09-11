import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * VideoShowTool (video.show) - play an existing LOCAL video inside Vyom's HUD frame (media stage 2).
 *
 * Mirrors PhotoShowTool exactly: it only LOCATES a local video the user named (FileAccess.resolve, then
 * reuse FindTool's typo-tolerant search) and hands its path to the GUI, which plays it with JavaFX
 * MediaPlayer/MediaView in the existing frame. Read-only, so risk() is SAFE (the Gate passes it through
 * like fs.find / photo.show). Scope: LOCAL video only - no YouTube, no streaming.
 *
 * HONEST format handling: JavaFX Media only reliably plays H.264 MP4 / MOV / M4V. If the user names an
 * existing video in an unsupported container (mkv/avi/webm/hevc/...), we say so CLEARLY instead of a
 * silent miss. Output on a hit carries a marker line the HUD recognizes to PLAY (not save) the file:
 *     Playing <name>
 *     VYOM_PLAY <absolute-path>
 */
public class VideoShowTool implements Tool {

    // formats JavaFX Media reliably plays in-HUD
    private static final Set<String> SUPPORTED = Set.of("mp4", "mov", "m4v");
    // recognised-as-video (used only to give a clear "unsupported" message, never played)
    private static final Set<String> KNOWN_VIDEO = Set.of(
        "mp4", "mov", "m4v", "mkv", "avi", "webm", "wmv", "flv", "hevc", "m2ts", "mts", "mpg", "mpeg", "3gp", "ts");
    // words that must NOT drive a per-word filename search (generic nouns + bare extensions)
    private static final Set<String> STOP = Set.of(
        "video", "videos", "movie", "movies", "clip", "clips", "film", "films", "footage",
        "file", "play", "watch", "show", "open", "the",
        "mp4", "mov", "m4v", "mkv", "avi", "webm", "wmv", "flv", "hevc", "m2ts", "mts", "mpg", "mpeg", "3gp", "ts");

    private final FileAccess access;
    private final FindTool find;

    public VideoShowTool(FileAccess access) {
        this.access = access;
        this.find = new FindTool(access);   // reuse the existing fuzzy finder
    }

    public String name() { return "video.show"; }
    public String description() { return "Play an existing local video (mp4/mov/m4v) inside Vyom's frame. Arg: query (file name or path)."; }
    public List<String> argNames() { return List.of("query"); }
    public Risk risk() { return Risk.SAFE; }   // read-only display of a local file the user named

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object q = args.get("query");
        if (q == null) return ToolResult.fail("missing arg: query");
        String query = q.toString().strip();
        if (query.isEmpty()) return ToolResult.fail("empty query");

        // gather every real known-video file matching the query, then prefer a PLAYABLE one.
        List<File> vids = knownVideoMatches(query);
        File supported = null, unsupported = null;
        for (File f : vids) {
            if (isSupported(f.getName())) { supported = f; break; }   // playable wins
            else if (unsupported == null) unsupported = f;            // remember one to explain
        }
        if (supported != null)
            return ToolResult.ok("Playing " + supported.getName() + "\nVYOM_PLAY " + supported.getAbsolutePath());
        if (unsupported != null)   // found a video, but in a container JavaFX can't play - say so clearly
            return ToolResult.ok("That video format (" + ext(unsupported.getName())
                + ") isn't supported for in-HUD playback. I can play mp4, mov, or m4v.");
        return ToolResult.ok("no video matching '" + query + "'");
    }

    /** All existing known-video files matching the query, across allowed roots. Direct path first, then a
     *  whole-name FindTool search; per-word retry ONLY for descriptive queries (never for an explicit
     *  "name.ext", so a bogus filename can't false-match via a stray token like "xyz"). */
    private List<File> knownVideoMatches(String query) {
        String qy = query.replaceAll("^['\"]|['\"]$", "").strip();
        LinkedHashSet<File> out = new LinkedHashSet<>();

        Path p = access.resolve(qy);   // absolute / first-root explicit path
        if (p != null && Files.isRegularFile(p) && KNOWN_VIDEO.contains(ext(p.toString()))) out.add(p.toFile());

        collectKnown(find.run(Map.of("name", qy)), out);   // whole-name search (FindTool spans all roots)

        boolean explicitFile = qy.toLowerCase().matches(".*\\.[a-z0-9]{2,4}$");
        if (!explicitFile) {
            int tries = 0;
            for (String w : qy.toLowerCase().split("[^a-z0-9]+")) {
                if (w.length() < 3 || STOP.contains(w) || tries >= 4) continue;
                tries++;
                collectKnown(find.run(Map.of("name", w)), out);
            }
        }
        return new ArrayList<>(out);
    }

    /** add existing known-video files from a FindTool result (skips its "  (close match)" suffix). */
    private void collectKnown(ToolResult r, Set<File> out) {
        if (r == null || !r.ok()) return;
        String o = r.output();
        if (o == null || o.startsWith("no files matching")) return;
        for (String line : o.split("\n")) {
            String path = line.replaceAll("\\s*\\(close match\\)\\s*$", "").strip();
            if (path.isEmpty() || !KNOWN_VIDEO.contains(ext(path))) continue;
            File f = new File(path);
            if (f.isFile()) out.add(f);
        }
    }

    private static boolean isSupported(String path) { return SUPPORTED.contains(ext(path)); }
    private static String ext(String path) {
        int dot = path.lastIndexOf('.');
        return dot < 0 ? "" : path.substring(dot + 1).toLowerCase();
    }
}
