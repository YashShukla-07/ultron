import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * ScreenReadTool - capture the current screen and answer a question about it.
 *
 * Capture happens IN-PROCESS with AWT Robot (no new dependency - java.awt is
 * already used by VisionTool). That matters on macOS: Screen Recording permission
 * is granted to Vyom.app, and an in-process Robot grab is attributed to Vyom.app,
 * so the grant actually applies. Spawning the `screencapture` command instead runs
 * a detached Apple binary whose capture macOS does NOT attribute to Vyom's grant -
 * it's kept only as a fallback. The screenshot is then read by the existing
 * {@link VisionTool} (image.look) pipeline, and the temp image is always deleted.
 *
 * macOS's own Screen Recording permission (granted once) is the real gate for capture,
 * so this tool is SAFE - it does not add a per-use in-app approval. If the capture comes
 * back empty/black (permission not granted), we return a clear message on how to grant it.
 */
public class ScreenReadTool implements Tool {

    private final VisionTool vision;    // reused: does the actual image understanding
    private final Backends backends;    // reused: LocalBackend runs the `screencapture` fallback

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
    // SAFE: no per-use Gate prompt. macOS's own Screen Recording permission (granted once) is the
    // real gate for capturing the screen, so an extra in-app approval each time is just friction.
    public Risk risk() { return Risk.SAFE; }

    private static final String PERMISSION_MSG =
        "Couldn't capture the screen (came back empty). macOS needs Screen Recording permission for "
      + "Vyom - open System Settings > Privacy & Security > Screen Recording, enable Vyom, then try again.";

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object qObj = args == null ? null : args.get("question");
        String question = (qObj == null) ? "" : qObj.toString();

        Path temp;
        try {
            Path dir = Paths.get(AppDirs.workspace(), "images");
            Files.createDirectories(dir);
            temp = dir.resolve(".screen-" + System.currentTimeMillis() + ".png");
        } catch (Exception e) {
            return ToolResult.fail("could not prepare a temp file: " + e.getMessage());
        }

        try {
            // `screencapture` captures the WHOLE display (Robot's in-process path returns only
            // our own windows on macOS). Robot stays as a headless/non-mac fallback.
            if (!captureWithCommand(temp) && !captureWithRobot(temp))   // both blank/failed = no grant
                return ToolResult.fail(PERMISSION_MSG);

            Map<String, Object> vArgs = new LinkedHashMap<>();
            vArgs.put("path", temp.toString());
            vArgs.put("question", ground(question));   // forbid invented content - report only what's visible
            ToolResult r = vision.run(vArgs);
            // strip VisionTool's leading "(model)" tag so the spoken/typed reply is clean
            if (r.ok() && r.output() != null)
                return ToolResult.ok(r.output().replaceFirst("^\\([^)]*\\)\\s*", "").strip());
            return r;

        } finally {
            try { Files.deleteIfExists(temp); } catch (Exception ignored) {}
        }
    }

    /**
     * Wrap the user's request with strict grounding so a small vision model reports ONLY what is
     * literally on the screen instead of inventing plausible-sounding content (the fabrication the
     * user hit: fake "Inbox" messages). If it can't see what was asked, it must say so.
     */
    private static String ground(String question) {
        String req = (question == null || question.isBlank())
                ? "Tell me what's on my screen right now."
                : question.strip();
        return "This is a screenshot of the user's Mac screen right now. Reply in a SHORT, natural, spoken "
             + "style - normally 2 to 4 sentences of plain prose, with NO bullet points, headings, or markdown "
             + "- telling them what you see. Report ONLY what is actually visible in THIS image; if they asked "
             + "about specific text (an error, a message, a name, a number), read it EXACTLY as shown. If what "
             + "they asked about is not on the screen, say so plainly (e.g. 'I don't see any messages open'). "
             + "NEVER invent, assume, or describe anything not literally in this screenshot. Unless they "
             + "explicitly ask you to read everything, keep it brief.\n\nUser's request: " + req;
    }

    /** In-process grab via AWT Robot. Returns false if it throws or the frame is blank/black. */
    private boolean captureWithRobot(Path temp) {
        try {
            if (GraphicsEnvironment.isHeadless()) return false;
            Rectangle bounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getDefaultScreenDevice().getDefaultConfiguration().getBounds();
            BufferedImage img = new Robot().createScreenCapture(bounds);
            if (img == null || isBlank(img)) return false;   // all-black -> permission not applied
            ImageIO.write(img, "png", temp.toFile());
            return Files.exists(temp) && Files.size(temp) > 1000;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The macOS `screencapture` command. Without the Screen-Recording grant it still "succeeds" and writes a real
     * PNG that is all black - so apply the same blank check as the Robot path, or the black frame reaches vision and
     * gets described as "the display is off/asleep" instead of naming the missing permission.
     */
    boolean captureWithCommand(Path temp) {
        try {
            ToolResult cap = backends.get("local").run("screencapture -x -t png '" + temp + "'");
            return cap.ok() && Files.exists(temp) && Files.size(temp) > 1000 && !isBlankFile(temp);
        } catch (Exception e) {
            return false;
        }
    }

    /** true if the PNG at {@code p} is all-black or unreadable (a denied capture). */
    static boolean isBlankFile(Path p) {
        try {
            BufferedImage img = ImageIO.read(p.toFile());
            return img == null || isBlank(img);
        } catch (Exception e) {
            return true;
        }
    }

    /** true if the image is essentially all-black (what a denied capture looks like). */
    private static boolean isBlank(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int step = Math.max(1, Math.min(w, h) / 48);
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                int rgb = img.getRGB(x, y);
                int lum = Math.max((rgb >> 16) & 0xff, Math.max((rgb >> 8) & 0xff, rgb & 0xff));
                if (lum >= 24) return false;   // a real screen has bright pixels (menu bar, text, ...)
            }
        }
        return true;
    }
}
