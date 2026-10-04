import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

/**
 * BRAIN-AUDIT finding #4 (HIGH, research) — NE was anchored to "Part 02 §3 NE = faster, shallower, tighter focus", a
 * phrase that appears nowhere in docs/brain-research/02-neurotransmitters-neuromodulators.md. On that basis NE trimmed
 * HARD turns to MEDIUM, RAISED the verification bar (Phase 8: "under arousal, skip verification"), raised Nirnay's
 * escalation bar and scripted a "crisp" tone — while the efferent the dossier actually prescribes was unimplemented.
 *
 * <p>What Part 02 really says (re-read for this fix, §E.1): §3 L86 NE "signals that the context has changed without
 * warning and the current model is wrong"; §3 L85 "High-tonic mode: distractible, scanning. Supports exploration"; §10
 * L184 "NE means 'the world changed, so throw out the model'"; §11 L201 "NE is the brain's cache-invalidation signal …
 * drop held beliefs and re-sample the world … aging data is one trigger for a refresh, and *surprise* should be
 * another"; §11 L224 "NE: surprise → invalidate cached percepts … This directly addresses the stale-Jagat problem";
 * §7 L154 PFC going offline under stress is a FAILURE mode; §11 L216 "Monotonic effects" is modelling mistake #5.
 * Part 03 §11 L159 "On any arousal transition … run an orienting/re-sampling step: refresh percepts before speaking";
 * §11 L165 a critical battery has "privileged … access to arousal" (so the battery source stays).
 *
 * <p>A DETERMINISTIC MULTI-TURN INTEGRATION test, offline: AskTool's production Phase-5 seam {@code neuromodulate}
 * (real Manas mood, real Vivek tier, real battery-pressure mapping) drives a real Bhaav on an injected clock; held
 * percepts live on the real Dwar gate with counting re-samplers; a surprise comes through the REAL tool loop
 * (WorkflowEngine + Sanchalan sharing that Bhaav); the downstream consumers are the real ones (modulateTier, the EVC
 * spend bar + worthSpending, Personality.voice). The "before" was reproduced against the unfixed code (BRAIN-AUDIT.md
 * resolution log): under a 5% battery a HARD turn was trimmed to MEDIUM, a careful turn's cross-check was skipped,
 * the voice turned "crisp", and the cached percept was served un-refreshed.
 */
