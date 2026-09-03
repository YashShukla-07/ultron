import java.util.List;
import java.util.Map;

/**
 * ConsoleRunTool (console.run) - run a shell command in a LIVE console frame inside Vyom (streams output
 * and lets you type input), instead of opening a separate Terminal window. Good for long or interactive
 * local tasks (e.g. the wifi capture/crack, which pauses for "press ENTER / replug the adapter").
 *
 * Like the image/video markers, the tool itself does NOT execute the command - it's DANGEROUS so it goes
 * through the Gate (now inline in the chat), and on approval it returns a marker the GUI recognises to open
 * the console and run the command there (streamed, with an input line). Local only.
 */
public class ConsoleRunTool implements Tool {

    public String name() { return "console.run"; }
    public String description() { return "Run a local shell command in a live console window inside Vyom (streams output, lets you type input). Use for long/interactive commands. Args: command, optional title."; }
    public List<String> argNames() { return List.of("command", "title"); }
    public List<String> requiredArgs() { return List.of("command"); }
    public Risk risk() { return Risk.DANGEROUS; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object c = args.get("command");
        if (c == null) return ToolResult.fail("missing arg: command");
        String cmd = c.toString().strip();
        if (cmd.isEmpty()) return ToolResult.fail("empty command");
        String title = String.valueOf(args.getOrDefault("title", "console")).strip();
        if (title.isEmpty()) title = "console";
        // marker: the GUI opens a console frame and runs this command there (tab-separated title + command).
        return ToolResult.ok("Opening console: " + title + "\nVYOM_CONSOLE\t" + title + "\t" + cmd);
    }
}
