import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * people - the relationship keeper. Reads the local Contacts app (no login, no cloud) to surface upcoming
 * BIRTHDAYS, whose birthday is today, and a contact's details. Pairs with the proactive scheduler ("every
 * morning tell me whose birthday is coming up") and the whatsapp/imessage tools ("wish them"), so Vyom helps
 * you keep in touch. SAFE: reads local Contacts only.
 *
 * (Note: "who haven't I talked to in a while" would need the private Messages database + Full Disk Access, which
 * is fragile and invasive, so it's deliberately not done here — birthdays + a schedulable check-in are the
 * reliable, privacy-clean core.)
 */
public class PeopleTool implements Tool {

    private static final DateTimeFormatter NICE = DateTimeFormatter.ofPattern("MMM d");

    public String name() { return "people"; }
    public String description() {
        return "Relationship keeper from your Contacts. Args: op (birthdays|today|find|search). "
             + "birthdays [| days=N] = upcoming birthdays within N days (default 30); today = whose birthday is "
             + "today; find | name=… = a person's birthday/phones/emails; search | query=… = matching people. "
             + "Combine with schedule (a daily birthday check) and whatsapp/imessage to wish them.";
    }
    public List<String> argNames() { return List.of("op", "name", "query", "days"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() {
        return "keep in touch: upcoming birthdays, whose birthday is today, or a contact's details — great to schedule as a daily check and then wish them on whatsapp/imessage";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (birthdays|today|find|search)");

        switch (op.toLowerCase()) {
            case "birthdays", "today" -> {
                int within = op.equalsIgnoreCase("today") ? 0 : parseDays(Proc.str(args, "days"), 30);
                ToolResult r = Osa.run(BIRTHDAYS_SCRIPT, 20);
                if (!r.ok()) return contactsErr(r);
                List<String[]> bdays = parseBirthdays(r.output());
                List<String[]> up = upcoming(bdays, within, LocalDate.now());   // {name, "MMM d", daysUntil}
                if (up.isEmpty())
                    return ToolResult.ok(within == 0 ? "No birthdays today."
                            : "No birthdays in the next " + within + " days (out of " + bdays.size() + " with a birthday saved).");
                StringBuilder sb = new StringBuilder(within == 0 ? "🎂 Birthdays today:\n" : "🎂 Upcoming birthdays:\n");
                for (String[] e : up) {
                    int d = Integer.parseInt(e[2]);
                    sb.append("• ").append(e[0]).append(" — ").append(e[1])
                      .append(d == 0 ? " (today!)" : d == 1 ? " (tomorrow)" : " (in " + d + " days)").append('\n');
                }
                if (within == 0 || up.stream().anyMatch(e -> Integer.parseInt(e[2]) <= 1))
                    sb.append("Want me to wish them on WhatsApp or iMessage?");
                return ToolResult.ok(sb.toString().strip());
            }
            case "find" -> {
                String nm = Proc.str(args, "name");
                if (nm == null) return ToolResult.fail("find needs 'name'");
                ToolResult r = Osa.run(findScript(nm), 15);
                if (!r.ok()) return contactsErr(r);
                String out = r.output() == null ? "" : r.output().strip();
                if (out.equals("NOTFOUND")) return ToolResult.ok("No contact matching \"" + nm + "\".");
                return ToolResult.ok(out);
            }
            case "search" -> {
                String q = Proc.str(args, "query");
                if (q == null) return ToolResult.fail("search needs 'query'");
                ToolResult r = Osa.run(WhatsAppTool.contactsScript(q), 15);
                if (!r.ok()) return contactsErr(r);
                List<String[]> ms = WhatsAppTool.parseMatches(r.output());
                if (ms.isEmpty()) return ToolResult.ok("No contacts (with a number) match \"" + q + "\".");
                StringBuilder sb = new StringBuilder("Contacts matching \"" + q + "\":\n");
                for (String[] m : ms) sb.append("• ").append(m[0]).append(" — ").append(m[1]).append('\n');
                return ToolResult.ok(sb.toString().strip());
            }
            default -> { return ToolResult.fail("unknown op: " + op + " (use birthdays|today|find|search)"); }
        }
    }

    private static ToolResult contactsErr(ToolResult r) {
        String e = r.error() == null ? "" : r.error().toLowerCase();
        if (e.contains("not authorized") || e.contains("access") || e.contains("-1743"))
            return ToolResult.fail("Vyom needs permission to read Contacts. Grant it in System Settings > Privacy "
                + "& Security > Contacts (enable Vyom), then try again.");
        return r;
    }

    // ---- pure helpers (package-visible for tests) ----

    /** parse "name\tmonth\tday" lines into {name, month, day} triples. */
    static List<String[]> parseBirthdays(String out) {
        List<String[]> list = new ArrayList<>();
        if (out == null) return list;
        for (String line : out.split("\n")) {
            String[] p = line.split("\t");
            if (p.length < 3) continue;
            String name = p[0].strip();
            if (name.isEmpty() || !p[1].strip().matches("\\d+") || !p[2].strip().matches("\\d+")) continue;
            list.add(new String[]{ name, p[1].strip(), p[2].strip() });
        }
        return list;
    }

    /** days from {@code today} to the next occurrence of month/day (0 = today), leap-safe. */
    static int daysUntil(int month, int day, LocalDate today) {
        LocalDate bd = safeDate(today.getYear(), month, day);
        if (bd.isBefore(today)) bd = safeDate(today.getYear() + 1, month, day);
        return (int) java.time.temporal.ChronoUnit.DAYS.between(today, bd);
    }

    private static LocalDate safeDate(int y, int m, int d) {
        m = Math.max(1, Math.min(12, m));
        int max = java.time.YearMonth.of(y, m).lengthOfMonth();
        return LocalDate.of(y, m, Math.max(1, Math.min(d, max)));
    }

    /** {name, "MMM d", daysUntil} for every birthday within {@code within} days, soonest first. */
    static List<String[]> upcoming(List<String[]> bdays, int within, LocalDate today) {
        List<String[]> out = new ArrayList<>();
        for (String[] b : bdays) {
            int m = Integer.parseInt(b[1]), d = Integer.parseInt(b[2]);
            int du = daysUntil(m, d, today);
            if (du <= within) out.add(new String[]{ b[0], NICE.format(safeDate(2000, m, d)), String.valueOf(du) });
        }
        out.sort((a, b) -> Integer.compare(Integer.parseInt(a[2]), Integer.parseInt(b[2])));
        return out;
    }

    private static int parseDays(String s, int def) {
        if (s == null) return def;
        try { int n = Integer.parseInt(s.trim()); return n >= 0 && n <= 366 ? n : def; }
        catch (NumberFormatException e) { return def; }
    }

    private static final String BIRTHDAYS_SCRIPT =
        "set outp to \"\"\n"
      + "tell application \"Contacts\"\n"
      + "repeat with p in people\n"
      + "try\n"
      + "set bd to birth date of p\n"
      + "set outp to outp & (name of p) & tab & (month of bd as integer) & tab & (day of bd) & linefeed\n"
      + "end try\n"
      + "end repeat\n"
      + "end tell\n"
      + "return outp";

    static String findScript(String name) {
        return "tell application \"Contacts\"\n"
             + "set ppl to (every person whose name contains " + Osa.quote(name) + ")\n"
             + "if ppl is {} then return \"NOTFOUND\"\n"
             + "set p to item 1 of ppl\n"
             + "set outp to (name of p)\n"
             + "try\n set bd to birth date of p\n"
             + "set outp to outp & linefeed & \"Birthday: \" & (month of bd as integer) & \"-\" & (day of bd)\n end try\n"
             + "repeat with ph in phones of p\n set outp to outp & linefeed & \"Phone: \" & (value of ph)\n end repeat\n"
             + "repeat with em in emails of p\n set outp to outp & linefeed & \"Email: \" & (value of em)\n end repeat\n"
             + "return outp\n"
             + "end tell";
    }
}
