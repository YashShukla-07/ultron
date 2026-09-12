import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * clip - read and write the macOS clipboard (docs/JARVIS-ROADMAP.md, "Frontier gaps closed"). The clipboard
 * is the everyday hand-off channel between a person and their tools, and Vyom had no access to it: it couldn't
 * grab what you just copied, or leave a result there for you to paste. This closes that, over pbcopy/pbpaste:
 *   op=paste          -> return the clipboard's current text
 *   op=copy  text=...  -> put text on the clipboard
 * SAFE: reading is harmless and copying is trivially reversible (it just overwrites the pasteboard), so it
 * isn't gated - matching how high-frequency, low-risk conveniences stay out of the Gate's way.
 */
public class ClipboardTool implements Tool {

    public String name() { return "clip"; }
    public String description() {
        return "Read or write the clipboard. Args: op = paste (return what's on the clipboard) or "
             + "copy (text = what to put on the clipboard).";
    }
    public List<String> argNames() { return List.of("op", "text"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (copy|paste)");
        switch (op.toLowerCase()) {
            case "paste" -> {
                if (!Proc.has("pbpaste")) return ToolResult.fail("pbpaste not available (macOS only)");
                ToolResult r = Proc.run(List.of("pbpaste"), null, 10);
                if (!r.ok()) return r;
                String out = r.output() == null ? "" : r.output();
                return ToolResult.ok(out.isBlank() ? "(clipboard is empty)" : out);
            }
            case "copy" -> {
                // Proc.str drops a blank value; read raw so copying "" (clearing the clipboard) still works.
                Object v = args.get("text");
                if (v == null) return ToolResult.fail("copy needs 'text'");
                if (!Proc.has("pbcopy")) return ToolResult.fail("pbcopy not available (macOS only)");
                return copy(String.valueOf(v));
            }
            default -> { return ToolResult.fail("unknown op: " + op + " (use copy|paste)"); }
        }
    }

    /** pbcopy reads from stdin, which Proc.run can't feed - so drive the process directly. */
    private static ToolResult copy(String text) {
        if (Abort.stopped()) return Abort.stoppedResult();
        try {
            Process p = new ProcessBuilder("pbcopy").redirectErrorStream(true).start();
            try (OutputStream os = p.getOutputStream()) { os.write(text.getBytes(StandardCharsets.UTF_8)); }
            boolean done = p.waitFor(10, java.util.concurrent.TimeUnit.SECONDS);
            if (!done) { p.destroyForcibly(); return ToolResult.fail("pbcopy timed out"); }
            return p.exitValue() == 0 ? ToolResult.ok("copied " + text.length() + " chars to the clipboard")
                                      : ToolResult.fail("pbcopy failed (exit " + p.exitValue() + ")");
        } catch (Exception e) {
            return ToolResult.fail("clipboard copy failed: " + e.getMessage());
        }
    }
}
