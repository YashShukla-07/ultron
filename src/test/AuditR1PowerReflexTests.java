import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * BRAIN-AUDIT residual <b>R1</b> (LOW, but it returns a CONFIDENTLY WRONG answer) — the power-state interoception
 * reflex was keyed on SUBSTRINGS and HARD-SHORT-CIRCUITED the planner. {@code "on ac"} fired inside "on
 * <b>ac</b>count", bare {@code "charging"} inside "charging bull" / "charging station" / "over<b>charging</b>", so
 * "put it on account" was answered <i>"No — you're on battery, at 51%."</i> — and, because the reflex ran before
 * any planning, nothing could out-vote it.
 *
 * <p>A DETERMINISTIC INTEGRATION test: the real reflex seam {@link Jagat#powerReflex} (the exact call
 * {@code VyomEngine.runInner} makes), the real {@link Jagat} refresh-on-demand path (with a deterministic battery
 * probe in place of {@code pmset}), the real {@link Dwar} gate fed by the real {@link Enrich#standard} jagat
 * enrichment, and a real file-backed {@link PlanCache} — every consumer of the power predicate, wired together.
 */
public class AuditR1PowerReflexTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** a deterministic battery probe that counts how often the refresh-on-demand path re-samples the hardware. */
    private static final AtomicInteger PROBES = new AtomicInteger();
    private static volatile String reading = "51%";

    private static void setUp(String cachedBattery, long cachedAgeMs) {
        Dwar.I.clearChannels();
        long at = System.currentTimeMillis() - cachedAgeMs;
        Jagat.I.injectForTest(new Jagat.Snapshot(at, "3:21 PM", "Wednesday", "afternoon", "", cachedBattery, Boolean.TRUE));
        Jagat.I.injectProbeForTest(() -> { PROBES.incrementAndGet(); return reading; });
        PROBES.set(0);
    }

    private static void tearDown() {
        Jagat.I.injectForTest(null);
        Jagat.I.injectProbeForTest(null);
        Dwar.I.clearChannels();
        reading = "51%";
    }

    /** the turn context exactly as AskTool builds it (triage tier, mood, Dhyaan salience). */
    private static Dwar.TurnContext turn(String q) {
        Vivek.Level lvl = Vivek.classify(q);
        Manas.Mood mood = Manas.read(q);
        return new Dwar.TurnContext(q, false, false, lvl, mood, Dhyaan.salience(q, mood, lvl));
    }

    /** was the jagat world line ADMITTED into the answer's context by the real gate on this turn? */
    private static boolean jagatAdmitted(String q) {
        Dwar.Admit a = Dwar.I.admit(turn(q), Enrich.standard(null, null, null, null, null, null),
                Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
        for (Dwar.Contribution c : a.contributions) if (c.faculty.equals("jagat")) return c.admitted;
        return false;
    }

    // ---- 1. the reported false positives: a non-power utterance must NEVER get a power answer ----
    public static void r1_non_power_utterances_never_get_a_power_answer() {
        setUp("51%", 1_000);
        try {
            String[] notPower = {
                "put it on account",                          // "on ac" ⊂ "on ac|count"
                "tell me about the charging bull",            // the Wall Street statue
                "where is the nearest charging station",      // an EV charger, not this machine
                "stop overcharging my customers",             // "charging" ⊂ "over|charging"
                "am i charging enough for my freelance work", // billing sense, first person
                "am i charging my clients enough",            // billing sense (old code: fired — no " work" to save it)
                "am i charging too much for this job",        // billing sense
                "is my phone charging",                       // another device — the Mac's pmset can't answer it
                "what's the battery life of the iphone 15",   // a spec lookup about another device
                "what's my battery health",                   // an attribute the reflex's datum doesn't carry
            };
            for (String q : notPower) {
                String a = Jagat.I.powerReflex(q);
                check("r1: \"" + q + "\" gets NO power-reflex answer (got: " + a + ")", a == null);
            }
            check("r1: none of those false positives forced a pmset re-sample on the hot path (probes=" + PROBES.get() + ")",
                    PROBES.get() == 0);
        } finally { tearDown(); }
    }

    // ---- 2. genuine power-state asks still get a FRESH, CORRECT, polarity-right answer ----
    public static void r1_genuine_power_state_asks_answer_fresh_and_correct() {
        setUp("51%", 1_000);
        try {
            reading = "47% (charging)";
            PROBES.set(0);
            check("r1: 'am i charging?' while charging → yes, fresh",
                    "Yes — you're plugged in and charging, battery at 47%.".equals(Jagat.I.powerReflex("am i charging?")));
            check("r1: the genuine ask forced exactly one fresh re-sample (refresh-on-demand, §B.1)", PROBES.get() == 1);

            reading = "51%";
            check("r1: 'am I charging?' on battery → no",
                    "No — you're on battery, at 51%.".equals(Jagat.I.powerReflex("am I charging?")));
            check("r1: 'is my laptop plugged in' on battery → no",
                    "No — you're on battery, at 51%.".equals(Jagat.I.powerReflex("is my laptop plugged in")));
            check("r1: 'hey vyom, am i charging right now?' → answered (fillers don't block the reflex)",
                    "No — you're on battery, at 51%.".equals(Jagat.I.powerReflex("hey vyom, am i charging right now?")));

            // polarity: the old builder answered every power ask as "am I charging?" — so "is it UNPLUGGED?" on battery
            // got "No — you're on battery", contradicting itself. The answer must match the question's polarity.
            String unplugged = Jagat.I.powerReflex("is my laptop unplugged?");
            check("r1: 'is my laptop unplugged?' on battery → YES (got: " + unplugged + ")",
                    "Yes — you're on battery, at 51%.".equals(unplugged));
            String onBat = Jagat.I.powerReflex("am i on battery?");
            check("r1: 'am i on battery?' on battery → YES (got: " + onBat + ")",
                    "Yes — you're on battery, at 51%.".equals(onBat));

            // a LEVEL ask is not a yes/no question: state the reading, don't prefix a non-sequitur "No —"
            String level = Jagat.I.powerReflex("what's my battery level");
            check("r1: 'what's my battery level' → a plain statement (got: " + level + ")",
                    "You're on battery, at 51%.".equals(level));
            String left = Jagat.I.powerReflex("how much battery do i have left");
            check("r1: 'how much battery do i have left' → a plain statement (got: " + left + ")",
                    "You're on battery, at 51%.".equals(left));

            check("r1: a conceptual 'how does charging work' still falls through (explanation, not a reading)",
                    Jagat.I.powerReflex("how does charging work") == null);
        } finally { tearDown(); }
    }

    // ---- 2b. routed THROUGH the gate: a self-bound but ambiguous power reading is OUT-VOTED, visibly ----
    public static void r1_reflex_is_routed_through_the_gate_and_can_be_out_voted() {
        setUp("51%", 1_000);
        try {
            // a genuine ask: the reflex bid (coverage 1.0) wins; the deliberate bid (0.0) is inhibited.
            Jagat.I.powerReflex("am i charging?");
            String won = Jagat.I.lastReflexTrace();
            check("r1: the reflex's decision is a real Dwar faculty-trace (both controllers bid): " + won,
                    won.contains("deliberate(") && won.contains("power-reflex("));
            check("r1: on 'am i charging?' the reflex is ADMITTED at the gate", won.contains("power-reflex(A,1.00"));

            // the precondition FIRES (a power variable bound to the self: "am I charging …"), but the reading explains
            // only a third of the utterance, so the deliberate controller out-bids it and the gate inhibits the reflex.
            PROBES.set(0);
            String a = Jagat.I.powerReflex("am i charging my clients enough");
            String lost = Jagat.I.lastReflexTrace();
            check("r1: 'am i charging my clients enough' → the reflex FIRED but was OUT-VOTED at the gate: " + lost,
                    a == null && lost.contains("power-reflex(S,") && lost.contains("deliberate(A,"));
            check("r1: an out-voted reflex costs no hardware probe (the gate's lazy relay)", PROBES.get() == 0);

            // a tie (the reading explains exactly half: "battery" vs "health") goes to deliberation — conflict → hold.
            check("r1: 'what's my battery health' is about MY power (the world line stays fresh + relevant) …",
                    Jagat.isPowerQuestion("what's my battery health"));
            check("r1: … but a tie at the gate holds for the planner (Part 06 'conflict → hold')",
                    Jagat.I.powerReflex("what's my battery health") == null
                    && Jagat.I.lastReflexTrace().contains("power-reflex(S,0.50)"));

            // a non-power utterance never even reaches the gate (default-closed precondition).
            Jagat.I.powerReflex("am i charging?");
            Jagat.I.powerReflex("put it on account");
            check("r1: 'put it on account' does not fire the precondition (no gate decision recorded for it)",
                    Jagat.I.lastReflexTrace().contains("power-reflex(A,"));   // still the previous genuine decision
        } finally { tearDown(); }
    }

    // ---- 3. freshness at the gate: a failed re-sample must never re-assert a stale reading as "now" ----
    public static void r1_failed_probe_never_reasserts_a_stale_reading_as_now() {
        setUp("51%", 5 * 60_000);          // the daemon's cached battery is 5 minutes old
        reading = "";                       // and the forced pmset re-sample fails
        try {
            String a = Jagat.I.powerReflex("am i charging?");
            check("r1: a 5-min-old cached battery is NOT asserted as current when the re-sample fails (got: " + a + ")",
                    a == null);
            check("r1: the reflex did try to refresh first (refresh-on-demand before withholding)", PROBES.get() >= 1);
            check("r1: the gate WITHHELD the stale reading (trace shows 'stale'): " + Jagat.I.lastReflexTrace(),
                    Jagat.I.lastReflexTrace().contains("power-reflex(stale,"));
        } finally { tearDown(); }
    }

    // ---- 4. the other consumers of the power predicate: no forced I/O, no ambient hijack, cache not blocked ----
    public static void r1_other_consumers_do_not_misfire_on_the_false_positives() {
        setUp("51%", 1_000);
        try {
            Jagat.I.gatedLine("put it on account");
            check("r1: the world line does not FORCE a pmset re-sample for 'put it on account' (probes=" + PROBES.get() + ")",
                    PROBES.get() == 0);
            check("r1: the jagat world line (battery 51%) is NOT admitted into the answer for 'put it on account'",
                    !jagatAdmitted("put it on account"));
            check("r1: … nor for 'tell me about the charging bull'", !jagatAdmitted("tell me about the charging bull"));
            check("r1: … but IS admitted on a genuine power ask (the gate still opens when it should)",
                    jagatAdmitted("am i charging?"));

            java.nio.file.Path f = java.nio.file.Files.createTempFile("r1-plancache", ".tsv");
            try {
                PlanCache pc = new PlanCache(f);
                List<Step> plan = List.of(new Step("web.search", java.util.Map.of("q", "charging bull statue")));
                pc.put("tell me about the charging bull", plan);
                check("r1: a stable concept question about the charging bull IS cacheable (not mistaken for live state)",
                        pc.get("tell me about the charging bull") != null);
                pc.put("am i charging?", plan);
                check("r1: a genuine live power ask is still NEVER replayed from cache (frozen-replay rule)",
                        pc.get("am i charging?") == null);
            } finally { java.nio.file.Files.deleteIfExists(f); }
        } catch (java.io.IOException e) {
            check("r1: temp plan-cache file (" + e + ")", false);
        } finally { tearDown(); }
    }
}