public class Audit04NeTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    private static final class Clk implements LongSupplier {
        long t = 3_000_000_000L;
        public long getAsLong() { return t; }
    }

    private static final String Q_HARD = "compare raft and paxos for a small cluster in depth";
    private static final String CAREFUL = "analyse the trade-offs of this architecture in real depth and then justify it carefully";

    /** a held percept on the gate whose re-sampler counts how often the world is actually re-read. */
    private static AtomicInteger heldPercept(String channel, String value) {
        AtomicInteger samples = new AtomicInteger();
        Dwar.I.publish(channel, Fresh.now(value, "test-sensor", 1.0),
                () -> { samples.incrementAndGet(); return Fresh.now(value + " (re-read)", "test-sensor", 1.0); });
        return samples;
    }

    private static Vivek.Level turn(Bhaav b, Clk clk, String q, String battery) { return step(b, clk, 30_000, q, battery); }

    /** one AskTool Phase-5 turn after advancing the clock by {@code gap} ms (NE's half-life is 20 s, so the gap
     *  decides whether arousal is sustained or has decayed between turns). */
    private static Vivek.Level step(Bhaav b, Clk clk, long gap, String q, String battery) {
        clk.t += gap;
        Manas.Mood mood = Karna.blend(Manas.read(q), Karna.Tone.NEUTRAL);
        Vivek.Level gist = Vivek.effective(q, Vivek.Effort.AUTO);
        return AskTool.neuromodulate(b, mood, null, gist, gist, battery, false);
    }

    // ---------------------------------------------------------------------------------------------------------
    // A. NE's supported efferent: an arousal TRANSITION re-samples held percepts (once per rise), lazily.
    // ---------------------------------------------------------------------------------------------------------
    public static void a04_arousal_rise_resamples_held_percepts() {
        Clk clk = new Clk();
        try {
            Bhaav b = new Bhaav(clk);
            AtomicInteger samples = heldPercept("a04:percept", "front app = Safari");
            long inv0 = Dwar.I.invalidationCount();
            // three ordinary turns: NE stays neutral, the held percept is served within its horizon (no re-read).
            for (int i = 0; i < 3; i++) { turn(b, clk, Q_HARD, null); Dwar.I.read("a04:percept", 3_600_000L); }
            check("a04: ordinary turns — NE neutral, no invalidation, the held percept is served as-is",
                  !b.aroused() && Dwar.I.invalidationCount() == inv0 && samples.get() == 0);
            // a critically low battery (Part 03 §11 L165 alarm class) — NE rises into the aroused band.
            Vivek.Level tier = turn(b, clk, Q_HARD, "5%");
            Fresh<String> afterRise = Dwar.I.read("a04:percept", 3_600_000L);
            check("a04: the arousal RISE invalidates held percepts — the next read re-samples the world (Part 02 §11 L201)",
                  b.aroused() && Dwar.I.invalidationCount() == inv0 + 1 && samples.get() == 1
                  && "resampled(NE)".equals(Dwar.I.disposition("a04:percept")) && afterRise.value().endsWith("(re-read)"));
            check("a04: lazy — re-sampled once on read, then served fresh (no per-read I/O)",
                  Dwar.I.read("a04:percept", 3_600_000L).present() && samples.get() == 1);
            // still aroused a moment later (2 s ≪ NE's 20 s half-life): no new rising edge → no repeated invalidation
            // (signals are "actively cleared", §11 L200 — a surge fires once, it is not re-latched every turn).
            step(b, clk, 2_000, Q_HARD, "5%");
            Dwar.I.read("a04:percept", 3_600_000L);
            check("a04: sustained arousal does not re-invalidate every turn (rising edge only)",
                  b.aroused() && Dwar.I.invalidationCount() == inv0 + 1 && samples.get() == 1);
            // NE decays (phasic, 20 s half-life); a later rise re-samples again.
            step(b, clk, 300_000, Q_HARD, null);
            check("a04: NE decays back out of the aroused band", !b.aroused());
            step(b, clk, 30_000, Q_HARD, "5%");
            Dwar.I.read("a04:percept", 3_600_000L);
            check("a04: the next arousal transition re-samples again", Dwar.I.invalidationCount() == inv0 + 2 && samples.get() == 2);
            // a held percept with NO re-sampler is dropped at the gate on an NE surge ("drop held beliefs").
            Dwar.I.publish("a04:unsampled", Fresh.now("stale guess", "test-sensor", 1.0));
            step(b, clk, 300_000, Q_HARD, null);
            step(b, clk, 30_000, Q_HARD, "5%");
            check("a04: a percept that cannot be re-sampled is withheld at the gate after an NE surge",
                  !Dwar.I.read("a04:unsampled", 3_600_000L).present()
                  && "withheld@gate(NE)".equals(Dwar.I.disposition("a04:unsampled")));
            check("a04 sanity: the tier the turn carried was not trimmed", tier == Vivek.Level.HARD);
        } finally { Bhaav.I.reset(); }
    }

    // ---------------------------------------------------------------------------------------------------------
    // B. The unsupported efferents are gone, through the real consumers, under the SAME aroused state.
    // ---------------------------------------------------------------------------------------------------------
    public static void a04_arousal_no_longer_goes_shallow_or_skips_verification() {
        Clk clk = new Clk();
        Bhaav b = new Bhaav(clk);
        turn(b, clk, Q_HARD, null);
        Vivek.Level tier = turn(b, clk, Q_HARD, "5%");                     // aroused by a critical battery
        check("a04 pre: a 5% battery turn is genuinely aroused (NE ≥ HIGH)", b.aroused() && b.ne() >= Bhaav.HIGH);
        // legacy reproduction — the withdrawn mappings, evaluated on this exact state, WOULD have fired:
        boolean legacyTrim = b.aroused() && b.ne() >= b.sht();
        double legacyBar = Math.min(0.25, Dhyaan.SPEND_THRESHOLD * Bhaav.gain(b.ach(), -0.5) * Bhaav.gain(b.ne(), 0.4));
        check("a04 BEFORE-condition: under the withdrawn mapping this turn was trimmed AND its verification bar raised by NE",
              legacyTrim && legacyBar > Dhyaan.SPEND_THRESHOLD * Bhaav.gain(b.ach(), -0.5));
        // the real consumers now:
        check("a04: a HARD turn stays HARD under arousal (no 'shallower' efferent)", tier == Vivek.Level.HARD
              && AskTool.modulateTier(Vivek.Level.HARD, b) == Vivek.Level.HARD);
        // NE-only (ACh neutral): the spend bar is byte-identical to the resting bar — arousal does not move it.
        Bhaav neOnly = new Bhaav(clk); neOnly.set(Bhaav.Signal.battery(1.0));
        check("a04: NE arousal alone leaves the EVC spend bar == SPEND_THRESHOLD (no 'skip verification')",
              neOnly.aroused() && Dhyaan.spendThresholdFor(neOnly) == Dhyaan.SPEND_THRESHOLD);
        double stakes = Dhyaan.salience(CAREFUL, Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        double conf = Ahamkara.score("A long confident analysis.", true);
        check("a04: the careful turn's cross-check RUNS under arousal (verification is never skipped for arousal)",
              Dhyaan.worthSpending(stakes, conf, Dhyaan.spendThresholdFor(neOnly)));
        String prompt = Personality.voice(Q_HARD, "TASK", b);
        check("a04: the voice gets no 'crisp / energy is high' directive from NE",
              !prompt.contains("crisp") && !prompt.contains("Energy is high"));
        check("a04: the reversible dial ships OFF (VYOM_SPEND_NE_SPAN default 0.0)", Dhyaan.SPEND_NE_SPAN == 0.0);
    }

    // ---------------------------------------------------------------------------------------------------------
    // C. A surprise through the REAL tool loop re-samples held percepts ("surprise should be another trigger").
    // ---------------------------------------------------------------------------------------------------------
    public static void a04_surprise_in_the_tool_loop_resamples_held_percepts() throws Exception {
        Clk clk = new Clk();
        try {
            Dwar.I.setClock(clk);
            Path d = Files.createTempDirectory("vyom-a04-loop");
            Registry reg = new Registry();
            final java.util.ArrayDeque<Boolean> next = new java.util.ArrayDeque<>();
            reg.register(new Tool() {
                public String name() { return "web.search"; }
                public String description() { return "scripted"; }
                public Risk risk() { return Risk.SAFE; }
                public List<String> argNames() { return List.of(); }
                public ToolResult run(Map<String, Object> a) {
                    Boolean ok = next.isEmpty() ? Boolean.TRUE : next.poll();
                    return ok ? ToolResult.ok("ok") : ToolResult.fail("transient");
                }
            });
            Bhaav b = new Bhaav(clk);
            Sanchalan s = new Sanchalan(null, new Playbook(d.resolve("pb.db")), d.resolve("sanchalan"), b);
            WorkflowEngine eng = new WorkflowEngine(reg, new Gate(new java.util.Scanner(""), d.resolve("allow.txt")));
            eng.setSanchalan(s);
            List<Step> plan = List.of(new Step("web.search", Map.<String, Object>of()));
            for (int i = 0; i < 8; i++) { next.add(true); eng.run(plan, new Journal(d.resolve("j"), "ok" + i)); }
            AtomicInteger samples = heldPercept("a04:loop-percept", "network = online");
            long inv0 = Dwar.I.invalidationCount();
            next.add(false);
            eng.run(plan, new Journal(d.resolve("j"), "fail"));                // predicted success → failure
            Dwar.I.read("a04:loop-percept", 3_600_000L);
            check("a04: a surprise in the real tool loop invalidates held percepts → the next read re-samples",
                  s.lastSurprise() != null && s.lastSurprise().surprising
                  && Dwar.I.invalidationCount() > inv0 && samples.get() == 1);
        } finally { Dwar.I.setClock(System::currentTimeMillis); Dwar.I.resetMode(); }
    }
}
