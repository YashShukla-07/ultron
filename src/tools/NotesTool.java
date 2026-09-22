import java.util.List;
import java.util.Map;

/**
 * notes - Apple Notes, the most-used capture app, which Vyom had no access to (it had Calendar, Reminders,
 * Contacts, Messages, but not Notes). Over AppleScript against Notes.app:
 *   op=list [count=N]              -> titles of the newest N notes
 *   op=read  title=…               -> the body of the note whose name best matches
 *   op=create title=… body=…       -> a new note
 *   op=append title=… body=…       -> add text to the end of the matching note
 * WRITE: create/append change data (gated); list/read are read-only but share the tool's WRITE floor for
 * simplicity. All user text is Osa.quoted so a title/body can't inject AppleScript.
 */
public class NotesTool implements Tool {

    public String name() { return "notes"; }
    public String description() {
        return "Apple Notes. Args: op (list|read|create|append). list [count] = newest note titles; "
             + "read title=… = a note's body (best title match); create title=… body=… = a new note; "
             + "append title=… body=… = add text to an existing note. Syncs via iCloud like the Notes app.";
    }
    public List<String> argNames() { return List.of("op", "title", "body", "count"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() {
        return "use me to capture or fetch a NOTE (a jotted thought, a list) — reminders is for tasks with due dates, calendar for events";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (list|read|create|append)");
        String title = Proc.str(args, "title");
        String body = Proc.str(args, "body");

        String script;
        switch (op.toLowerCase()) {
            case "list" -> {
                int count = 20;
                String c = Proc.str(args, "count");
                if (c != null) try { count = Math.max(1, Math.min(100, Integer.parseInt(c.strip()))); } catch (NumberFormatException ignore) {}
                script = "tell application \"Notes\"\n"
                       + "  set out to \"\"\n  set ns to notes\n  set n to count of ns\n"
                       + "  if n > " + count + " then set n to " + count + "\n"
                       + "  repeat with i from 1 to n\n    set out to out & (name of item i of ns) & linefeed\n  end repeat\n"
                       + "  return out\nend tell";
            }
            case "read" -> {
                if (title == null) return ToolResult.fail("read needs 'title'");
                String q = Osa.quote(title);
                script = "tell application \"Notes\"\n"
                       + "  set hits to (notes whose name contains " + q + ")\n"
                       + "  if (count of hits) is 0 then return \"\"\n"
                       + "  return (plaintext of item 1 of hits)\nend tell";
            }
            case "create" -> {
                if (title == null && body == null) return ToolResult.fail("create needs 'title' and/or 'body'");
                String t = title == null ? "New Note" : title;
                String b = body == null ? "" : body;
                // Notes bodies are HTML; the first line becomes the title. Compose a simple HTML body.
                String html = "<div><b>" + escHtml(t) + "</b></div><div>" + escHtml(b) + "</div>";
                script = "tell application \"Notes\"\n  make new note at folder \"Notes\" of account \"iCloud\" "
                       + "with properties {body:" + Osa.quote(html) + "}\n  return \"created\"\nend tell";
            }
            case "append" -> {
                if (title == null || body == null) return ToolResult.fail("append needs 'title' and 'body'");
                String q = Osa.quote(title);
                String add = "<div>" + escHtml(body) + "</div>";
                script = "tell application \"Notes\"\n"
                       + "  set hits to (notes whose name contains " + q + ")\n"
                       + "  if (count of hits) is 0 then return \"NOMATCH\"\n"
                       + "  set theNote to item 1 of hits\n"
                       + "  set body of theNote to (body of theNote) & " + Osa.quote(add) + "\n"
                       + "  return \"appended\"\nend tell";
            }
            default -> { return ToolResult.fail("unknown op: " + op + " (use list|read|create|append)"); }
        }

        ToolResult r = Osa.run(script, 30);
        if (!r.ok()) return r;
        String out = r.output() == null ? "" : r.output().strip();
        if (out.equals("NOMATCH")) return ToolResult.fail("no note matched \"" + title + "\"");
        if (out.isEmpty()) return ToolResult.ok(op.equalsIgnoreCase("read") ? "(note is empty)" : "(no notes)");
        return ToolResult.ok(out);
    }

    /** Minimal HTML-escape so a note's text renders literally and can't inject markup. */
    private static String escHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
