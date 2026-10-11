import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * screen.read without the Screen-Recording grant. macOS lets `screencapture` "succeed" when the permission is
 * missing — it writes a real, >1 KB PNG that is all black. That black frame used to be handed to the vision model,
 * which honestly described it as "the display is off / asleep" instead of naming the missing permission (found in the
 * 2026-10-11 live battery). The command path must apply the same all-black check the Robot path always had, and
 * answer with the Screen-Recording instructions WITHOUT ever calling vision.
 *
 * No lambdas / no zero-arg helpers (TestRunner invokes every static no-arg method as a test).
 */
public class ScreenReadPermissionTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** a fake "local" backend standing in for `screencapture`: writes a solid-colour PNG to the requested path. */
    static class FakeCapture implements Backend {
        final int rgb;
        FakeCapture(int rgb) { this.rgb = rgb; }
        public String name() { return "local"; }
        public ToolResult run(String command) {
            try {
                int a = command.indexOf('\''), b = command.lastIndexOf('\'');
                Path out = Path.of(command.substring(a + 1, b));
                BufferedImage img = new BufferedImage(800, 500, BufferedImage.TYPE_INT_RGB);
                for (int y = 0; y < img.getHeight(); y++)
                    for (int x = 0; x < img.getWidth(); x++)
                        img.setRGB(x, y, rgb ^ ((x * 31 + y * 17) & 0x07));   // tiny noise so the PNG is >1 KB, still "black"
                ImageIO.write(img, "png", out.toFile());
                return ToolResult.ok("");
            } catch (Exception e) { return ToolResult.fail(e.toString()); }
        }
    }

    static Backends backendsWith(Backend b) { Backends bs = new Backends(); bs.add(b); return bs; }

    /** the defect site: a black `screencapture` frame must not count as a successful capture. */
    public static void black_command_capture_is_rejected() {
        try {
            Path dir = Files.createTempDirectory("screenread-cmd");
            ScreenReadTool black = new ScreenReadTool(null, backendsWith(new FakeCapture(0x000000)));
            ScreenReadTool bright = new ScreenReadTool(null, backendsWith(new FakeCapture(0xE0E0E0)));
            check("black screencapture frame is NOT a capture", !black.captureWithCommand(dir.resolve("b.png")));
            check("bright screencapture frame IS a capture", bright.captureWithCommand(dir.resolve("w.png")));
            Files.deleteIfExists(dir.resolve("b.png")); Files.deleteIfExists(dir.resolve("w.png")); Files.deleteIfExists(dir);
        } catch (Exception e) { check("command capture check ran: " + e, false); }
    }

    /** end to end via run(): only when Robot can't grab a frame (headless) - otherwise the Robot fallback depends on
     *  this machine's real screen + grants, and the test would not be deterministic. */
    public static void black_command_capture_names_the_permission() {
        if (!java.awt.GraphicsEnvironment.isHeadless()) return;
        // vision == null: if the black frame reached vision this would NPE — it must never get that far.
        ScreenReadTool t = new ScreenReadTool(null, backendsWith(new FakeCapture(0x000000)));
        ToolResult r;
        try { r = t.run(new HashMap<>(Map.of("question", "what's on my screen?"))); }
        catch (Throwable e) { r = null; }
        check("black screencapture frame does not reach vision", r != null);
        check("black frame -> fail result", r != null && !r.ok());
        String msg = r == null ? "" : String.valueOf(r.output()) + " " + String.valueOf(r.error());
        check("black frame -> names Screen Recording permission", msg.contains("Screen Recording"));
        check("black frame -> no 'display off/sleep' guess", !msg.toLowerCase().contains("sleep"));
    }

    public static void blank_file_detection() {
        try {
            Path dir = Files.createTempDirectory("screenread-test");
            Path black = dir.resolve("black.png"), bright = dir.resolve("bright.png");
            new FakeCapture(0x000000).run("screencapture -x -t png '" + black + "'");
            new FakeCapture(0xE0E0E0).run("screencapture -x -t png '" + bright + "'");
            check("all-black PNG is blank", ScreenReadTool.isBlankFile(black));
            check("bright PNG is not blank", !ScreenReadTool.isBlankFile(bright));
            check("unreadable file counts as blank", ScreenReadTool.isBlankFile(dir.resolve("missing.png")));
            Files.deleteIfExists(black); Files.deleteIfExists(bright); Files.deleteIfExists(dir);
        } catch (Exception e) { check("blank file detection ran: " + e, false); }
    }
}
