import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * fs.grep - find text inside ordinary files without handing the filesystem to a shell.  It stays bounded so a
 * broad query cannot exhaust memory: six directory levels, 2 MiB per file, and 1000 matched lines at most.
 */
public class GrepTool implements Tool {

    private static final long MAX_FILE_BYTES = 2L * 1024 * 1024;
    private static final int MAX_HITS = 1000;
    private static final int MAX_LINE_CHARS = 1000;
    private final FileAccess access;

    public GrepTool(FileAccess access) { this.access = access; }

    public String name() { return "fs.grep"; }
    public String description() {
        return "Search for text inside files in an allowed folder. Args: query, optional path (a folder or file). "
             + "Case-insensitive; returns matching path, line number, and a short line excerpt.";
    }
    public List<String> argNames() { return List.of("query", "path"); }
    public List<String> requiredArgs() { return List.of("query"); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() { return "find text, a string, an error, or a symbol inside files; use fs.find only to locate by filename"; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String query = Proc.str(args, "query");
        if (query == null) return ToolResult.fail("missing arg: query");

        String rawPath = Proc.str(args, "path");
        Path start;
        try {
            if (rawPath == null) {
                if (access.roots().isEmpty()) return ToolResult.fail("no allowed folders configured");
                start = access.roots().get(0);
            } else {
                start = access.resolve(rawPath);
            }
        } catch (Exception e) {
            return ToolResult.fail("invalid path: " + (rawPath == null ? "" : rawPath));
        }
        if (start == null) return ToolResult.fail("path not in an allowed folder: " + rawPath);
        if (!Files.exists(start)) return ToolResult.fail("no such file or folder: " + start);

        String needle = query.toLowerCase(Locale.ROOT);
        List<String> hits = new ArrayList<>();
        try (Stream<Path> paths = Files.isDirectory(start) ? Files.walk(start, 6) : Stream.of(start)) {
            java.util.Iterator<Path> it = paths.filter(Files::isRegularFile).iterator();
            while (it.hasNext() && hits.size() < MAX_HITS) {
                if (Abort.stopped()) return Abort.stoppedResult();
                addHits(it.next(), needle, hits);
            }
        } catch (Exception e) {
            return ToolResult.fail("could not search " + start + ": " + e.getMessage());
        }
        return ToolResult.ok(hits.isEmpty() ? "no text matching '" + query + "'" : String.join("\n", hits));
    }

    private static void addHits(Path file, String needle, List<String> hits) {
        try {
            if (Files.size(file) > MAX_FILE_BYTES || !Files.isReadable(file)) return;
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (text.indexOf('\0') >= 0) return;  // binary data is not meaningful text search output
            String[] lines = text.split("\\R", -1);
            for (int n = 0; n < lines.length && hits.size() < MAX_HITS; n++) {
                String line = lines[n];
                if (!line.toLowerCase(Locale.ROOT).contains(needle)) continue;
                String excerpt = line.strip().replaceAll("\\s+", " ");
                if (excerpt.length() > MAX_LINE_CHARS) excerpt = excerpt.substring(0, MAX_LINE_CHARS) + " …";
                hits.add(file + ":" + (n + 1) + ": " + excerpt);
            }
        } catch (Exception ignored) {
            // A single unreadable/changed file must not make a broad search fail.
        }
    }
}
