import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * BRAIN-AUDIT finding #2 (HIGH) — staged Manthan, and so every PAIRED DOWNSCALE, never ran offline, without a cloud
 * key, under a LOCAL brain pin, or under QUICK effort, while the reinforce loops (Playbook.reinforce on every tool
 * step via Sanchalan, PlanCache.reinforce on every success) kept running — the reinforce-only failure Phase 6 claims
 * to close. Plus the research row "higher ACh ⇒ deeper downscale" (direction inverted), and two Phase-7 loose ends
 * of the same daemon (it never engaged the arbiter's default mode, and ABSTRACT kept making blocking model calls
 * after the user came back). The Phase-6 tests called {@code runCycle()} directly, so the gate was never exercised.
 *
 * <p>A DETERMINISTIC MULTI-TURN INTEGRATION test. The REAL faculties wired together — Manthan + PlanCache + Playbook
 * + Sanchalan (→ Playbook.reinforce, → Bhaav) + Smriti + Knowledge + a real AiRouter (only its network probe and
 * cloud reply are pinned, so nothing touches the network) + BackgroundGate + Vivek effort + the Dwar arbiter — are
 * driven through the IDLE SCHEDULER path ({@code Manthan.tick()}, exactly the daemon loop body) on an injected clock,
 * 40 turn-then-idle sessions per failing condition. The "before" was reproduced against the unfixed code by the
 * same driver (BRAIN-AUDIT.md resolution log: 0/40 cycles, PlanCache score 40, Playbook 41 rows in every failing
 * condition); here each failing condition also asserts the LEGACY gate is closed, so the scenario stays the failing one.
 *
 * <p>Research (§E.1): Part 21 §11 L108 Manthan is "scheduled by idle + 'sleep pressure'", L119 "Consolidation runs
 * only offline (no live task, idle + sufficient sleep pressure) … and **always** pairs selective strengthening with
 * pruning", L115/L129 "If offline mode never runs … force a pass" / "Never scheduling offline mode at all → the
 * sleep-deprivation failure"; Part 22 §11 L109 "Every additive learning loop … **must** be paired with a normalising
 * counterpart"; ACh direction — Part 02 §8 L163 "High ACh means encode new input; low ACh means consolidate", §11 L208
 * "Don't run both at full strength at once", Part 21 L30/L72 consolidation is a low-ACh state; arbiter — Part 18 §11
 * L99 the default mode is where "Manthan consolidates", L109 "it yields immediately to a salient interrupt".
 */
