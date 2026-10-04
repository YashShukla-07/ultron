import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * BRAIN-AUDIT finding #1 (HIGH) — the 5-HT "calm" pump. A DETERMINISTIC MULTI-TURN INTEGRATION test.
 *
 * <p>The bug: AskTool fed {@code Signal.turn(urgency=0, momentum=(m+1)/2, …)}, so NEUTRAL Prerna momentum (0) became
 * a half-strength "calm" drive every turn: 5-HT 0.670 ≥ HIGH after ONE turn, every MEDIUM turn promoted to HARD
 * (paramBodh) and Personality.voice appended a "warmer" directive — even when answers were not landing, and even
 * under QUICK. The Phase-5 tests never saw it because they read a never-touched Bhaav.
 *
 * <p>Research (docs/brain-research/02-neurotransmitters-neuromodulators.md): 5-HT "<b>increases patience</b>" (§3
 * L73); tonic firing "shifts over <b>minutes</b> between reward and punishment contexts" (§3 L75); both raphe
 * streams "are excited by reward but respond <i>oppositely</i> to punishment" (§1 L34) → only a GENUINE positive
 * reward context raises 5-HT. "Serotonin = happiness" is modelling mistake #2 (§11 L213) → no warm-tone efferent.
 *
 * <p>Wiring (all REAL, all offline, one injected clock, turns 30 s apart, no Bhaav.I / no wall-clock state):
 * VyomEngine's Prerna step ({@code record} + {@code feedback(Manas.read)}, VyomEngine.java:618-620) → AskTool's
 * Phase-5 seam {@link AskTool#neuromodulate} (Vivek.effective tier, Manas mood, Bhaav.rewardContext, battery) →
 * {@link AskTool#modulateTier} → {@link Personality#voice(String, String, Bhaav)} (the real prompt assembly).
 */
public class Audit01SerotoninTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    private static final class Clk implements java.util.function.LongSupplier {
        long t = 1_000_000L;
        public long getAsLong() { return t; }
    }
    private static final long GAP_MS = 30_000;   // an ordinary conversational cadence
    private static final String Q_MED  = "why does the moon cause ocean tides";               // keyword → MEDIUM
    private static final String Q_HARD = "compare raft and paxos for a small cluster in depth"; // keyword → HARD
    private static final String WARM = "room to breathe";                                       // the removed directive

    private record Turn(double momentum, double sht, boolean calm, Vivek.Level tier, String prompt) {
        boolean warm() { return prompt.contains(WARM); }
    }

    /** one live turn. Every helper takes parameters so TestRunner (which invokes static no-arg methods) skips it. */
    private static Turn turn(Clk clk, Bhaav b, Prerna p, String prevGoal, Ahamkara.Confidence prevConf, double prevSal,
                             String goal, Vivek.Effort effort, String battery) {
        clk.t += GAP_MS;
        if (prevGoal != null && prevConf != null) p.record(prevGoal, prevConf, prevSal);     // VyomEngine.java:619
        p.feedback(Manas.read(goal));                                                         // VyomEngine.java:620
        Manas.Mood mood = Karna.blend(Manas.read(goal), Karna.Tone.NEUTRAL);                  // AskTool.java:103 (no voice)
        Vivek.Level gist = Vivek.effective(goal, effort);                                     // AskTool.java:111
        Vivek.Level tier = AskTool.neuromodulate(b, mood, p, gist, gist, battery, false);     // AskTool Phase-5 block
        return new Turn(p.momentum(), b.sht(), b.calm(), tier, Personality.voice(goal, "TASK", b));
    }

    /** n ordinary turns (plain questions, no thanks/frustration), each answer graded {@code conf} at {@code sal}. */
    private static List<Turn> session(Clk clk, Bhaav b, Prerna p, String goal, Vivek.Effort effort,
                                      Ahamkara.Confidence conf, double sal, int n) {
        List<Turn> out = new ArrayList<>();
        String prev = null;
        for (int i = 0; i < n; i++) { out.add(turn(clk, b, p, prev, conf, sal, goal, effort, null)); prev = goal; }
        return out;
    }

    private static Prerna prerna(String tag) {
        try { return new Prerna(Files.createTempDirectory("vyom-a01-" + tag)); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private static boolean anyCalm(List<Turn> ts) { for (Turn t : ts) if (t.calm) return true; return false; }
    private static boolean anyWarm(List<Turn> ts) { for (Turn t : ts) if (t.warm()) return true; return false; }
    private static boolean allTier(List<Turn> ts, Vivek.Level l) { for (Turn t : ts) if (t.tier != l) return false; return true; }
    private static int firstCalm(List<Turn> ts) { for (int i = 0; i < ts.size(); i++) if (ts.get(i).calm) return i + 1; return -1; }

    // ---------------------------------------------------------------------------------------------------------
    // 0. Harness sensitivity — the SAME multi-turn loop, fed the LEGACY observation (m+1)/2 that HEAD used,
    //    reproduces the pump. This keeps the BEFORE condition executable forever: if the source mapping ever
    //    regresses to "neutral = half-calm", the AFTER checks below fail exactly like this control does.
    // ---------------------------------------------------------------------------------------------------------
    public static void a01_harness_reproduces_the_legacy_pump() {
        check("a01 pre: offline Vivek reads the probe question MEDIUM and Manas NEUTRAL",
              Vivek.effective(Q_MED, Vivek.Effort.AUTO) == Vivek.Level.MEDIUM && Manas.read(Q_MED) == Manas.Mood.NEUTRAL);
        Clk clk = new Clk(); Bhaav b = new Bhaav(clk); Prerna p = prerna("legacy");
        List<Turn> ts = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            clk.t += GAP_MS;
            b.set(Bhaav.Signal.turn(0.0, (p.momentum() + 1.0) / 2.0, 0.0));                  // HEAD AskTool.java:148
            ts.add(new Turn(p.momentum(), b.sht(), b.calm(), AskTool.modulateTier(Vivek.Level.MEDIUM, b), ""));
        }
        check("a01 BEFORE (legacy mapping): neutral momentum → 5-HT calm on turn 1 and MEDIUM→HARD",
              firstCalm(ts) == 1 && ts.get(0).tier == Vivek.Level.HARD && ts.get(0).sht >= Bhaav.HIGH);
    }

    // ---------------------------------------------------------------------------------------------------------
    // 1. FAILING CONDITION: offline, AUTO, ordinary turns 30 s apart at NEUTRAL momentum → no pump.
    // ---------------------------------------------------------------------------------------------------------
    public static void a01_neutral_momentum_twelve_turns_stay_medium_no_tone() {
        Clk clk = new Clk(); Bhaav b = new Bhaav(clk); Prerna p = prerna("neutral");
        List<Turn> ts = session(clk, b, p, Q_MED, Vivek.Effort.AUTO, Ahamkara.Confidence.MEDIUM, 0.2, 12);
        check("a01: 12 neutral turns — 5-HT never reaches calm", !anyCalm(ts));
        check("a01: 12 neutral turns — 5-HT stays exactly NEUTRAL (absence of urgency is not evidence)",
              Math.abs(ts.get(11).sht - Bhaav.NEUTRAL) < 1e-9);
        check("a01: 12 neutral turns — every MEDIUM turn stays MEDIUM (no paramBodh promotion)", allTier(ts, Vivek.Level.MEDIUM));
        check("a01: 12 neutral turns — the real prompt carries NO 5-HT tone directive", !anyWarm(ts));
        check("a01: 12 neutral turns — the prompt is byte-identical to a never-touched Bhaav's",
              ts.get(11).prompt.equals(Personality.voice(Q_MED, "TASK", new Bhaav(new Clk()))));
    }

    // 2. FAILING CONDITION: slightly negative / not-landing momentum (HEAD: calm by turn 2-3).
    public static void a01_negative_momentum_is_not_calm() {
        Clk clk = new Clk(); Bhaav b = new Bhaav(clk); Prerna p = prerna("neg");
        p.reward(-0.10);
        List<Turn> slight = session(clk, b, p, Q_MED, Vivek.Effort.AUTO, Ahamkara.Confidence.MEDIUM, 0.2, 12);
        check("a01: momentum −0.10 over 12 turns — never calm, stays MEDIUM, no tone",
              !anyCalm(slight) && allTier(slight, Vivek.Level.MEDIUM) && !anyWarm(slight));
        Clk clk2 = new Clk(); Bhaav b2 = new Bhaav(clk2); Prerna p2 = prerna("notlanding");
        p2.feedback(Manas.Mood.FRUSTRATED); p2.feedback(Manas.Mood.FRUSTRATED);           // ≈ −0.46 "not landing"
        List<Turn> bad = session(clk2, b2, p2, Q_MED, Vivek.Effort.AUTO, Ahamkara.Confidence.MEDIUM, 0.2, 12);
        check("a01: a not-landing context (≈−0.46) is never read as calm",
              p2.momentum() < -0.4 && !anyCalm(bad) && allTier(bad, Vivek.Level.MEDIUM) && !anyWarm(bad));
    }

    // 3. FAILING CONDITION: QUICK effort (HEAD kept SIMPLE but still appended the warm directive).
    public static void a01_quick_effort_no_tone_leak() {
        Clk clk = new Clk(); Bhaav b = new Bhaav(clk); Prerna p = prerna("quick");
        List<Turn> ts = session(clk, b, p, Q_MED, Vivek.Effort.QUICK, Ahamkara.Confidence.MEDIUM, 0.2, 6);
        check("a01: QUICK — SIMPLE every turn, never calm, no tone directive",
              allTier(ts, Vivek.Level.SIMPLE) && !anyCalm(ts) && !anyWarm(ts));
    }

    // 4. An ordinary CONFIDENT run (HIGH answers at ordinary salience 0.2) climbs only to m≈0.47 < band → not calm.
    public static void a01_ordinary_confident_run_is_not_a_reward_context() {
        Clk clk = new Clk(); Bhaav b = new Bhaav(clk); Prerna p = prerna("confident");
        List<Turn> ts = session(clk, b, p, Q_MED, Vivek.Effort.AUTO, Ahamkara.Confidence.HIGH, 0.2, 20);
        check("a01: 20 confident ordinary turns — momentum stays inside the band and 5-HT is never calm",
              ts.get(19).momentum < Bhaav.SHT_REWARD_BAND && !anyCalm(ts) && allTier(ts, Vivek.Level.MEDIUM));
    }

    // 5. Cross-coupling: a pumped 5-HT used to MASK NE (modulateTier/toneDirective need ne >= sht). After 12 neutral
    //    turns, a 5%-battery turn must find 5-HT neutral so the NE consumer — whatever finding #4 makes of it — is
    //    not overridden by a phantom calm.
    public static void a01_neutral_sht_does_not_mask_ne() {
        Clk clk = new Clk(); Bhaav b = new Bhaav(clk); Prerna p = prerna("mask");
        session(clk, b, p, Q_MED, Vivek.Effort.AUTO, Ahamkara.Confidence.MEDIUM, 0.2, 12);
        Turn lowBat = turn(clk, b, p, Q_MED, Ahamkara.Confidence.MEDIUM, 0.2, Q_HARD, Vivek.Effort.AUTO, "5%");
        check("a01: after 12 neutral turns a low-battery turn sees 5-HT not calm and NE ≥ 5-HT",
              !lowBat.calm && b.ne() >= b.sht() && !lowBat.warm());
    }

    // ---------------------------------------------------------------------------------------------------------
    // 6. POSITIVE CONTROL — the feature is not killed: GENUINE sustained evidence (Yash thanks Vyom twice → real
    //    Manas GRATEFUL → Prerna +0.40 each) still raises 5-HT to calm and lifts MEDIUM→HARD (patience → deeper
    //    deliberation, Part 02 §3 L73) — but adds no warm tone. When the context ENDS, 5-HT decays out of calm
    //    within minutes (actively cleared, Part 02 §11 L200).
    // ---------------------------------------------------------------------------------------------------------
    public static void a01_genuine_reward_context_still_raises_sht_then_clears() {
        Clk clk = new Clk(); Bhaav b = new Bhaav(clk); Prerna p = prerna("reward");
        String prev = null;
        List<Turn> ts = new ArrayList<>();
        for (String msg : new String[]{ "thanks, that was perfect", "thank you so much, really appreciate it",
                                        Q_MED, Q_MED, Q_MED, Q_MED }) {
            Turn t = turn(clk, b, p, prev, Ahamkara.Confidence.HIGH, 0.5, msg, Vivek.Effort.AUTO, null);
            if (msg.equals(Q_MED)) ts.add(t);
            prev = msg;
        }
        check("a01 CONTROL: two genuine thank-yous put momentum clearly above the band", ts.get(0).momentum > Bhaav.SHT_REWARD_BAND + 0.1);
        check("a01 CONTROL: a sustained genuine reward context still makes 5-HT calm within 3 turns",
              firstCalm(ts) > 0 && firstCalm(ts) <= 3);
        check("a01 CONTROL: calm still lifts MEDIUM→HARD (patience → deeper deliberation)",
              ts.get(ts.size() - 1).tier == Vivek.Level.HARD);
        check("a01 CONTROL: even when calm, 5-HT adds NO warm tone (Part 02 §11 mistake #2)", !anyWarm(ts));
        // the reward context ends: two frustrations drop momentum below the band → no more 5-HT drive
        p.feedback(Manas.Mood.FRUSTRATED); p.feedback(Manas.Mood.FRUSTRATED);
        List<Turn> after = session(clk, b, p, Q_MED, Vivek.Effort.AUTO, Ahamkara.Confidence.MEDIUM, 0.2, 24);   // 12 min
        check("a01 CONTROL: once the context ends, 5-HT decays out of calm and MEDIUM stays MEDIUM",
              after.get(0).momentum <= Bhaav.SHT_REWARD_BAND && !after.get(23).calm && after.get(23).tier == Vivek.Level.MEDIUM);
    }

    // 7. The source mapping itself (pure): zero at/below the band, monotone above, bounded, NaN-safe.
    public static void a01_reward_context_mapping() {
        check("a01: rewardContext(0) == 0 (neutral momentum is no evidence)", Bhaav.rewardContext(0.0) == 0.0);
        check("a01: rewardContext(negative) == 0 (punishment has no single 5-HT direction, Part 02 §1 L34)",
              Bhaav.rewardContext(-0.5) == 0.0 && Bhaav.rewardContext(-1.0) == 0.0);
        check("a01: rewardContext(band) == 0 and rises above it", Bhaav.rewardContext(Bhaav.SHT_REWARD_BAND) == 0.0
              && Bhaav.rewardContext(0.75) > 0.0 && Bhaav.rewardContext(0.9) > Bhaav.rewardContext(0.75));
        check("a01: rewardContext is bounded [0,1] and NaN-safe",
              Bhaav.rewardContext(1.0) == 1.0 && Bhaav.rewardContext(5.0) == 1.0 && Bhaav.rewardContext(Double.NaN) == 0.0);
    }
}
