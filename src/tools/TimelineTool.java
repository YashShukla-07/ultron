import java.util.List;
import java.util.Map;

/**
 * timeline - query and control Vyom's local life-timeline (see {@link Timeline}). Answers "what was I doing /
 * reading at 3pm?", "find that article about X I saw yesterday", and turns activity tracking on/off. All local,
 * opt-in, private. SAFE: it reads a local log and toggles local sampling - no outward action, no other app.
 */
public class TimelineTool implements Tool {

    private final Timeline timeline;
    public TimelineTool(Timeline timeline) { this.timeline = timeline; }

    public String name() { return "timeline"; }
    public String description() {
        return "Your local activity timeline / total recall. Args: op "
             + "(on|off|status|recent|at|search|lead|clear). on/off toggles tracking (records the front app + window "
             + "title every ~45s, all on-device). recent [n]; at | when=<'3pm'|'yesterday 15:00'|'HH:MM'>; "
             + "search | query=<text>; lead | query=<activity> shows the lead-up (what came just before it); "
             + "clear wipes it. Use to recall what you were doing/reading at some time, or what led up to it.";
    }
    public List<String> argNames() { return List.of("op", "when", "query", "n"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() {
        return "recall what the user was doing or reading at some past time, find a page/app they had open, or trace what LED UP to some activity — and turn activity tracking on/off";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (on|off|status|recent|at|search|clear)");

        switch (op.toLowerCase()) {
            case "on" -> {
                timeline.setEnabled(true);
                return ToolResult.ok("Activity timeline is ON — I'll remember what you're working on (app + window "
                        + "title, every ~45s, stored only on this Mac). Needs macOS Accessibility permission to read "
                        + "window titles. Say 'turn off my timeline' anytime.");
            }
            case "off" -> {
                timeline.setEnabled(false);
                return ToolResult.ok("Activity timeline is OFF. Existing history is kept until you clear it.");
            }
            case "status" -> {
                return ToolResult.ok("Timeline is " + (timeline.enabled() ? "ON" : "OFF") + " — "
                        + timeline.size(30) + " entries over the last 30 days.");
            }
            case "clear" -> {
                int n = timeline.clear();
                return ToolResult.ok("Cleared the timeline (" + n + " day-log" + (n == 1 ? "" : "s") + " removed).");
            }
            case "recent" -> {
                int n = parseN(Proc.str(args, "n"), 15);
                return render("Recent activity:", timeline.recent(n));
            }
            case "search" -> {
                String q = Proc.str(args, "query");
                if (q == null) return ToolResult.fail("search needs 'query'");
                List<String[]> hits = timeline.search(q, 30);
                if (hits.isEmpty()) return ToolResult.ok(timeline.enabled()
                        ? "Nothing in your timeline matches \"" + q + "\"."
                        : "Your timeline is OFF, so there's nothing to search. Say 'turn on my timeline' to start.");
                return render("Times you had \"" + q + "\" open:", hits.subList(0, Math.min(hits.size(), 25)));
            }
            case "at" -> {
                String when = Proc.str(args, "when");
                if (when == null) return ToolResult.fail("'at' needs 'when' (e.g. '3pm', 'yesterday 15:00', 'HH:MM')");
                long epoch = parseWhen(when, System.currentTimeMillis());
                List<String[]> near = timeline.around(epoch, 12);
                if (near.isEmpty()) return ToolResult.ok(timeline.enabled()
                        ? "I don't have any activity recorded around " + when + "."
                        : "Your timeline is OFF, so I have nothing recorded. Say 'turn on my timeline' to start.");
                return render("Around " + when + " you were on:", near.subList(0, Math.min(near.size(), 8)));
            }
            case "lead", "leadup", "before" -> {
                // Causal lead-up (Hetu): what came JUST BEFORE some activity (or the latest one). Reads the
                // ordered recent history and lays out the run of activities that preceded the target, in order.
                List<String[]> hist = timeline.recent(60);
                if (hist.isEmpty()) return ToolResult.ok(timeline.enabled()
                        ? "I don't have enough activity recorded yet to trace a lead-up."
                        : "Your timeline is OFF, so I have nothing to trace. Say 'turn on my timeline' to start.");
                List<String> labels = new java.util.ArrayList<>();
                for (String[] r : hist) labels.add(label(r));
                String q = Proc.str(args, "query");
                String lead = Hetu.explain(labels, q, 4);
                if (lead.isEmpty()) return ToolResult.ok(q == null || q.isBlank()
                        ? "There isn't a clear lead-up yet — I need a bit more history."
                        : "I couldn't find \"" + q + "\" in your recent activity to trace what led up to it.");
                return ToolResult.ok(lead);
            }
            default -> { return ToolResult.fail("unknown op: " + op + " (use on|off|status|recent|at|search|lead|clear)"); }
        }
    }

    /** a concise activity label for the lead-up chain: the app, plus a short window title when there is one. */
    private static String label(String[] r) {
        String app = r[1] == null ? "" : r[1].strip();
        String title = r[2] == null ? "" : r[2].strip();
        if (title.isEmpty()) return app;
        if (title.length() > 40) title = title.substring(0, 40).strip() + "…";
        return app.isEmpty() ? title : app + ": " + title;
    }

    private static ToolResult render(String header, List<String[]> rows) {
        StringBuilder sb = new StringBuilder(header).append('\n');
        for (String[] r : rows) {
            sb.append("• ").append(r[0]).append("  —  ").append(r[1]);
            if (r[2] != null && !r[2].isBlank()) sb.append(": ").append(r[2]);
            sb.append('\n');
        }
        return ToolResult.ok(sb.toString().strip());
    }

    private static int parseN(String s, int def) {
        if (s == null) return def;
        try { int n = Integer.parseInt(s.trim()); return n > 0 && n <= 200 ? n : def; }
        catch (NumberFormatException e) { return def; }
    }

    /**
     * Parse a casual time into epoch-millis: "HH:MM", "3pm"/"3 pm", "yesterday 15:00"/"yesterday 3pm",
     * "YYYY-MM-DD HH:MM". Falls back to {@code nowMillis} when it can't tell. Package-visible for tests.
     */
    static long parseWhen(String when, long nowMillis) {
        if (when == null) return nowMillis;
        String w = when.trim().toLowerCase();
        java.time.ZoneId z = java.time.ZoneId.systemDefault();
        java.time.LocalDateTime now = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMillis), z);

        // full "YYYY-MM-DD HH:MM"
        java.util.regex.Matcher full = java.util.regex.Pattern.compile(
            "(\\d{4})-(\\d{2})-(\\d{2})[ t](\\d{1,2}):(\\d{2})").matcher(w);
        if (full.find()) {
            java.time.LocalDateTime dt = java.time.LocalDateTime.of(
                Integer.parseInt(full.group(1)), Integer.parseInt(full.group(2)), Integer.parseInt(full.group(3)),
                Integer.parseInt(full.group(4)), Integer.parseInt(full.group(5)));
            return dt.atZone(z).toInstant().toEpochMilli();
        }

        java.time.LocalDate day = now.toLocalDate();
        if (w.contains("yesterday")) day = day.minusDays(1);
        else if (w.contains("today") || w.contains("earlier")) { /* today */ }

        int hour = -1, min = 0;
        java.util.regex.Matcher hm = java.util.regex.Pattern.compile("(\\d{1,2}):(\\d{2})").matcher(w);
        java.util.regex.Matcher ap = java.util.regex.Pattern.compile("(\\d{1,2})\\s*(am|pm)").matcher(w);
        if (hm.find()) { hour = Integer.parseInt(hm.group(1)); min = Integer.parseInt(hm.group(2)); }
        else if (ap.find()) {
            hour = Integer.parseInt(ap.group(1));
            if (ap.group(2).equals("pm") && hour < 12) hour += 12;
            if (ap.group(2).equals("am") && hour == 12) hour = 0;
        }
        if (hour < 0 || hour > 23) return day.atTime(java.time.LocalTime.of(12, 0)).atZone(z).toInstant().toEpochMilli();
        return day.atTime(hour, Math.min(min, 59)).atZone(z).toInstant().toEpochMilli();
    }
}
