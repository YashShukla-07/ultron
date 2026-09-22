import java.util.List;
import java.util.Map;

/**
 * music - transport control for the Mac's music player. app.open could launch Spotify/Music, but there was
 * no play / pause / skip / "what's playing". This drives whichever of Spotify or Apple Music is running
 * (preferring Spotify if both are) over AppleScript.
 *   op=play|pause|playpause|next|previous|now
 * SAFE: playback control is trivial and reversible, like the clipboard - not gated.
 */
public class MusicTool implements Tool {

    public String name() { return "music"; }
    public String description() {
        return "Control music playback. Args: op = play | pause | playpause | next | previous | now "
             + "(now = what's currently playing). Drives Spotify or Apple Music (whichever is running).";
    }
    public List<String> argNames() { return List.of("op"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() { return "use me to play/pause/skip music or ask what's playing"; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (play|pause|playpause|next|previous|now)");
        String app = runningPlayer();
        if (app == null) return ToolResult.fail("neither Spotify nor Music is running — open one first (app.open Spotify)");

        String cmd;
        switch (op.toLowerCase()) {
            case "play" -> cmd = "play";
            case "pause" -> cmd = "pause";
            case "playpause", "toggle" -> cmd = "playpause";
            case "next", "skip" -> cmd = "next track";
            case "previous", "prev", "back" -> cmd = "previous track";
            case "now", "current", "playing" -> { return nowPlaying(app); }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }
        ToolResult r = Osa.run("tell application \"" + app + "\" to " + cmd, 15);
        if (!r.ok()) return r;
        return ToolResult.ok(op.toLowerCase() + " → " + app);
    }

    /** Spotify wins if both are up (it's the more common controllable player). */
    private static String runningPlayer() {
        if (isRunning("Spotify")) return "Spotify";
        if (isRunning("Music")) return "Music";
        return null;
    }

    private static boolean isRunning(String app) {
        ToolResult r = Osa.run("tell application \"System Events\" to (name of processes) contains \"" + app + "\"", 10);
        return r.ok() && r.output() != null && r.output().strip().equalsIgnoreCase("true");
    }

    private static ToolResult nowPlaying(String app) {
        String script = "tell application \"" + app + "\"\n"
                + "  if player state is playing or player state is paused then\n"
                + "    return (name of current track) & \" — \" & (artist of current track)\n"
                + "  else\n    return \"(nothing playing)\"\n  end if\nend tell";
        ToolResult r = Osa.run(script, 15);
        if (!r.ok()) return r;
        String out = r.output() == null ? "" : r.output().strip();
        return ToolResult.ok(out.isEmpty() ? "(nothing playing)" : out + "  [" + app + "]");
    }
}
