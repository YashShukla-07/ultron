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
 * <p><b>Freshness Contract (docs/BRAIN-ROADMAP.md §B.1 — research P2, Parts 08/10/05).</b> A cached snapshot
 * is a <i>percept with an age</i>, never "now". Each field is exposed as a {@link Fresh} datum
 * ({@code value, tSensed, tReceived, source, reliability}) with its own staleness horizon (battery ~15 s,
 * app/online ~30 s; time is recomputed live). On use at {@link #forPrompt(String)} exactly one of the three
 * legal moves applies per field: <b>refresh-on-demand</b> (a cheap blocking {@code pmset} re-sample for the
 * battery - "the bug field"), <b>label</b> with its age ("battery 82% (as of 3 min ago)"), or <b>omit</b>
 * (decay to empty past a hard horizon). The illegal move - printing a value with no age as if current - is
 * the battery bug, and is now impossible to express: every field goes through {@link #fieldDisplay}. This is
 * the insula lesson (Part 10: self-state is "how do you feel - <i>now</i>?", stamped {@code as_of}) and the
 * hippocampal rule (Part 08: "memory answers <i>what WAS</i>; only perception answers <i>what IS</i>").
 *
 * Privacy: it carries the app NAME (low-sensitivity: "Safari", "VS Code") but never window titles or document
 * contents, so nothing you're reading or writing leaks into a prompt. Set VYOM_WORLDSTATE=off to disable it
 * entirely (forPrompt() then returns "").
 */
public final class Jagat {

    /** the one world sensor. Singleton like Chetana.I so both the answerer and the planner can read it cheaply. */
    public static final Jagat I = new Jagat();

    private static final long SAMPLE_MS = 5_000;

    // ---- per-field staleness horizons (ms), from Roadmap §B.1. A datum is "now" only inside its horizon. ----
    static final long BATTERY_HZ = 15_000;   // battery %/charging changes fast; the bug field
    static final long APP_HZ     = 30_000;   // frontmost app / online change on a user action
    static final long ONLINE_HZ  = 30_000;
    /** past this a field decays to empty rather than assert a value (the "omit" legal move). */
    static final long HARD        = 10 * 60_000;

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

    /** the Dwar channel the battery percept is published to, so its freshness is enforced AT THE GATE (Phase 1,
     *  P2 single enforcement point; Part 05 relay). */
    static final String BAT_CHANNEL = "jagat.battery";

    /** the battery datum the gate resolved on the most recent {@link #gatedLine} call - lets the faculty-trace
     *  report the bug field's age/source. Null until the first gated line. */
    private volatile Fresh<String> lastGateBattery;

    private volatile Snapshot snap = null;
    private volatile boolean started, stopped;
    private Thread thread;
    private BooleanSupplier onlineCheck;   // reflects the router's cached online() (injected), or null

    // change-detection state (P1: emit on change, not every steady-state tick). The last values actually
    // reported into a turn; delta() compares the live reading against these.
    private volatile String lastApp, lastBattery;
    private volatile Boolean lastOnline;
    private volatile boolean everReported;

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

    // ---- per-field Fresh accessors (every reading knows its age; P2) ----

    /** the battery as an aged datum. {@code force} (or a stale cache) triggers a cheap blocking {@code pmset}
     *  re-sample on the hot path - the refresh-on-demand legal move for "the bug field" (Roadmap §B.1). */
    public Fresh<String> battery(boolean force) {
        Snapshot s = snap;
        long ts = s == null ? System.currentTimeMillis() : s.at;
        String cached = s == null ? "" : s.battery;
        Fresh<String> f = (cached == null || cached.isBlank())
                ? Fresh.<String>none("pmset") : Fresh.at(cached, ts, "pmset", 0.9);
        if (!enabled()) return f;
        if (force || !f.present() || f.stale(BATTERY_HZ)) {
            String re = battery();                       // blocking pmset probe (cap 3s), "" on failure
            if (re != null && !re.isBlank()) return Fresh.now(re, "pmset(resampled)", 0.95);
        }
        return f;
    }

    /** the frontmost app as an aged datum (no hot-path re-sample: the daemon refreshes it every 5 s). */
    public Fresh<String> app() {
        Snapshot s = snap;
        if (s == null || s.app == null || s.app.isBlank()) return Fresh.none("frontApp");
        return Fresh.at(s.app, s.at, "frontApp", 0.9);
    }

    /** online/offline as an aged datum (null value = unknown). */
    public Fresh<Boolean> online() {
        Snapshot s = snap;
        if (s == null || s.online == null) return Fresh.none("router");
        return Fresh.at(s.online, s.at, "router", 0.9);
    }

    /** Compact one-line ambient context for a prompt, or "" when disabled. Time is recomputed live; each
     *  volatile field goes through the Freshness Contract (refresh / label / omit). */
    public String forPrompt() { return forPrompt(null); }

    /** As {@link #forPrompt()}, but a power/battery question forces a fresh battery re-sample so a situational
     *  "am I charging?" is answered against reality, never a stale cached "now" (acceptance criterion 2). */
    public String forPrompt(String question) {
        if (!enabled()) return "";
        boolean power = isPowerQuestion(question);
        Fresh<String> bat = battery(power);
        Fresh<String> app = app();
        Fresh<Boolean> on = online();
        String line = renderResolved(bat, app, on, LocalDateTime.now());
        recordLast(bat, app, on);
        return line;
    }

    /**
     * The ambient world line with the battery field's freshness ENFORCED AT THE GATE (Dwar) - the Phase 1
     * (BRAIN-ROADMAP §D Phase 1) path the answer uses. Jagat <i>publishes</i> the battery percept to {@link Dwar}
     * and <i>reads</i> it back through the gate, so a stale "the bug field" is re-sampled (or, absent a probe,
     * withheld) in ONE place - the single freshness-enforcement point (P2; Part 05: the relay holds no cache and
     * drops anything outside its validity window). Output is byte-for-byte identical to {@link #forPrompt(String)}:
     * a power question forces a fresh re-sample, else the gate re-samples only when the cached battery is stale;
     * app/online/time keep their richer label/omit resolution in {@link #renderResolved}. So this changes <i>how</i>
     * the battery's freshness is enforced (now via the gate), not <i>what</i> the line says - a wiring refactor.
     */
    public String gatedLine(String question) {
        if (!enabled()) return "";
        boolean power = isPowerQuestion(question);
        Snapshot s = snap;
        long ts = s == null ? System.currentTimeMillis() : s.at;
        String cachedBat = s == null ? "" : s.battery;
        Fresh<String> cached = (cachedBat == null || cachedBat.isBlank())
                ? Fresh.<String>none("pmset") : Fresh.at(cachedBat, ts, "pmset", 0.9);
        // publish the battery percept to the gate with a blocking pmset re-sampler; the gate enforces freshness.
        Dwar.I.publish(BAT_CHANNEL, cached, () -> {
            String re = battery();                     // blocking pmset probe (cap 3s), "" on failure
            return (re != null && !re.isBlank()) ? Fresh.now(re, "pmset(resampled)", 0.95)
                                                 : Fresh.<String>none("pmset(resampled)");
        });
        // a power/battery question forces a fresh re-sample (refresh-on-demand); otherwise the gate re-samples
        // only when the cached datum is stale(15s) - exactly battery(force)'s old contract, now enforced at Dwar.
        Fresh<String> bat = power ? Dwar.I.forceResample(BAT_CHANNEL) : Dwar.I.read(BAT_CHANNEL, BATTERY_HZ);
        if (bat == null || !bat.present()) bat = cached;   // re-sample failed/withheld -> cached (renderResolved labels/omits)
        Fresh<String> app = app();
        Fresh<Boolean> on = online();
        String line = renderResolved(bat, app, on, LocalDateTime.now());
        lastGateBattery = bat;
        recordLast(bat, app, on);
        return line;
    }

    /** the battery datum the gate resolved on the most recent {@link #gatedLine} (for the faculty-trace), or null. */
    public Fresh<String> lastGateBattery() { return lastGateBattery; }

    /** The volatile fields that have CHANGED since the last report (P1 change-detection: report on change,
     *  not every steady-state tick). Empty on steady state. The mechanism; the gate (Dwar, Phase 1) will
     *  consume it to burst-emit a changed channel while a steady one stays quiet. */
    public synchronized List<String> delta() {
        List<String> out = new ArrayList<>();
        Fresh<String> b = battery(false);
        Fresh<String> a = app();
        Fresh<Boolean> o = online();
        if (b.present() && (!everReported || b.changedFrom(lastBattery))) out.add("battery " + b.value());
        if (a.present() && (!everReported || a.changedFrom(lastApp)))     out.add("app " + a.value());
        if (o.present() && (!everReported || o.changedFrom(lastOnline)))  out.add(o.value() ? "online" : "offline");
        return out;
    }

    private synchronized void recordLast(Fresh<String> bat, Fresh<String> app, Fresh<Boolean> on) {
        if (bat != null && bat.present()) lastBattery = bat.value();
        if (app != null && app.present()) lastApp = app.value();
        if (on  != null && on.present())  lastOnline = on.value();
        everReported = true;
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

    /** test seam: force the cached snapshot so the Freshness Contract and change-detection can be unit-tested
     *  without the daemon or a real {@code pmset}/{@code osascript} probe. Pass null to clear. */
    void injectForTest(Snapshot s) { this.snap = s; }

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

    /** true when the question is about live POWER STATE - charging / plugged in / this machine's battery
     *  level - which forces a fresh battery re-sample (refresh-on-demand). Deliberately requires a current-
     *  state cue, NOT a bare "battery", so a concept question ("what is a battery made of") is untouched and
     *  stays cacheable. Pure + static. */
    static boolean isPowerQuestion(String q) {
        if (q == null) return false;
        String g = q.toLowerCase();
        // unambiguous current-state cues
        if (g.contains("charging") || g.contains("plugged") || g.contains("unplug")
                || g.contains("on power") || g.contains("on ac")) return true;
        // battery/charge as live self-state (possessive or a level/status qualifier), never the bare noun
        return g.contains("my battery") || g.contains("my charge")
            || g.contains("battery level") || g.contains("battery percent") || g.contains("battery status")
            || g.contains("battery left") || g.contains("battery life") || g.contains("battery health")
            || g.contains("low battery") || g.contains("battery low")
            || g.contains("how much battery") || g.contains("how much charge") || g.contains("charge level");
    }

    /**
     * true when the question asks for Vyom's CURRENT power STATE — the interoceptive read ("am I charging?",
     * "what's my battery?") that the self-state reflex answers DIRECTLY from the live sensor, never the planner
     * (Part 10 insula/interoception: self-state is read from live signals, not planned; §B.1). It is tighter than
     * {@link #isPowerQuestion}: a CONCEPTUAL question that merely mentions charging/batteries ("how does charging
     * work", "what is a battery made of", "why do batteries degrade") wants an EXPLANATION, so it is excluded and
     * falls through to normal answering. Pure + static.
     */
    static boolean isPowerStateQuestion(String q) {
        if (!isPowerQuestion(q)) return false;
        String g = q.toLowerCase();
        return !(g.contains("how does") || g.contains("how do ") || g.contains("what is a") || g.contains("what's a")
              || g.contains("explain") || g.contains("made of") || g.contains("why do") || g.contains("why does")
              || g.contains(" work") || g.contains("how long does it take"));
    }

    /**
     * A direct, honest one-line answer to a power-state question, built from a battery reading ("47%" or
     * "47% (charging)"), or {@code null} when there is no reading (no battery hardware / probe failed) so the
     * caller falls through to normal handling. Pure + static. The reading's charging flag comes from
     * {@link #parseBattery} (AC/charging/charged → "(charging)").
     */
    static String chargingAnswer(String battery) {
        if (battery == null || battery.isBlank()) return null;
        String b = battery.trim();
        boolean charging = b.toLowerCase().contains("(charging)");
        String pct = b.replaceAll("(?i)\\s*\\(charging\\)", "").trim();
        return charging
            ? "Yes — you're plugged in and charging" + (pct.isEmpty() ? "." : ", battery at " + pct + ".")
            : "No — you're on battery" + (pct.isEmpty() ? "." : ", at " + pct + ".");
    }

    /**
     * true when the question asks for LIVE self/world state - "what IS", answerable only by perception now:
     * battery/power, connectivity, the clock/date, the current app/situation. Research anchor: Part 08
     * "memory answers <i>what WAS</i>; only perception answers <i>what IS</i>" - so a reflex/plan cache must
     * NEVER replay a remembered answer to one of these (the frozen-replay rule, P2). Deliberately scoped to
     * present-state phrasings so a stable concept question ("how does the internet work") stays cacheable.
     * Pure + static.
     */
    static boolean isLiveStateQuestion(String q) {
        if (q == null) return false;
        String g = q.toLowerCase();
        if (isPowerQuestion(g)) return true;
        // connectivity — current state only (not "how does the internet work")
        if (g.contains("am i online") || g.contains("am i offline") || g.contains("are we online")
                || g.contains("am i connected") || g.contains("internet working") || g.contains("is the internet")
                || g.contains("wifi connected") || g.contains("connected to wifi") || g.contains("am i on wifi")
                || g.contains("is the wifi")) return true;
        // the clock / today's date, as of now
        if (g.contains("what time") || g.contains("time is it") || g.contains("the time now")
                || g.contains("what day is") || g.contains("what's the date") || g.contains("whats the date")
                || g.contains("today's date") || g.contains("what is the date") || g.contains("what date is")) return true;
        // the current app / situation
        if (g.contains("which app") || g.contains("what app") || g.contains("current app")
                || g.contains("where am i") || g.contains("what am i doing") || g.contains("what am i in")) return true;
        return false;
    }

    /**
     * true when the question is SITUATIONAL — it asks Vyom to reason about the here-and-now: either a direct
     * live-state read ({@link #isLiveStateQuestion}) OR a "given where I am right now, what next?" question
     * where the live world (time of day, what you're in, battery) genuinely shapes a good answer ("what should
     * I do now?", "what's next?"). This is the precondition that makes the ambient world line <b>relevant</b>
     * (Phase 2, BRAIN-ROADMAP §D Phase 2 acceptance #1: Jagat appears only on situational questions; Part 15
     * P5 — relevance gates salience). On an ordinary factual lookup ("what is the capital of France") this is
     * false, so the world line is suppressed at the gate rather than hijacking the turn. Pure + static.
     */
    static boolean isSituationalQuestion(String q) {
        if (q == null) return false;
        if (isLiveStateQuestion(q)) return true;
        String g = q.toLowerCase();
        return g.contains("what should i do") || g.contains("what do i do now") || g.contains("what to do now")
            || g.contains("what now") || g.contains("what's next") || g.contains("whats next")
            || g.contains("what next") || g.contains("what should i work on") || g.contains("what should i focus")
            || g.contains("should i take a break") || g.contains("what's going on") || g.contains("whats going on");
    }

    /** relative-time cues: a number of days/weeks/months/years next to one of these is a value COMPUTED from
     *  "now" (a countdown, an elapsed span, an age), which goes stale as the clock advances (BRAIN-AUDIT #9). */
    private static final java.util.List<String> REL_TIME_CUES = java.util.List.of(
        "left", "until", "ago", "remaining", "from now", "to go", "away", "old",
        "this year", "from today", "as of today", "days left", "countdown", "elapsed", "so far this");

    /**
     * true when an ANSWER text embeds a live or time-derived value that must never be frozen as a reflex. Belt-and-
     * suspenders for the frozen-replay rule (BRAIN-ROADMAP §B.1 — P2; Part 08 "memory answers what WAS; only
     * perception answers what IS"): an answer that parroted the live state, OR computed a value off TODAY's date,
     * would re-assert a stale "now" the next time the reflex fired. Pure + static. Catches:
     * <ul>
     *   <li>the Jagat ambient line {@code (Right now: …)} and a live battery {@code NN% (charging)} reading;</li>
     *   <li><b>BRAIN-AUDIT #9</b> — TODAY's exact date in the text (the task prompt injects today's date, so a
     *       "from today (YYYY-MM-DD) …" countdown/age answer echoes it), or a {@code <N> day/week/month/year(s)}
     *       figure next to a relative-time cue (left/until/ago/old/…): both are computed from the clock and expire.
     *       This generalises the old guard beyond its two fixed formats ("how many days until christmas",
     *       "how old is someone born in 1990" were previously cacheable with a 365-day TTL).</li>
     * </ul>
     */
    static boolean embedsLiveValue(String answer) {
        if (answer == null) return false;
        String s = answer.toLowerCase();
        if (s.contains("(right now:")) return true;                      // the Jagat ambient context line
        if (s.matches("(?s).*\\b\\d{1,3}%\\s*\\(charging\\).*")) return true;  // a live battery reading
        if (s.contains(java.time.LocalDate.now().toString())) return true;    // a value anchored on TODAY's date
        boolean relSpan = s.matches("(?s).*\\b\\d{1,6}\\s+(day|days|week|weeks|month|months|year|years)\\b.*");
        return relSpan && Words.hasAny(s, REL_TIME_CUES);               // a countdown / elapsed / age figure
    }

    /** render a snapshot into one ambient line, omitting unknown fields. Pure + static (unit-testable).
     *  Legacy formatter for a fully-known snapshot; the freshness-aware path is {@link #renderResolved}. */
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

    /** render the ambient line with the Freshness Contract applied per field - the only renderer the answer
     *  path uses. Same shape/order as {@link #render(Snapshot)}, but each volatile field is current, aged-
     *  labelled, or omitted; time is always live. Pure + static (feed it Fresh data with controlled ages). */
    static String renderResolved(Fresh<String> battery, Fresh<String> app, Fresh<Boolean> online, LocalDateTime t) {
        StringBuilder sb = new StringBuilder("(Right now: ").append(dayName(t)).append(" ")
                .append(partOfDay(t.getHour())).append(", ").append(clock(t));
        List<String> extra = new ArrayList<>();
        String a = fieldDisplay(app, APP_HZ);
        if (!a.isBlank()) extra.add("in " + a);
        String on = onlineDisplay(online);
        if (!on.isBlank()) extra.add(on);
        String b = fieldDisplay(battery, BATTERY_HZ);
        if (!b.isBlank()) extra.add("battery " + b);
        if (!extra.isEmpty()) sb.append(" — ").append(String.join(", ", extra));
        return sb.append(".)").toString();
    }

    /** the three legal moves for one string field: current → the value; stale-but-usable → value + "(as of
     *  …)"; absent or past the hard horizon → "" (omit). A bare stale "now" is never produced. */
    static String fieldDisplay(Fresh<String> f, long hz) {
        if (f == null || !f.present()) return "";
        String v = f.value();
        if (v == null || v.isBlank()) return "";
        long age = f.ageMs();
        if (age <= hz)   return v;          // current
        if (age >= HARD) return "";         // decay to empty - refuse to assert
        return v + asOf(age);               // label with its age
    }

    /** online/offline with the same three legal moves. */
    static String onlineDisplay(Fresh<Boolean> f) {
        if (f == null || !f.present()) return "";
        long age = f.ageMs();
        if (age >= HARD) return "";
        String base = f.value() ? "online" : "offline";
        return age <= ONLINE_HZ ? base : base + asOf(age);
    }

    /** a human "(as of N …)" age label. Never claims "now" - that is the point. Pure + static. */
    static String asOf(long ageMs) {
        if (ageMs < 60_000)        return " (as of moments ago)";
        if (ageMs < 3_600_000)     return " (as of " + Math.round(ageMs / 60_000.0) + " min ago)";
        return " (as of " + Math.round(ageMs / 3_600_000.0) + " h ago)";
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
