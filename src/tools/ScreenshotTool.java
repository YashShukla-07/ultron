import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * screenshot - capture the screen to an image FILE (docs/JARVIS-ROADMAP.md, "Frontier gaps closed").
 * Distinct from screen.read (which captures then describes what's on screen): this SAVES a real PNG the
 * user keeps - "grab a screenshot of this", "capture that region and save it". Uses macOS `screencapture`.
 * WRITE: it writes a file, so it's gated; the file lands inside an allowed folder only.
 */
public class ScreenshotTool implements Tool {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final FileAccess access;
    public ScreenshotTool(FileAccess access) { this.access = access; }

    public String name() { return "screenshot"; }
    public String description() {
        return "Capture the screen to a PNG file. Args: optional path (default ~/Desktop/screenshot-<time>.png) "
             + "and optional region 'x,y,w,h' to grab just a rectangle instead of the whole screen.";
    }
    public List<String> argNames() { return List.of("path", "region"); }
    public List<String> requiredArgs() { return List.of(); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();

        String custom = Proc.str(args, "path");
        Path out;
        if (custom != null) out = access.resolve(custom.endsWith(".png") ? custom : custom + ".png");
        else out = access.resolve(System.getProperty("user.home") + "/Desktop/screenshot-" + STAMP.format(LocalDateTime.now()) + ".png");
        if (out == null) return ToolResult.fail("that save path is outside the allowed folders");

        List<String> argv = new ArrayList<>(List.of("screencapture", "-x"));   // -x: silent, no shutter sound
        String region = Proc.str(args, "region");
        if (region != null) {
            String[] p = region.split("\\s*,\\s*");
            if (p.length != 4) return ToolResult.fail("region must be 'x,y,w,h'");
            for (String n : p) try { Integer.parseInt(n.trim()); } catch (NumberFormatException e) { return ToolResult.fail("region values must be integers"); }
            argv.add("-R" + String.join(",", java.util.Arrays.stream(p).map(String::trim).toList()));
        }
        argv.add(out.toString());

        if (!Proc.has("screencapture")) return ToolResult.fail("screencapture not available (macOS only)");
        ToolResult r = Proc.run(argv, null, 30);
        if (!r.ok()) return r;
        if (!java.nio.file.Files.isRegularFile(out))
            return ToolResult.fail("no image was written - grant Vyom Screen Recording in System Settings > Privacy & Security");
        return ToolResult.ok("screenshot saved -> " + out);
    }
}
