import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * reminders - create and list Apple Reminders (docs/JARVIS-ROADMAP.md, "Frontier gaps closed"). Vyom's own
 * Kaal is in-process prospective memory; this writes to the system Reminders.app instead, so a reminder
 * syncs through iCloud to the user's iPhone/Watch - the JARVIS "put it on my list" a personal agent needs.
 * Locale-safe date construction (field-by-field, like CalendarTool). WRITE: 'add' creates a reminder that
 * may sync, so it's gated; 'list' just reads the reminder-list names.
 */
public class RemindersTool implements Tool {

    private static final Pattern WHEN =
        Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})");

    public String name() { return "reminders"; }
    public String description() {
        return "Create or list Apple Reminders (syncs to iPhone via iCloud). Args: op (add|list). For add: "
             + "text (required), optional due 'YYYY-MM-DD HH:MM', optional list name (default: the default list). "
             + "'list' returns the available reminder-list names.";
    }
    public List<String> argNames() { return List.of("op", "text", "due", "list"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (add|list)");

        if (op.equalsIgnoreCase("list"))
            return Osa.run("tell application \"Reminders\" to return name of lists", 15);
        if (!op.equalsIgnoreCase("add")) return ToolResult.fail("unknown op: " + op + " (use add|list)");

        String text = Proc.str(args, "text");
        if (text == null) return ToolResult.fail("add needs 'text'");
        String due = Proc.str(args, "due");
        String listName = Proc.str(args, "list");

        StringBuilder s = new StringBuilder();
        StringBuilder props = new StringBuilder("{name:").append(Osa.quote(text));
        if (due != null) {
            Matcher m = WHEN.matcher(due);
            if (!m.find()) return ToolResult.fail("due must look like 'YYYY-MM-DD HH:MM'");
            s.append("set d to current date\n");
            s.append("set year of d to ").append(m.group(1)).append("\n");
            s.append("set month of d to ").append(Integer.parseInt(m.group(2))).append("\n");
            s.append("set day of d to ").append(Integer.parseInt(m.group(3))).append("\n");
            s.append("set hours of d to ").append(Integer.parseInt(m.group(4))).append("\n");
            s.append("set minutes of d to ").append(Integer.parseInt(m.group(5))).append("\n");
            s.append("set seconds of d to 0\n");
            props.append(", remind me date:d");
        }
        props.append("}");
        s.append("tell application \"Reminders\"\n");
        s.append("  tell ").append(listName != null ? "list " + Osa.quote(listName) : "default list").append("\n");
        s.append("    make new reminder with properties ").append(props).append("\n");
        s.append("  end tell\n");
        s.append("end tell\n");
        s.append("return \"added\"");

        ToolResult r = Osa.run(s.toString(), 20);
        return r.ok() ? ToolResult.ok("reminder added: " + text + (due != null ? " (due " + due + ")" : "")) : r;
    }
}
