import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * media.edit - edit an existing image or video via ffmpeg: crop, resize/scale, rotate, trim,
 * transcode/convert format, or extract a frame. WRITE (produces a new file; never overwrites the
 * source). Fills the "cannot edit images/videos (crop/filter/transcode)" gap. Requires ffmpeg on
 * PATH; says so honestly if missing.
 */
public class MediaEditTool implements Tool {

    private final FileAccess access;
    public MediaEditTool(FileAccess access) { this.access = access; }

    public String name() { return "media.edit"; }

    public String description() {
        return "Edit an image or video with ffmpeg, writing a NEW file (source untouched). "
             + "Args: input (path); op (one of: resize, crop, rotate, trim, convert, frame); "
             + "and op params - width/height (resize), w/h/x/y (crop), degrees 90|180|270 (rotate), "
             + "start/duration seconds (trim), format e.g. mp4|png|gif (convert), at seconds (frame). "
             + "Optional output path; otherwise a sibling <name>-edited.<ext> is created.";
    }

    public List<String> argNames() {
        return List.of("input", "op", "width", "height", "w", "h", "x", "y",
                       "degrees", "start", "duration", "format", "at", "output");
    }
    public List<String> requiredArgs() { return List.of("input", "op"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        if (!Proc.has("ffmpeg")) return ToolResult.fail("ffmpeg not installed (brew install ffmpeg)");

        String input = Proc.str(args, "input");
        String op    = Proc.str(args, "op");
        if (input == null || op == null) return ToolResult.fail("need 'input' and 'op'");
        Path inP = access.resolve(input);
        File in = inP == null ? null : inP.toFile();
        if (in == null || !in.isFile()) return ToolResult.fail("input not found: " + input);

        String outFmt = Proc.str(args, "format");
        String outPath = Proc.str(args, "output");
        File out = outPath != null ? new File(outPath) : defaultOut(in.toPath(), op, outFmt);

        List<String> cmd = new ArrayList<>(List.of("ffmpeg", "-y", "-i", in.getAbsolutePath()));
        switch (op.toLowerCase()) {
            case "resize" -> {
                String w = or(Proc.str(args, "width"), "-1");
                String h = or(Proc.str(args, "height"), "-1");
                cmd.addAll(List.of("-vf", "scale=" + w + ":" + h));
            }
            case "crop" -> {
                String w = Proc.str(args, "w"), h = Proc.str(args, "h");
                if (w == null || h == null) return ToolResult.fail("crop needs w and h");
                String x = or(Proc.str(args, "x"), "0"), y = or(Proc.str(args, "y"), "0");
                cmd.addAll(List.of("-vf", "crop=" + w + ":" + h + ":" + x + ":" + y));
            }
            case "rotate" -> {
                String deg = or(Proc.str(args, "degrees"), "90");
                String tp = switch (deg) {
                    case "90" -> "transpose=1";
                    case "270" -> "transpose=2";
                    case "180" -> "transpose=1,transpose=1";
                    default -> null;
                };
                if (tp == null) return ToolResult.fail("degrees must be 90, 180 or 270");
                cmd.addAll(List.of("-vf", tp));
            }
            case "trim" -> {
                String start = or(Proc.str(args, "start"), "0");
                String dur = Proc.str(args, "duration");
                cmd.addAll(List.of("-ss", start));
                if (dur != null) cmd.addAll(List.of("-t", dur));
                cmd.add("-c"); cmd.add("copy");
            }
            case "frame" -> {
                String at = or(Proc.str(args, "at"), "0");
                cmd.addAll(List.of("-ss", at, "-frames:v", "1"));
            }
            case "convert" -> { /* format handled by the output extension */ }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }
        cmd.add(out.getAbsolutePath());

        ToolResult r = Proc.run(cmd, null, 120);
        return r.ok() ? ToolResult.ok("wrote " + out.getAbsolutePath()) : r;
    }

    private static String or(String v, String dflt) { return v == null ? dflt : v; }

    private static File defaultOut(Path in, String op, String fmt) {
        String name = in.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = fmt != null ? fmt : (dot > 0 ? name.substring(dot + 1) : "out");
        Path dir = in.getParent() != null ? in.getParent() : Paths.get(".");
        return dir.resolve(base + "-edited." + ext).toFile();
    }
}