public class Audit02ManthanTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    private static final int SESSIONS = 40;

    /** one shared synthetic clock for Manthan's scheduler, Bhaav decay and the Dwar arbiter. */
    private static final class Clk implements LongSupplier {
        long t = 1_000_000_000L;
        public long getAsLong() { return t; }
    }

    /** a REAL AiRouter; only online() and the cloud reply are pinned (deterministic, no network). */
    private static AiRouter router(Path dir, boolean online, boolean withCloud, AiRouter.Brain brain,
                                   int[] calls, Runnable[] onCall) throws Exception {
        Path bf = dir.resolve("brain.txt");
        AiRouter r = new AiRouter(bf) {
            @Override public boolean online() { return online; }
            @Override public String askClouds(String prompt, List<String> order) {
                calls[0]++;
                if (onCall != null && onCall[0] != null) { Runnable x = onCall[0]; onCall[0] = null; x.run(); }
                return "NONE";                                   // "already clean" → no rewrite (deterministic)
            }
        };
        if (withCloud) r.addCloud(CloudModel.groqOf("groq", "stub-model"));   // production registers clouds unconditionally
        r.setBrain(brain);
        return r;
    }

    private static Manthan manthan(AiRouter r, Playbook pb, Knowledge kb, Smriti sm, PlanCache pc, Bhaav b,
                                   Clk clk, int[] cycles) {
        Manthan m = new Manthan(null, null, r, pb, null, kb, null);   // memory null: Manthan is null-safe on it
        m.setConsolidationOrgans(sm, pc, null, null);
        m.setLog(s -> { if (s.endsWith("cycle start")) cycles[0]++; });
        m.setClock(clk);
        m.setBhaav(b);
        return m;
    }

    private static int winScore(PlanCache pc, String goal) {
        for (int s = 500; s >= 0; s--) if (pc.winners(s).containsKey(goal)) return s;
        return 0;
    }

    private static List<Step> plan(String tool) { return List.of(new Step(tool, Map.<String, Object>of("x", "1"))); }

    /** one live turn — the faculties a real turn drives: Buddhi.touch, the arbiter engages TASK (AskTool:179),
     *  Sanchalan steps → Playbook.reinforce, PlanCache.reinforce on success (VyomEngine:825), an episodic record. */
    private static void turn(int i, Manthan m, Sanchalan s, PlanCache pc, Smriti sm) {
        m.touch();
        try { Dwar.I.arbitrate(true, false); } catch (Exception ignored) {}
        BackgroundGate.enterTurn();
        try {
            for (String tool : new String[]{ "web.search", "probe." + i }) {          // a recurring skill + a one-off
                Sanchalan.Prediction p = s.predict(new Step(tool, Map.<String, Object>of("q", "x")), null);
                s.correct(s.compare(p, true, 0));
            }
            pc.reinforce("recurring task", plan("report"));
            sm.remember("Yash asked: recurring task #" + i, 0.6);
        } finally { BackgroundGate.exitTurn(); }
    }

    private static long gap(Object... unused) { return Manthan.MIN_GAP_MS + 1_000; }

    /** Run the turn+idle loop in one condition. Returns {cycles, cloudCalls, score, rows} and the last trace. */
    private static String scenario(String cond, boolean online, boolean withCloud, AiRouter.Brain brain,
                                   Vivek.Effort effort, boolean refinable, boolean expectCloudStage) throws Exception {
        Path d = Files.createTempDirectory("vyom-a02-" + cond);
        Clk clk = new Clk();
        Dwar.I.setClock(clk);
        int[] calls = {0}, cycles = {0};
        AiRouter r = router(d, online, withCloud, brain, calls, null);
        Bhaav b = new Bhaav(clk);
        Playbook pb = new Playbook(d.resolve("pb.db"));
        PlanCache pc = new PlanCache(d.resolve("plancache.txt"));
        Smriti sm = new Smriti(d.resolve("smriti"));
        Knowledge kb = new Knowledge(d.resolve("kb"));
        if (refinable) for (int i = 0; i < 6; i++) kb.add("geography", "Geography fact " + i + " about rivers and mountains of the world.");
        Sanchalan s = new Sanchalan(null, pb, d.resolve("sanchalan"), b);
        Manthan m = manthan(r, pb, kb, sm, pc, b, clk, cycles);
        Vivek.Effort saved = Vivek.effort();
        Vivek.setEffort(effort);
        // DETERMINISM: ABSTRACT's refine runs the OPTIONAL semantic de-duper (Manthan.semanticDedup → Vichar), which is
        // a no-op only when embeddings are unavailable. This scenario's fixture is six NEAR-PARAPHRASE facts, so when a
        // real embedder is reachable (Ollama + nomic-embed up) they fold onto one concept, the raw pool falls below
        // KNOW_MIN_REFINE, and later cycles trace "nothing-to-churn" — making the test's result depend on whether the
        // embed model happens to be running. Pin a DISTINCT (orthogonal) vector per fact so the accelerator can never
        // fold the fixture, regardless of Ollama state; this removes the environmental dependency without changing any
        // assertion (the raw pool persists exactly as the test assumes). Restored in the finally.
        java.util.function.Function<String, float[]> savedEmbedder = pinDistinctEmbedder();
        String lastTrace = "";
        boolean legacyGateClosed = true;
        try {
            for (int i = 0; i < SESSIONS; i++) {
                turn(i, m, s, pc, sm);
                clk.t += gap();                                    // idle past IDLE_MS and MIN_GAP_MS
                // the LEGACY (pre-fix) dueForPass = the model-stage gate AND "something worth churning" (the idle/gap
                // windows are satisfied here) — record whether it was ever open in this condition
                if (m.modelBlock() == null && m.worthAbstracting()) legacyGateClosed = false;
                m.tick();                                          // the daemon loop body
                if (!m.lastCycleTrace().isEmpty()) lastTrace = String.join(" | ", m.lastCycleTrace());
            }
        } finally { Vivek.setEffort(saved); Vichar.embedder = savedEmbedder; }
        int score = winScore(pc, "recurring task");
        int rows = pb.skillCount();
        String tag = "a02 [" + cond + "] ";
        if (!expectCloudStage)
            check(tag + "is a FAILING condition: the legacy cloud gate was closed every idle window", legacyGateClosed);
        check(tag + "the idle scheduler runs the local cycle every idle window (" + cycles[0] + "/" + SESSIONS + ")",
              cycles[0] == SESSIONS);
        check(tag + "PlanCache score PLATEAUS (" + score + " ≤ 6, not reinforce-only " + SESSIONS + ")", score > 0 && score <= 6);
        check(tag + "Playbook rows stay bounded (" + rows + " ≤ 10, not reinforce-only " + (SESSIONS + 1) + ")", rows <= 10);
        check(tag + "the proven plan survives the downscale", pc.get("recurring task") != null);
        check(tag + "REPLAY, DOWNSCALE and MAINTAIN all ran",
              lastTrace.contains("replay:") && lastTrace.contains("downscale:") && lastTrace.contains("maintain:")
              && lastTrace.contains("cycle done"));
        if (expectCloudStage) {
            check(tag + "control: the cloud ABSTRACT stage still runs when allowed",
                  calls[0] >= 1 && lastTrace.contains("abstract: consolidated"));
        } else {
            check(tag + "the model stage is SKIPPED with zero model calls",
                  calls[0] == 0 && lastTrace.contains("abstract: skipped"));
            check(tag + "PROSPECT (which can call a model) stays skipped too",
                  lastTrace.contains("prospect: skipped") || lastTrace.contains("prospect: no inner life"));
        }
        return lastTrace;
    }

    // ---------------------------------------------------------------------------------------------------------
    // A. The failing conditions, through the idle scheduler. Unfixed: 0/40 cycles, PlanCache score 40, 41 rows.
    // ---------------------------------------------------------------------------------------------------------
    public static void a02_offline_local_stages_still_run() throws Exception {
        try { scenario("OFFLINE",  false, true,  AiRouter.Brain.AUTO,  Vivek.Effort.AUTO,  false, false); }
        finally { restoreGlobals(); }
    }
    public static void a02_no_cloud_key_local_stages_still_run() throws Exception {
        try { scenario("NO-CLOUD", true,  false, AiRouter.Brain.AUTO,  Vivek.Effort.AUTO,  false, false); }
        finally { restoreGlobals(); }
    }
    public static void a02_local_pin_local_stages_still_run() throws Exception {
        try { scenario("LOCAL",    true,  true,  AiRouter.Brain.LOCAL, Vivek.Effort.AUTO,  false, false); }
        finally { restoreGlobals(); }
    }
    public static void a02_quick_effort_local_stages_still_run() throws Exception {
        try { scenario("QUICK",    true,  true,  AiRouter.Brain.AUTO,  Vivek.Effort.QUICK, false, false); }
        finally { restoreGlobals(); }
    }
    public static void a02_fresh_user_nothing_to_churn_local_stages_still_run() throws Exception {
        try { scenario("FRESH",    true,  true,  AiRouter.Brain.AUTO,  Vivek.Effort.AUTO,  false, false); }
        finally { restoreGlobals(); }
    }
    public static void a02_control_online_cloud_stage_unchanged() throws Exception {
        try { scenario("CONTROL",  true,  true,  AiRouter.Brain.AUTO,  Vivek.Effort.AUTO,  true,  true); }
        finally { restoreGlobals(); }
    }

    // ---------------------------------------------------------------------------------------------------------
    // A'. Sleep pressure: ONE renormalisation per waking period. Now that the cycle runs offline/LOCAL/QUICK, a long
    //     idle would otherwise re-run the downscale every MIN_GAP_MS and compound it (an overnight idle = hundreds of
    //     pulls). SHY: strength "rises in waking and is … downscaled in sleep" (Part 21 L10, ~18% per sleep L57).
    // ---------------------------------------------------------------------------------------------------------
    public static void a02_long_idle_renormalises_once_per_waking_period() throws Exception {
        try {
            Path d = Files.createTempDirectory("vyom-a02-night");
            Clk clk = new Clk();
            Dwar.I.setClock(clk);
            int[] calls = {0}, cycles = {0};
            AiRouter r = router(d, false, true, AiRouter.Brain.AUTO, calls, null);          // offline
            Bhaav b = new Bhaav(clk);
            Playbook pb = new Playbook(d.resolve("pb.db"));
            PlanCache pc = new PlanCache(d.resolve("plancache.txt"));
            Smriti sm = new Smriti(d.resolve("smriti"));
            Sanchalan s = new Sanchalan(null, pb, d.resolve("sanchalan"), b);
            Manthan m = manthan(r, pb, null, sm, pc, b, clk, cycles);
            for (int i = 0; i < 12; i++) turn(i, m, s, pc, sm);                                 // one waking session
            int before = winScore(pc, "recurring task");
            int renorm = 0;
            for (int night = 0; night < 100; night++) {                                         // ~2.5 h of idle
                clk.t += gap();
                m.tick();
                if (String.join(" | ", m.lastCycleTrace()).contains("factor=")) renorm++;
            }
            int after = winScore(pc, "recurring task");
            check("a02 night: 100 idle cycles after one waking session renormalise ONCE (not 100×)",
                  cycles[0] == 100 && renorm == 1);
            check("a02 night: the proven plan keeps its strength through the night (" + before + " → " + after + ")",
                  after > 0 && pc.get("recurring task") != null);
            turn(99, m, s, pc, sm);                                                             // he wakes and uses it
            clk.t += gap();
            m.tick();
            check("a02 night: the next waking period earns the next renormalisation",
                  String.join(" | ", m.lastCycleTrace()).contains("factor="));
        } finally { restoreGlobals(); }
    }

    // ---------------------------------------------------------------------------------------------------------
    // B. ACh direction, through the real coupling: a real Sanchalan surprise → Bhaav ACh ↑ (encoding) → the next
    //    idle cycle's DOWNSCALE is LIGHTER; once ACh settles (consolidation mode) the full base pass returns.
    //    Unfixed: high ACh gave factor 0.83 / pull 0.27 (deeper) — inverted vs Part 21 L30/L72, Part 02 L163/L208.
    // ---------------------------------------------------------------------------------------------------------
    public static void a02_ach_encode_mode_lightens_downscale_consolidate_mode_full() throws Exception {
        java.util.function.Function<String, float[]> savedEmbedder = pinDistinctEmbedder();
        try {
            Path d = Files.createTempDirectory("vyom-a02-ach");
            Clk clk = new Clk();
            Dwar.I.setClock(clk);
            int[] calls = {0}, cycles = {0};
            AiRouter r = router(d, true, true, AiRouter.Brain.AUTO, calls, null);
            Knowledge kb = new Knowledge(d.resolve("kb"));
            for (int i = 0; i < 6; i++) kb.add("geography", "Geography fact " + i + " about rivers and mountains of the world.");
            Playbook pb = new Playbook(d.resolve("pb.db"));
            PlanCache pc = new PlanCache(d.resolve("plancache.txt"));
            Smriti sm = new Smriti(d.resolve("smriti"));
            Bhaav b = new Bhaav(clk);
            Sanchalan s = new Sanchalan(null, pb, d.resolve("sanchalan"), b);
            Manthan m = manthan(r, pb, kb, sm, pc, b, clk, cycles);
            for (int i = 0; i < 8; i++) s.correct(s.compare(s.predict(new Step("web.search", Map.of()), null), true, 0));
            Sanchalan.Error e = s.compare(s.predict(new Step("web.search", Map.of()), null), false, 0);
            s.correct(e);
            pc.reinforce("some goal", plan("t"));
            double achAtSurprise = b.ach();
            m.touch();
            clk.t += gap();
            m.tick();
            String t1 = String.join(" | ", m.lastCycleTrace());
            m.touch();                                           // a new waking period (one renormalisation per wake)
            clk.t += 450_000;                                    // ten ACh half-lives: back to resting
            m.tick();
            String t2 = String.join(" | ", m.lastCycleTrace());
            double f1 = parse(t1, "factor="), p1 = parse(t1, "pull="), f2 = parse(t2, "factor="), p2 = parse(t2, "pull=");
            check("a02 ach: a real Sanchalan surprise raised ACh (encode mode)", e.surprising && achAtSurprise >= Bhaav.HIGH);
            check("a02 ach: raised ACh (still encoding) → a LIGHTER downscale (factor " + f1 + " > 0.90)", f1 > 0.90);
            check("a02 ach: raised ACh → a gentler pull (" + p1 + " < 0.20, ≥ 0.05)", p1 < 0.20 && p1 >= 0.05);
            check("a02 ach: resting ACh (consolidation mode) → the full base pass (0.90 / 0.20)",
                  Math.abs(f2 - 0.90) < 0.005 && Math.abs(p2 - 0.20) < 0.005);
        } finally { Vichar.embedder = savedEmbedder; restoreGlobals(); }
    }

    // ---------------------------------------------------------------------------------------------------------
    // C. The arbiter: under QUICK an idle tick engages the default mode (TASK → INTERNAL) — unfixed, the mode stayed
    //    TASK forever while idle — and a salient interrupt mid-cycle makes the cycle yield (Part 18 L109).
    // ---------------------------------------------------------------------------------------------------------
    public static void a02_idle_engages_default_mode_and_yields_to_salient_interrupt() throws Exception {
        Vivek.Effort saved = Vivek.effort();
        try {
            Path d = Files.createTempDirectory("vyom-a02-arb");
            Clk clk = new Clk();
            Dwar.I.setClock(clk);
            Dwar.I.resetMode();
            int[] calls = {0}, cycles = {0};
            AiRouter r = router(d, true, true, AiRouter.Brain.AUTO, calls, null);
            Playbook pb = new Playbook(d.resolve("pb.db"));
            PlanCache pc = new PlanCache(d.resolve("plancache.txt"));
            Smriti sm = new Smriti(d.resolve("smriti"));
            Bhaav b = new Bhaav(clk);
            Sanchalan s = new Sanchalan(null, pb, d.resolve("sanchalan"), b);
            Manthan m = manthan(r, pb, null, sm, pc, b, clk, cycles);
            Vivek.setEffort(Vivek.Effort.QUICK);
            turn(0, m, s, pc, sm);
            Dhyaan.Mode afterTurn = Dwar.I.mode();
            clk.t += gap();
            m.tick();
            Dhyaan.Mode afterIdle = Dwar.I.mode();
            check("a02 arbiter: under QUICK an idle tick engages the default mode (TASK → INTERNAL)",
                  afterTurn == Dhyaan.Mode.TASK && afterIdle == Dhyaan.Mode.INTERNAL);
            turn(1, m, s, pc, sm);
            clk.t += gap();
            m.betweenStagesForTest = () -> { try { Dwar.I.arbitrate(false, true); } catch (Exception ignored) {} };
            m.tick();
            m.betweenStagesForTest = null;
            String tr = String.join(" | ", m.lastCycleTrace());
            check("a02 arbiter: a salient interrupt mid-cycle makes the cycle yield before DOWNSCALE",
                  tr.contains("ABORT after replay") && !tr.contains("cycle done"));
        } finally { Vivek.setEffort(saved); restoreGlobals(); }
    }

    // ---------------------------------------------------------------------------------------------------------
    // D. Intra-stage yield: the user comes back DURING ABSTRACT's first blocking model call. Unfixed: ABSTRACT made
    //    its second call anyway (2 calls); fixed: it yields at the next call (1 call).
    // ---------------------------------------------------------------------------------------------------------
    public static void a02_abstract_yields_between_model_calls() throws Exception {
        Vivek.Effort saved = Vivek.effort();
        java.util.function.Function<String, float[]> savedEmbedder = pinDistinctEmbedder();
        try {
            Path d = Files.createTempDirectory("vyom-a02-yield");
            Clk clk = new Clk();
            Dwar.I.setClock(clk);
            int[] calls = {0}, cycles = {0};
            Runnable[] onCall = { null };
            AiRouter r = router(d, true, true, AiRouter.Brain.AUTO, calls, onCall);
            Playbook pb = new Playbook(d.resolve("pb.db"));
            PlanCache pc = new PlanCache(d.resolve("plancache.txt"));
            Smriti sm = new Smriti(d.resolve("smriti"));
            Knowledge kb = new Knowledge(d.resolve("kb"));
            for (int i = 0; i < 6; i++) kb.add("geography", "Geography fact " + i + " about rivers and mountains of the world.");
            for (int i = 0; i < 6; i++) kb.add("history", "History fact " + i + " about the empires of the ancient world.");
            Manthan m = manthan(r, pb, kb, sm, pc, new Bhaav(clk), clk, cycles);
            Vivek.setEffort(Vivek.Effort.AUTO);
            m.touch();
            clk.t += gap();
            onCall[0] = m::touch;                                // the user returns during the first model call
            m.tick();
            String tr = String.join(" | ", m.lastCycleTrace());
            check("a02 yield: ABSTRACT stops at the next model call once the user is back (1 call, unfixed made 2)",
                  calls[0] == 1);
            check("a02 yield: the cycle aborts before DOWNSCALE", tr.contains("ABORT after abstract") && !tr.contains("downscale:"));
        } finally { Vivek.setEffort(saved); Vichar.embedder = savedEmbedder; restoreGlobals(); }
    }

    // ---------------------------------------------------------------------------------------------------------
    // E. Knowledge soft cap: the trim drops OLD raw facts on the premise their gist was just merged (Part 21 L110),
    //    so it runs only after ABSTRACT; offline the field is left to Knowledge's hard ceiling, as before.
    // ---------------------------------------------------------------------------------------------------------
    public static void a02_knowledge_trim_only_after_abstract() throws Exception {
        Vivek.Effort saved = Vivek.effort();
        java.util.function.Function<String, float[]> savedEmbedder = pinDistinctEmbedder();
        try {
            for (boolean online : new boolean[]{ false, true }) {
                Path d = Files.createTempDirectory("vyom-a02-kcap");
                Clk clk = new Clk();
                Dwar.I.setClock(clk);
                int[] calls = {0}, cycles = {0};
                AiRouter r = router(d, online, true, AiRouter.Brain.AUTO, calls, null);
                Knowledge kb = new Knowledge(d.resolve("kb"));
                for (int i = 0; i < 450; i++) kb.add("science", "Science note " + i + ": an observation about particle " + (i * 7919 % 1000) + ".");
                Manthan m = manthan(r, null, kb, null, null, new Bhaav(clk), clk, cycles);
                Vivek.setEffort(Vivek.Effort.AUTO);
                m.touch(); clk.t += gap(); m.tick();
                int n = kb.snapshot("science").size();
                if (online) check("a02 kcap: online, after ABSTRACT merged the gist, the field is trimmed to the soft cap",
                                  n <= Knowledge.SOFT_CAP_PER_FIELD);
                else        check("a02 kcap: offline, no un-abstracted raw knowledge is trimmed (gist before trim)", n == 450);
            }
        } finally { Vivek.setEffort(saved); Vichar.embedder = savedEmbedder; restoreGlobals(); }
    }

    // ---- helpers (parameterised or private so TestRunner's 0-arg reflection never runs them as tests) ----
    /** DETERMINISM: ABSTRACT's refine runs the OPTIONAL semantic de-duper (Manthan.semanticDedup → Vichar), a no-op
     *  only when embeddings are unavailable. These scenarios use near-paraphrase fact fixtures, so a reachable embed
     *  model (Ollama + nomic-embed up) folds them onto one concept — exhausting the raw pool and making ABSTRACT
     *  trace/behaviour depend on whether that model happens to be running, and making each cycle a slow real embed.
     *  Pin a DISTINCT (orthogonal) vector per text so the accelerator can never fold a fixture and never calls Ollama,
     *  regardless of its state; no assertion changes (the raw pool persists exactly as each test assumes). Returns the
     *  previous embedder for the caller to restore in its finally. */
    private static java.util.function.Function<String, float[]> pinDistinctEmbedder() {
        java.util.function.Function<String, float[]> prev = Vichar.embedder;
        java.util.Map<String, float[]> vecs = new java.util.concurrent.ConcurrentHashMap<>();
        int[] axis = {0};
        Vichar.embedder = txt -> vecs.computeIfAbsent(txt, k -> { float[] v = new float[1024]; v[axis[0]++ % 1024] = 1f; return v; });
        return prev;
    }

    private static void restoreGlobals(Object... unused) {
        try { Dwar.I.setClock(System::currentTimeMillis); } catch (Exception ignored) {}
        try { Dwar.I.resetMode(); } catch (Exception ignored) {}
        while (BackgroundGate.busy()) BackgroundGate.exitTurn();
    }
    private static double parse(String trace, String key) {
        int i = trace.indexOf(key);
        if (i < 0) return -1;
        int j = i + key.length(), k = j;
        while (k < trace.length() && (Character.isDigit(trace.charAt(k)) || trace.charAt(k) == '.')) k++;
        try { return Double.parseDouble(trace.substring(j, k)); } catch (Exception e) { return -1; }
    }
}
