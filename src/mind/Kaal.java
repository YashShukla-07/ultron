import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Kaal (काल - "time") - Vyom's PROSPECTIVE memory: the faculty that holds a FUTURE intention and fires it when
 * its moment comes. Smriti ({@link Smriti}) remembers the past and Habits ({@link Habits}) notices what recurs,
 * but nothing carried a "do this later" - "remind me to call mom in ten minutes", "nudge me at 6pm". A mind
 * that can only look backward is half a memory; Kaal is the forward half - the hippocampal alarm the others
 * were missing. See docs/JARVIS-ROADMAP.md.
 *
 * Two layers, mirroring {@link Kalpana}:
 *   - {@link #parse} - a fast, deterministic, model-free read of a scheduling request: does this message ask to
 *     be reminded, and WHEN? Relative ("in 10 minutes / 2 hours / 3 days") and clock ("at 6pm", "tomorrow",
 *     "tonight", "noon") forms. Pure + static, so it never adds latency and is fully unit-testable off a fixed now.
 *   - the daemon - follows the Prahari/Manthan/Gyan contract: a low-priority daemon thread on a slow interval,
 *     persisted intents, a complete no-op when there is nothing due. When an intent comes due it fires through
 *     the same log sink the rest of the mind uses (the HUD activity feed / voice), then is marked done.
 *
 * It NEVER acts on the reminder - it only surfaces it, so Yash decides what to do when it lands. Owned by
 * {@link Buddhi}; persisted atomically like his other faculties.
 */
public class Kaal {

    // ---- tuning ----
    private static final long CHECK_INTERVAL_MS = 15_000;          // how often the daemon wakes to fire what's due
    private static final int  MAX               = 200;            // cap the store
    private static final long KEEP_FIRED_MS     = 24 * 3600_000L; // prune a fired intent a day after it fired

    /**
     * The reminder cues that mark a SCHEDULING request, matched only at the START of the message (after any
     * polite lead-in) so an imperative "remind me …" is caught while a QUESTION that merely mentions reminders
     * ("how do I set a reminder at 6pm?") is not hijacked. Deliberately distinct from the "remember X" memory command.
     */
    private static final List<String> CUES = List.of(
        "remind me", "reminder", "ping me", "nudge me", "wake me", "alert me",
        "set a reminder", "set an alarm", "set a timer");

    /** polite lead-ins stripped before the start-cue test, so "can you remind me …" / "hey vyom, ping me …" still count. */
    private static final List<String> LEADINS = List.of(
        "hey vyom ", "hey vyom, ", "ok vyom ", "hey ", "ok ", "okay ", "please ", "pls ",
        "can you ", "could you ", "would you ", "can u ", "vyom ", "vyom, ");

    // ---- pure parsing (no state, unit-testable off a fixed 'now') ----
    private static final Pattern REL = Pattern.compile(
        "\\bin\\s+(a|an|\\d+)\\s*(second|sec|minute|min|hour|hr|day)s?\\b");
    private static final Pattern CLK = Pattern.compile(
        "\\bat\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b");
    private static final Pattern DAY = Pattern.compile(
        "\\b(tonight|tomorrow morning|tomorrow|noon|midnight)\\b");

    /** the reminder-cue prefixes stripped off the front of the message to leave just the thing to be reminded of. */
    private static final List<String> PREFIXES = List.of(
        "set a reminder to ", "set a reminder for ", "set an alarm to ", "set an alarm for ",
        "set a timer to ", "set a timer for ",
        "remind me to ", "remind me that ", "remind me ", "reminder to ", "reminder: ", "reminder ",
        "ping me to ", "ping me ", "nudge me to ", "nudge me ", "wake me to ", "wake me ",
        "alert me to ", "alert me ", "to ");

    /** a scheduling request parsed out of a message: what to be reminded of, and when (epoch millis). */
    static final class Parsed {
        final String text; final long dueAt;
        Parsed(String text, long dueAt) { this.text = text; this.dueAt = dueAt; }
    }

    /**
     * Read a message for a "remind me … when" request. Returns the parsed intent, or null when the message
     * isn't a reminder or carries no parseable time (a reminder without a time isn't actionable, so it falls
     * through to normal handling). Pure + static: 'now' is passed in so the same input always parses the same.
     */
    static Parsed parse(String message, long now) {
        if (message == null) return null;
        String lower = message.toLowerCase();
        if (!isReminderRequest(lower)) return null;

        long due = -1; int tStart = -1, tEnd = -1;
        Matcher rel = REL.matcher(lower);
        if (rel.find()) {
            due = now + relMillis(rel.group(1), rel.group(2));
            tStart = rel.start(); tEnd = rel.end();
        } else {
            Matcher clk = CLK.matcher(lower);
            Matcher day = DAY.matcher(lower);
            if (clk.find()) {
                due = clockMillis(clk.group(1), clk.group(2), clk.group(3), now);
                tStart = clk.start(); tEnd = clk.end();
            } else if (day.find()) {
                due = dayMillis(day.group(1), now);
                tStart = day.start(); tEnd = day.end();
            }
        }
        if (due <= now) return null;
        return new Parsed(extractText(message, tStart, tEnd), due);
    }

    /**
     * Is this message an imperative scheduling request (not a question that merely mentions reminders)? A cue
     * must sit at the START, after stripping any polite lead-in, and a question mark disqualifies it. Pure + static.
     */
    static boolean isReminderRequest(String lower) {
        if (lower == null) return false;
        String s = lower.strip();
        if (s.contains("?")) return false;                     // "how do I set a reminder at 6pm?" is a question, not a request
        boolean stripped = true;
        while (stripped) {                                     // peel polite lead-ins: "can you please remind me …"
            stripped = false;
            for (String l : LEADINS) if (s.startsWith(l)) { s = s.substring(l.length()); stripped = true; break; }
        }
        for (String c : CUES) if (s.startsWith(c)) return true;
        return false;
    }

    private static long relMillis(String n, String unit) {
        long q = (n.equals("a") || n.equals("an")) ? 1 : Long.parseLong(n);
        switch (unit) {
            case "second": case "sec": return q * 1000L;
            case "minute": case "min": return q * 60_000L;
            case "hour":   case "hr":  return q * 3600_000L;
            case "day":                return q * 86_400_000L;
            default:                   return q * 60_000L;
        }
    }

    /** an absolute clock time today - or tomorrow if that time has already passed today. */
    private static long clockMillis(String hh, String mm, String ampm, long now) {
        int h = Integer.parseInt(hh);
        int m = mm == null ? 0 : Integer.parseInt(mm);
        if ("pm".equals(ampm) && h < 12) h += 12;
        if ("am".equals(ampm) && h == 12) h = 0;
        if (h > 23 || m > 59) return -1;
        ZonedDateTime nowZ = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneId.systemDefault());
        ZonedDateTime at = nowZ.with(LocalTime.of(h, m)).withSecond(0).withNano(0);
        if (!at.isAfter(nowZ)) at = at.plusDays(1);   // that time already passed today -> tomorrow
        return at.toInstant().toEpochMilli();
    }

    private static long dayMillis(String word, long now) {
        ZonedDateTime nowZ = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneId.systemDefault());
        ZonedDateTime at;
        switch (word) {
            case "tonight":          at = nowZ.with(LocalTime.of(20, 0)); if (!at.isAfter(nowZ)) at = nowZ.plusHours(1); break;
            case "tomorrow morning": at = nowZ.plusDays(1).with(LocalTime.of(9, 0)); break;
            case "tomorrow":         at = nowZ.plusDays(1).with(LocalTime.of(9, 0)); break;
            case "noon":             at = nowZ.with(LocalTime.NOON); if (!at.isAfter(nowZ)) at = at.plusDays(1); break;
            case "midnight":         at = nowZ.plusDays(1).toLocalDate().atStartOfDay(ZoneId.systemDefault()); break;
            default:                 return -1;
        }
        return at.withSecond(0).withNano(0).toInstant().toEpochMilli();
    }

    /** strip the time phrase and the reminder cue, leaving just the thing to be reminded of. Pure + static. */
    static String extractText(String message, int tStart, int tEnd) {
        String s = (tStart >= 0 && tEnd >= tStart)
                ? (message.substring(0, tStart) + message.substring(tEnd)) : message;
        s = s.replaceAll("\\s+", " ").trim();
        String low = s.toLowerCase();
        boolean stripped = true;
        while (stripped) {                              // peel polite lead-ins first ("can you please …")
            stripped = false;
            for (String l : LEADINS) if (low.startsWith(l)) { s = s.substring(l.length()); low = s.toLowerCase(); stripped = true; break; }
        }
        for (String p : PREFIXES) {
            if (low.startsWith(p)) { s = s.substring(p.length()); low = s.toLowerCase(); }
        }
        s = s.replaceAll("^[\\s,:.-]+", "").replaceAll("[\\s,:.;!]+$", "").trim();
        if (s.toLowerCase().startsWith("to ")) s = s.substring(3).trim();
        if (s.toLowerCase().endsWith(" please")) s = s.substring(0, s.length() - 7).trim();
        return s.isEmpty() ? "that" : s;
    }

    /** a short, human phrasing of a delay, for the confirmation line ("in 10 minutes", "in 2 hours"). */
    static String humanWhen(long deltaMs) {
        long sec = deltaMs / 1000;
        if (sec < 90)            return "shortly";
        long min = sec / 60;
        if (min < 90)            return "in " + min + " minute" + (min == 1 ? "" : "s");
        long hr = min / 60;
        if (hr < 36)             return "in " + hr + " hour" + (hr == 1 ? "" : "s");
        long day = hr / 24;
        return "in " + day + " day" + (day == 1 ? "" : "s");
    }

    // ---- a scheduled intention ----
    public static final class Intent {
        public final String text; public final long dueAt; public final long created; public volatile boolean fired;
        Intent(String text, long dueAt, long created, boolean fired) {
            this.text = text; this.dueAt = dueAt; this.created = created; this.fired = fired;
        }
    }

    // ---- live store + daemon ----
    private final Path file;
    private final List<Intent> intents = Collections.synchronizedList(new ArrayList<>());
    private volatile boolean started = false;
    private volatile boolean stopped = false;
    private Thread thread;
    private Consumer<String> log = s -> {};       // background notices -> HUD activity feed
    private Consumer<String> onFire = null;       // a fired reminder -> a prominent sink (spoken by the GUI)

    public Kaal() { this(Paths.get(AppDirs.workspace(), "kaal", "intents.txt")); }

    /** test seam: back the store with an explicit file so unit tests never touch the real one. */
    Kaal(Path file) { this.file = file; load(); }

    /** route background notices to a sink (e.g. the HUD activity feed). */
    public void setLog(Consumer<String> log) { if (log != null) this.log = log; }

    /** route a FIRED reminder to a prominent sink (the GUI speaks it + surfaces it), given the reminder text. */
    public void setFireSink(Consumer<String> onFire) { this.onFire = onFire; }

    /**
     * Capture a scheduling request from a user turn. Returns a confirmation line to reply with when the message
     * IS a "remind me … when" request (already stored + persisted), or null when it isn't - so ordinary turns
     * fall straight through to normal handling. Deterministic, instant - no model call.
     */
    public String capture(String message) {
        // Read "now" through Dwar (BRAIN-ROADMAP §B.1 — time is read via the gate, not a private clock; Part 05:
        // the relay is where the present moment is sourced). ONE read, so the stored due-time and the spoken
        // "when" are computed against the same instant. Dwar.now() is always fresh (reliability 1.0).
        long now = Dwar.I.now().value();
        Parsed p = parse(message, now);
        if (p == null) return null;
        add(new Intent(p.text, p.dueAt, now, false));
        return "Okay - I'll remind you to " + p.text + " " + humanWhen(p.dueAt - now) + ".";
    }

    private synchronized void add(Intent i) {
        intents.add(i);
        while (intents.size() > MAX) intents.remove(0);
        save();
    }

    /** how many intentions are still waiting to fire (for the HUD / status). */
    public synchronized int pending() {
        int n = 0;
        for (Intent i : intents) if (!i.fired) n++;
        return n;
    }

    /** start the background daemon (idempotent). Called when the app opens (from Buddhi). */
    public synchronized void start() {
        if (started) return;
        started = true;
        thread = new Thread(this::loop, "vyom-kaal");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /** stop the daemon cleanly (app close). Idempotent - every change already persisted the moment it happened. */
    public synchronized void stop() {
        stopped = true;
        if (thread != null) thread.interrupt();
    }

    private void loop() {
        while (!stopped) {
            try {
                Thread.sleep(CHECK_INTERVAL_MS);
                fireDue();
            } catch (InterruptedException e) {
                return;
            } catch (Exception ignored) {
                // never let a bad pass kill the daemon; try again next interval.
            }
        }
    }

    /** fire everything now due, prune long-fired intents, and persist once if anything changed. */
    synchronized void fireDue() { fireDue(System.currentTimeMillis()); }

    /** test seam: the same pass against an explicit "now", so the reminder → REORIENT path is deterministic. */
    synchronized void fireDue(long now) {
        boolean changed = false;
        for (Intent i : intents) {
            if (!i.fired && i.dueAt <= now) {
                i.fired = true;
                log.accept("⏰ reminder - you asked me to " + i.text);   // HUD activity feed
                if (onFire != null) { try { onFire.accept(i.text); } catch (Throwable ignore) {} }   // spoken by the GUI
                // BRAIN-AUDIT #3: a reminder coming due IS the salient external event the arbiter's REORIENT mode was
                // built for (Dhyaan.nextMode: "Idle + a salient external event (a reminder came due …) → REORIENT"),
                // but nothing ever produced it, so REORIENT was unreachable. Now the fire drives the one arbiter: while
                // idle it reorients (the default mode yields at once — Part 18 §11 L109 "it yields immediately to a
                // salient interrupt" — so an in-flight Manthan cycle aborts, and the self-report says something came
                // up), then decays back to INTERNAL after the dwell (Part 19 transient switching); during a live turn
                // (BackgroundGate.busy) the task holds. Best-effort: an arbiter hiccup never blocks the reminder.
                try { Dwar.I.arbitrate(BackgroundGate.busy(), true); } catch (Throwable ignore) {}
                changed = true;
            }
        }
        if (intents.removeIf(i -> i.fired && now - Math.max(i.dueAt, i.created) > KEEP_FIRED_MS)) changed = true;
        if (changed) save();
    }

    // ---- persistence (atomic, mirrors his other faculties) ----
    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) {
                if (line.isBlank()) continue;
                String[] p = line.split("\\|", 4);
                if (p.length < 4) continue;
                try {
                    intents.add(new Intent(p[3], Long.parseLong(p[0].strip()),
                            Long.parseLong(p[1].strip()), p[2].strip().equals("1")));
                } catch (NumberFormatException ignore) {}
            }
            while (intents.size() > MAX) intents.remove(0);
        } catch (IOException e) {
            System.out.println("  kaal load failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Intent i : intents)
                sb.append(i.dueAt).append('|').append(i.created).append('|')
                  .append(i.fired ? '1' : '0').append('|')
                  .append(i.text.replace("\n", " ")).append('\n');
            AppDirs.writeAtomic(file, sb.toString());
        } catch (IOException e) {
            System.out.println("  kaal save failed: " + e.getMessage());
        }
    }
}
