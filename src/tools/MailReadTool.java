import java.util.List;
import java.util.Map;

/**
 * mail.read - READ access to Vyom's email inbox. Vyom was blind to the inbox, so it could never triage,
 * summarise, or reply in context. This reads Mail.app over AppleScript (the same account Mail is signed
 * into - no IMAP creds handled here). Sending is handled by the cua desktop tools (drive Mail directly),
 * not a dedicated tool:
 *   op=recent [count=N]          -> the newest N inbox messages (headers)
 *   op=unread [count=N]          -> only unread inbox messages (headers)
 *   op=search query=... [count]  -> inbox messages whose subject/sender contains the query (headers)
 *   op=read   query=...          -> the FULL body of the best subject/sender match (first hit)
 * SAFE: reading is read-only. All user text is Osa.quoted so a subject/sender can't inject AppleScript.
 * Reading your own inbox is a plain read, like screen.read.
 */
public class MailReadTool implements Tool {

    public String name() { return "mail.read"; }
    public String description() {
        return "Read your email from the macOS Mail app (the account Mail is signed into). Args: op "
             + "(recent|unread|search|read). recent [count] = newest inbox messages; unread [count] = "
             + "unread only; search query=… [count] = messages whose subject/sender matches; "
             + "read query=… = the full body of the best matching message. Read-only "
             + "(to send a reply, drive Mail with the desktop tools).";
    }
    public List<String> argNames() { return List.of("op", "query", "count"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() {
        return "reach for me to READ / triage / summarise the inbox; 'read' pulls one message's full body (sending is done by driving Mail with the desktop tools)";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (recent|unread|search|read)");
        String query = Proc.str(args, "query");
        int count = clampCount(Proc.str(args, "count"), 10);

        String script;
        switch (op.toLowerCase()) {
            case "recent" -> script = listScript("messages of inbox", count);
            case "unread" -> script = listScript("(messages of inbox whose read status is false)", count);
            case "search" -> {
                if (query == null) return ToolResult.fail("search needs 'query'");
                String q = Osa.quote(query);
                script = listScript("(messages of inbox whose subject contains " + q
                        + " or (sender contains " + q + "))", count);
            }
            case "read" -> {
                if (query == null) return ToolResult.fail("read needs 'query' (a subject/sender to match)");
                script = bodyScript(query);
            }
            default -> { return ToolResult.fail("unknown op: " + op + " (use recent|unread|search|read)"); }
        }

        ToolResult r = Osa.run(script, 60);
        if (!r.ok()) {
            String e = r.error() == null ? "" : r.error();
            if (e.contains("-1743") || e.toLowerCase().contains("not allowed"))
                return ToolResult.fail("Mail automation isn't permitted yet — grant Vyom access to Mail under "
                        + "System Settings > Privacy & Security > Automation, then try again.");
            return r;
        }
        String out = r.output() == null ? "" : r.output().strip();
        return ToolResult.ok(out.isEmpty() ? "(no matching messages)" : out);
    }

    /** Build a script that walks the first `count` of a message set and prints their headers. */
    private static String listScript(String source, int count) {
        return "tell application \"Mail\"\n"
             + "  set theMessages to " + source + "\n"
             + "  set n to count of theMessages\n"
             + "  if n > " + count + " then set n to " + count + "\n"
             + "  set out to \"\"\n"
             + "  repeat with i from 1 to n\n"
             + "    set m to item i of theMessages\n"
             + "    set out to out & \"[\" & i & \"] \" & (subject of m) & linefeed\n"
             + "    set out to out & \"    from: \" & (sender of m) & linefeed\n"
             + "    set out to out & \"    date: \" & (date received of m as string) "
             + "& \"  read: \" & (read status of m) & linefeed\n"
             + "  end repeat\n"
             + "  return out\n"
             + "end tell";
    }

    /** Build a script that returns the full body of the first inbox message matching `query`. */
    private static String bodyScript(String query) {
        String q = Osa.quote(query);
        return "tell application \"Mail\"\n"
             + "  set hits to (messages of inbox whose subject contains " + q
             + " or (sender contains " + q + "))\n"
             + "  if (count of hits) is 0 then return \"\"\n"
             + "  set m to item 1 of hits\n"
             + "  return \"Subject: \" & (subject of m) & linefeed & \"From: \" & (sender of m) "
             + "& linefeed & \"Date: \" & (date received of m as string) & linefeed & linefeed & (content of m)\n"
             + "end tell";
    }

    private static int clampCount(String raw, int def) {
        if (raw == null) return def;
        try {
            int n = Integer.parseInt(raw.strip());
            if (n < 1) return 1;
            return Math.min(n, 50);
        } catch (NumberFormatException e) { return def; }
    }
}
