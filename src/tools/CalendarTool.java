import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * calendar - create and list Calendar.app events, driving EventKit through AppleScript. The event
 * date is built field-by-field (set year/month/day/hours of a date object) so it works regardless of
 * the machine's locale, which is the usual trap with AppleScript date literals. Fills the "no
 * calendar" gap. WRITE: 'add' creates an event (may sync to iCloud), so it runs through the Gate;
 * 'list' just reads calendar names.
 */
public class CalendarTool implements Tool {

    private static final Pattern WHEN =
        Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})");

    public String name() { return "calendar"; }

    public String description() {
        return "Create or list macOS Calendar events. Args: op (add|list). For add: title (required), "
             + "start 'YYYY-MM-DD HH:MM' (required), optional duration minutes (default 60), calendar "
             + "name (default: first writable), and location. 'list' returns the available calendar names.";
    }

    public List<String> argNames() { return List.of("op", "title", "start", "duration", "calendar", "location"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (add|list)");

        if (op.equalsIgnoreCase("list")) {
            return Osa.run("tell application \"Calendar\" to return name of calendars", 15);
        }
        if (!op.equalsIgnoreCase("add")) return ToolResult.fail("unknown op: " + op);

        String title = Proc.str(args, "title");
        String start = Proc.str(args, "start");
        if (title == null || start == null) return ToolResult.fail("add needs 'title' and 'start'");
        Matcher m = WHEN.matcher(start);
        if (!m.find()) return ToolResult.fail("start must look like 'YYYY-MM-DD HH:MM'");

        int durMin = 60;
        String d = Proc.str(args, "duration");
        if (d != null) try { durMin = Integer.parseInt(d); } catch (NumberFormatException ignored) {}

        String cal = Proc.str(args, "calendar");
        String loc = Proc.str(args, "location");

        StringBuilder s = new StringBuilder();
        s.append("set d to current date\n");
        s.append("set year of d to ").append(m.group(1)).append("\n");
        s.append("set month of d to ").append(Integer.parseInt(m.group(2))).append("\n");
        s.append("set day of d to ").append(Integer.parseInt(m.group(3))).append("\n");
        s.append("set hours of d to ").append(Integer.parseInt(m.group(4))).append("\n");
        s.append("set minutes of d to ").append(Integer.parseInt(m.group(5))).append("\n");
        s.append("set seconds of d to 0\n");
        s.append("set e to d + (").append(durMin).append(" * minutes)\n");
        s.append("tell application \"Calendar\"\n");
        s.append("  set theCal to ").append(cal != null ? "calendar " + Osa.quote(cal)
                                                         : "(first calendar whose writable is true)").append("\n");
        s.append("  tell theCal to make new event with properties {summary:").append(Osa.quote(title))
         .append(", start date:d, end date:e");
        if (loc != null) s.append(", location:").append(Osa.quote(loc));
        s.append("}\n");
        s.append("end tell\n");
        s.append("return \"added\"");

        ToolResult r = Osa.run(s.toString(), 20);
        return r.ok() ? ToolResult.ok("event added: " + title + " @ " + start) : r;
    }
}
