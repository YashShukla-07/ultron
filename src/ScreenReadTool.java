import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ScreenReadTool - capture the current screen and answer a question about it.
 *
 * Reuses the existing pieces rather than adding anything: macOS's built-in
 * `screencapture` (no new dependency) grabs the screen to a temp PNG inside an
 * allowed folder, then the existing {@link VisionTool} (image.look) reads it and
 * answers. The temp image is always deleted afterwards.
 *
 * Screen capture is privacy-sensitive, so this is a permissioned (non-SAFE) tool:
 * the Gate asks before each capture. macOS also needs Screen Recording permission;
 * if the capture comes back empty we return a clear message on how to grant it.
 */
public class ScreenReadTool implements Tool {

    private final VisionTool vision;    // reused: does the actual image understanding
    private final Backends backends;    // reused: LocalBackend runs `screencapture`

    public ScreenReadTool(VisionTool vision, Backends backends) {
        this.vision = vision;
        this.backends = backends;
    }

    public String name() { return "screen.read"; }
    public String description() {
        return "Capture the current screen and answer a question about it - read on-screen text, an error message, or describe what's shown. Arg: question (optional).";
    }
    public List<String> argNames() { return List.of("question"); }
    public List<String> requiredArgs() { return List.of(); }   // question is optional
    public Risk risk() { return Risk.WRITE; }   // privacy-sensitive -> goes through the Gate

    public ToolResult run(Map<String, Object> args) {
        Object qObj = args == null ? null : args.get("question");
        String question = (qObj == null) ? "" : qObj.toString();

        Path temp;
        try {
            Path dir = Paths.get(System.getProperty("user.home"), "vyom-workspace", "images");
            Files.createDirectories(dir);
            temp = dir.resolve(".screen-" + System.currentTimeMillis() + ".png");
        } catch (Exception e) {
            return ToolResult.fail("could not prepare a temp file: " + e.getMessage());
        }

        try {
            // -x = silent, -t png = crisp text; non-interactive full-screen capture
            ToolResult cap = backends.get("local").run("screencapture -x -t png '" + temp + "'");

            if (!cap.ok() || !Files.exists(temp) || fileSize(temp) < 1000) {
                return ToolResult.fail(
                    "Couldn't capture the screen. macOS needs Screen Recording permission for Vyom - "
                  + "open System Settings > Privacy & Security > Screen Recording, enable Vyom (or the "
                  + "terminal running it), then try again.");
            }

            // hand the screenshot to the existing vision pipeline (image.look)
            Map<String, Object> vArgs = new LinkedHashMap<>();
            vArgs.put("path", temp.toString());
            vArgs.put("question", question);
            return vision.run(vArgs);

        } finally {
            try { Files.deleteIfExists(temp); } catch (Exception ignored) {}
        }
    }

    private static long fileSize(Path p) {
        try { return Files.size(p); } catch (Exception e) { return 0; }
    }
}
