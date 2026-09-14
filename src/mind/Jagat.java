import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jagat (जगत् - "the world") - Vyom's awareness of its LIVE environment: the time and part of the day, the
 * app you are in right now, whether you are online, the battery. Where Netra sees a picture and Karna hears
 * the tone, Jagat senses the SITUATION around the whole machine - so Vyom reasons about what you are actually
 * doing right now instead of in a vacuum ("it's late evening and you're in VS Code" changes what a good
 * answer is).
 *
 * Cheap and non-blocking by construction: a low-priority daemon samples the environment on a slow interval
 * and caches ONE snapshot; the reasoning path reads that cached snapshot instantly, with no I/O on the hot
 * path - exactly the Prahari/Gyan/Manthan contract. Every probe is best-effort: a missing permission or a
 * non-macOS host just omits that field, never throws, never blocks a turn.
 *
 * Privacy: it carries the app NAME (low-sensitivity: "Safari", "VS Code") but never window titles or document
 * contents, so nothing you're reading or writing leaks into a prompt. Set VYOM_WORLDSTATE=off to disable it
 * entirely (forPrompt() then returns "").
 */
public final class Jagat {

    /** the one world sensor. Singleton like Chetana.I so both the answerer and the planner can read it cheaply. */
    public static final Jagat I = new Jagat();

    private static final long SAMPLE_MS = 5_000;

    /** an immutable read of the world at one instant. Unknown fields are "" (or null for online-unknown). */
    public static final class Snapshot {
        public final long at;
        public final String clock;      // "9:14 PM"
        public final String day;        // "Tuesday"
        public final String partOfDay;  // "evening"
        public final String app;        // frontmost app name, or ""
        public final String battery;    // "82%" / "82% (charging)" / ""
        public final Boolean online;    // TRUE/FALSE when known, null when unknown
        Snapshot(long at, String clock, String day, String partOfDay, String app, String battery, Boolean online) {
            this.at = at; this.clock = clock; this.day = day; this.partOfDay = partOfDay;
            this.app = app; this.battery = battery; this.online = online;
        }
    }

    private volatile Snapshot snap = null;
    private volatile boolean started, stopped;
    private Thread thread;
    private BooleanSupplier onlineCheck;   // reflects the router's cached online() (injected), or null

    private Jagat() {}

    /** World State is on unless VYOM_WORLDSTATE is explicitly off/false/0. */
    public boolean enabled() {
        String v = Env.get("VYOM_WORLDSTATE");
        return v == null || !(v.equalsIgnoreCase("off") || v.equalsIgnoreCase("false") || v.equals("0"));
    }

    /** The latest snapshot; never null. Falls back to a cheap time-only read until the daemon's first sample
     *  lands, so this is instant on the hot path (no osascript/pmset here). */
    public Snapshot now() {
        Snapshot s = snap;
        return s != null ? s : timeOnly();
    }

    /** Compact one-line ambient context for a prompt, or "" when disabled or empty. */
    public String forPrompt() {
        if (!enabled()) return "";
        return render(now());
    }

    /** Start the background sampler (idempotent). {@code onlineChk} supplies the router's cached online()
     *  (may be null - then the online field stays unknown). No-op when disabled. */
    public synchronized void start(BooleanSupplier onlineChk) {
        this.onlineCheck = onlineChk;
        if (started || !enabled()) return;
        started = true;
        thread = new Thread(() -> {
            while (!stopped) {
                try { snap = sample(); Thread.sleep(SAMPLE_MS); }
                catch (InterruptedException e) { return; }
                catch (Exception ignored) { /* never let a bad sample kill the sensor */ }
            }
        }, "vyom-jagat");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /** Stop the sampler cleanly (app close). Idempotent; the thread is a daemon, so this is just tidy shutdown. */
    public synchronized void stop() { stopped = true; if (thread != null) thread.interrupt(); }

    // ---- sampling ----
    private Snapshot sample() {
        LocalDateTime t = LocalDateTime.now();
        Boolean online = onlineCheck == null ? null : safeOnline();
        return new Snapshot(System.currentTimeMillis(), clock(t), dayName(t), partOfDay(t.getHour()),
                frontmostApp(), battery(), online);
    }

    private Snapshot timeOnly() {
        LocalDateTime t = LocalDateTime.now();
        return new Snapshot(System.currentTimeMillis(), clock(t), dayName(t), partOfDay(t.getHour()), "", "", null);
    }

    private Boolean safeOnline() { try { return onlineCheck.getAsBoolean(); } catch (Exception e) { return null; } }

    // ---- pure, unit-testable formatting ----
    static String dayName(LocalDateTime t) { return t.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH); }

    static String partOfDay(int hour) {
        if (hour < 5)  return "night";
        if (hour < 12) return "morning";
        if (hour < 17) return "afternoon";
        if (hour < 21) return "evening";
        return "night";
    }

    static String clock(LocalDateTime t) {
        int h = t.getHour(), m = t.getMinute();
        String ampm = h < 12 ? "AM" : "PM";
        int h12 = h % 12; if (h12 == 0) h12 = 12;
        return h12 + ":" + (m < 10 ? "0" + m : String.valueOf(m)) + " " + ampm;
    }

    /** parse `pmset -g batt` output into "82%" / "82% (charging)", or "" if no percentage is found. Pure. */
    static String parseBattery(String pmset) {
        if (pmset == null) return "";
        Matcher m = Pattern.compile("(\\d{1,3})%").matcher(pmset);
        if (!m.find()) return "";
        String pct = m.group(1) + "%";
        String low = pmset.toLowerCase();
        boolean discharging = low.contains("discharging") || low.contains("battery power");
        boolean charging = low.contains("ac power") || low.contains("charging") || low.contains("charged");
        return (charging && !discharging) ? pct + " (charging)" : pct;
    }

    /** render a snapshot into one ambient line, omitting unknown fields. Pure + static (unit-testable). */
    static String render(Snapshot s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder("(Right now: ").append(s.day).append(" ").append(s.partOfDay)
                .append(", ").append(s.clock);
        List<String> extra = new ArrayList<>();
        if (s.app != null && !s.app.isBlank())         extra.add("in " + s.app);
        if (s.online != null)                          extra.add(s.online ? "online" : "offline");
        if (s.battery != null && !s.battery.isBlank()) extra.add("battery " + s.battery);
        if (!extra.isEmpty()) sb.append(" — ").append(String.join(", ", extra));
        return sb.append(".)").toString();
    }

    // ---- best-effort environment probes (macOS; fail-soft to "") ----
    private static String frontmostApp() {
        try {
            ToolResult r = Osa.run("tell application \"System Events\" to get name of first application "
                    + "process whose frontmost is true", 3);
            if (r.ok()) {
                String s = r.output() == null ? "" : r.output().strip();
                return s.length() > 40 ? s.substring(0, 40) : s;
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static String battery() {
        try {
            ToolResult r = Proc.run(List.of("pmset", "-g", "batt"), 3);
            if (r.ok()) return parseBattery(r.output());
        } catch (Throwable ignored) {}
        return "";
    }
}
