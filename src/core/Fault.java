import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;

/**
 * Fault - the diagnostics spine that makes silent failures speak up. A swallowed {@code catch (Exception ignored){}}
 * loses the failure into the void: the user sees a feature "do nothing" and can't tell why. Fault gives every
 * failure that matters ONE place to land - a capped in-memory ring, a rotating log under the workspace, and an
 * optional live listener (the HUD) - so a real failure is recorded and inspectable ("faults" command) instead of
 * vanishing, WITHOUT spamming the hot path (best-effort cosmetic catches are left silent on purpose).
 *
 * Deliberately dependency-free and never-throwing: noting a fault must be safe to call from inside any catch
 * block, including one on the failure path, so it can never make a bad situation worse. describe/render are pure.
 */
public final class Fault {

    /** one recorded failure: when, where (a short context label), and what (the error message). */
    public record Entry(long at, String where, String msg) {}

    static final int MAX = 200;
    // VYOM_FAULT_LOG overrides the file (TestRunner points it at a temp file, so the suite's deliberate fake faults —
    // "boom", "x" — never pollute the REAL workspace faults.log the live checks read as evidence).
    private static final Path LOG = logPath();

    static Path logPath() {
        String o = Env.get("VYOM_FAULT_LOG");
        return (o != null && !o.isBlank()) ? Paths.get(o.strip()) : Paths.get(AppDirs.workspace(), "faults.log");
    }
    private static final Deque<Entry> RECENT = new ArrayDeque<>();
    private static volatile Consumer<String> listener;   // optional live sink (e.g. the HUD activity feed)
    private static long total = 0;                        // lifetime count, for a "N faults" summary

    private Fault() {}

    /** record a failure from a caught throwable (the common case). Never throws. */
    public static void note(String where, Throwable t) { note(where, describe(t)); }

    /** record a failure from a plain message. Never throws - safe to call from any catch block. */
    public static synchronized void note(String where, String msg) {
        try {
            Entry e = new Entry(System.currentTimeMillis(), safe(where), safe(msg));
            RECENT.addLast(e);
            total++;
            while (RECENT.size() > MAX) RECENT.removeFirst();
            persist();
            Consumer<String> l = listener;
            if (l != null) l.accept("⚠ " + e.where() + " — " + e.msg());
        } catch (Throwable ignored) { /* diagnostics must never itself throw */ }
    }

    /** the most recent faults (rendered), newest last, up to {@code n}. */
    public static synchronized List<String> recent(int n) {
        List<String> out = new ArrayList<>();
        for (Entry e : RECENT) out.add(render(e));
        return out.subList(Math.max(0, out.size() - Math.max(0, n)), out.size());
    }

    /** how many faults have been recorded this run (for a one-line summary). */
    public static synchronized long count() { return total; }

    /** route new faults to a live sink (the HUD). Only the latest listener is kept. */
    public static void onFault(Consumer<String> l) { listener = l; }

    // ---- pure helpers (unit-tested) ----
    /** a compact one-line description of a throwable: "Type: message", or just "Type" when there's no message. */
    static String describe(Throwable t) {
        if (t == null) return "unknown error";
        String cls = t.getClass().getSimpleName();
        String m = t.getMessage();
        return (m == null || m.isBlank()) ? cls : cls + ": " + m.strip();
    }

    /** render one entry as a log/console line: "<time>  <where> — <msg>". Pure. */
    static String render(Entry e) {
        String when = java.time.LocalDateTime
                .ofInstant(java.time.Instant.ofEpochMilli(e.at()), java.time.ZoneId.systemDefault())
                .withNano(0).toString();
        return when + "  " + e.where() + " — " + e.msg();
    }

    private static String safe(String s) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').replace('\t', ' ').strip();
        return t.length() > 240 ? t.substring(0, 240) + " …" : t;
    }

    private static void persist() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Entry e : RECENT) sb.append(render(e)).append('\n');
            AppDirs.writeAtomic(LOG, sb.toString());
        } catch (Exception ignored) { /* the log is a convenience; losing it must not fail the note */ }
    }
}
