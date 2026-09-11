import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * a11y - accessibility output: speak text aloud through the macOS system voice (the `say` engine,
 * independent of Vaani's TTS) and toggle VoiceOver, the built-in screen reader. Fills the "no
 * screen-reader support" gap with a capability that both drives the OS screen reader and gives the
 * agent an accessible spoken channel. SAFE: speaking and toggling the reader are non-destructive and
 * reversible.
 */
public class A11yTool implements Tool {

    public String name() { return "a11y"; }

    public String description() {
        return "Accessibility speech / screen reader. Args: op = "
             + "speak (text, optional voice e.g. 'Samantha', optional rate words-per-minute), "
             + "voiceover-on, or voiceover-off (toggle the macOS VoiceOver screen reader).";
    }

    public List<String> argNames() { return List.of("op", "text", "voice", "rate"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (speak|voiceover-on|voiceover-off)");

        switch (op.toLowerCase()) {
            case "speak" -> {
                String text = Proc.str(args, "text");
                if (text == null) return ToolResult.fail("speak needs 'text'");
                List<String> cmd = new ArrayList<>(List.of("say"));
                String voice = Proc.str(args, "voice");
                if (voice != null) { cmd.add("-v"); cmd.add(voice); }
                String rate = Proc.str(args, "rate");
                if (rate != null) { cmd.add("-r"); cmd.add(rate); }
                cmd.add(text);
                ToolResult r = Proc.run(cmd, 60);
                return r.ok() ? ToolResult.ok("spoke " + text.length() + " chars") : r;
            }
            case "voiceover-on"  -> { return voiceOver(true); }
            case "voiceover-off" -> { return voiceOver(false); }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }
    }

    private ToolResult voiceOver(boolean on) {
        // The supported scripting path: set VoiceOver's running state via System Events.
        String script = "tell application \"VoiceOver\" to " + (on ? "activate" : "quit");
        ToolResult r = Osa.run(script, 15);
        if (r.ok()) return ToolResult.ok("VoiceOver " + (on ? "on" : "off"));
        // Fallback: toggle with the Cmd+F5 accessibility shortcut via System Events (key code 96).
        ToolResult k = Osa.run("tell application \"System Events\" to key code 96 using command down", 15);
        return k.ok() ? ToolResult.ok("VoiceOver toggled") : r;
    }
}
