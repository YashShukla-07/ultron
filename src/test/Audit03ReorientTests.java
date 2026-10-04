import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * BRAIN-AUDIT finding #3 (HIGH) — the surprise→reorient loop was OPEN. Sanchalan published a surprise to a Dwar channel
 * that nothing in production read, nothing ever called {@code Dwar.arbitrate(_, salientInterrupt=true)}, and so
 * {@code Dhyaan.Mode.REORIENT} was unreachable live: Phase 4 AC#2 / Phase 7 AC#3 were met only as printed text.
 *
 * <p>The research decides WHERE each reorient lives (§E.1):
 * <ul>
 *   <li><b>A surprise during a task reorients WITHIN task execution</b> — Part 19 §4 L51 "Relevant surprise during a
 *       task | VAN circuit-breaker reorients within external mode"; §11 L107 "allow a relevance-filtered
 *       circuit-breaker to reorient without a full mode switch"; Part 15 §11 L109 it "breaks the current focus only
 *       for salient-AND-relevant/unexpected events". Its EFFERENT: Part 07 §11 L158 "If the prediction fails mid-plan,
 *       correct or re-plan; don't keep executing blind" + Part 06 §11 "a PlanCache or Playbook entry must be
 *       re-validated when … prediction errors start rising". So the surprise arms the gate's circuit-breaker for the
 *       surprised tool and the next remembered plan that relies on it is RE-PLANNED, once.</li>
 *   <li><b>A salient external event while idle is the REORIENT mode</b> — Dhyaan's own contract ("a reminder came
 *       due"); Part 18 §11 L109 the default mode "yields immediately to a salient interrupt". So a due Kaal reminder
 *       drives the one arbiter, the background cycle yields, and the self-report says something came up.</li>
 *   <li><b>Transient, actively cleared</b> — Part 02 §11 L200 "A 'surprise' flag that is still set three turns later
 *       is a bug, not memory"; Part 19 transient switching (Dhyaan MIN_DWELL hysteresis).</li>
 * </ul>
 *
 * <p>A DETERMINISTIC MULTI-TURN INTEGRATION test, offline: the REAL tool loop (WorkflowEngine with a real Registry,
 * Gate, Journal and Sanchalan attached — the exact predict → run → compare/correct path) drives scripted tool outcomes
 * across turns; each turn's plan selection is VyomEngine's production decision ({@code trustedCachedPlan}) over a real
 * PlanCache; a real Kaal fires a due reminder into the real Dwar arbiter (injected clock); a real Manthan cycle is
 * interrupted by it; the real self-report assembler renders the mode. The "before" was reproduced against the unfixed
 * code (BRAIN-AUDIT.md resolution log): after the surprise the remembered plan was still replayed, no breaker existed,
 * and a due reminder left the mode INTERNAL.
 */
public class Audit03ReorientTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    private static final class Clk implements LongSupplier {
        long t = 2_000_000_000L;
        public long getAsLong() { return t; }
    }

    /** a SAFE tool whose next outcomes are scripted (true = ok). Safe ⇒ the real Gate approves it without a prompt. */
    private static final class Scripted implements Tool {
        final String name; final java.util.ArrayDeque<Boolean> next = new java.util.ArrayDeque<>();
        Scripted(String name) { this.name = name; }
        public String name() { return name; }
        public String description() { return "scripted test tool"; }
        public Risk risk() { return Risk.SAFE; }
        public List<String> argNames() { return List.of(); }
        public ToolResult run(Map<String, Object> args) {
            Boolean ok = next.isEmpty() ? Boolean.TRUE : next.poll();
            return ok ? ToolResult.ok(name + " done") : ToolResult.fail(name + " transient error");
        }
    }

    private static final String GOAL = "search the web for the weather";
    private static final List<Step> HABIT = List.of(new Step("web.search", Map.<String, Object>of()));

    /** one turn of the real engine: select the plan exactly as VyomEngine.choosePlan does for a remembered goal, then
     *  (if the habit was trusted) run it through the real WorkflowEngine with Sanchalan attached. Returns true when
     *  the remembered plan was TRUSTED (replayed), false when it was re-validated (re-planned). */
    private static boolean turn(WorkflowEngine eng, PlanCache pc, Path dir, int n, Boolean outcome, Scripted tool) throws Exception {
        List<Step> chosen = VyomEngine.trustedCachedPlan(pc.get(GOAL), Dwar.I);
        if (chosen == null) return false;                                  // re-plan (a fresh LLM plan would run here)
        if (outcome != null) tool.next.add(outcome);
        eng.run(chosen, new Journal(dir.resolve("journal"), "t" + n));
        return true;
    }

    // ---------------------------------------------------------------------------------------------------------
    // A. Mid-task surprise → the nested circuit-breaker → re-plan ONCE, then trust again; relevance-filtered; expiring.
    // ---------------------------------------------------------------------------------------------------------
    public static void a03_surprise_mid_task_revalidates_the_habit_once() throws Exception {
        Clk clk = new Clk();
        try {
            Dwar.I.setClock(clk);
            Dwar.I.resetMode();
            Path d = Files.createTempDirectory("vyom-a03-break");
            Registry reg = new Registry();
            Scripted web = new Scripted("web.search"), app = new Scripted("app.open");
            reg.register(web); reg.register(app);
            Gate gate = new Gate(new java.util.Scanner(""), d.resolve("allowed_tools.txt"));
            Playbook pb = new Playbook(d.resolve("pb.db"));
            Sanchalan s = new Sanchalan(null, pb, d.resolve("sanchalan"), new Bhaav(clk));
            WorkflowEngine eng = new WorkflowEngine(reg, gate);
            eng.setSanchalan(s);
            PlanCache pc = new PlanCache(d.resolve("plancache.txt"));
            pc.reinforce(GOAL, HABIT);                                         // a remembered plan (a habit)

            // turns 1-8: the habit keeps working, predictions are met → it is trusted every turn (no breaker).
            boolean allTrusted = true;
            for (int i = 1; i <= 8; i++) { clk.t += 30_000; allTrusted &= turn(eng, pc, d, i, true, web); }
            check("a03: 8 as-predicted turns — the remembered plan is trusted every turn, no breaker armed",
                  allTrusted && !Dwar.I.breakArmed("web.search") && Dwar.I.breakCount() == 0);

            // turn 9: the habit's tool FAILS where success was predicted → a genuine surprise through the real loop.
            clk.t += 30_000;
            turn(eng, pc, d, 9, false, web);
            Sanchalan.Error last = s.lastSurprise();
            check("a03: the failed step is a SURPRISE from the real tool loop (predicted success → failure)",
                  last != null && last.surprising && "web.search".equals(last.tool));
            check("a03: the surprise ARMS the circuit-breaker for the surprised tool (it has an efferent now)",
                  Dwar.I.breakArmed("web.search"));
            check("a03 BEFORE-condition: the unfixed path (planCache.get) would replay the habit that just failed",
                  pc.get(GOAL) != null);

            // turn 10: the next plan selection RE-VALIDATES the habit (re-plan, don't execute blind) — consumed once.
            clk.t += 30_000;
            boolean trusted10 = turn(eng, pc, d, 10, null, web);
            check("a03: the very next turn does NOT replay the habit — it re-plans (Part 07 §11 L158)", !trusted10);
            check("a03: the breaker fired exactly once and is consumed", Dwar.I.breakCount() == 1 && !Dwar.I.breakArmed("web.search"));

            // turn 11: consumed once → the habit is trusted again (no lingering flag, Part 02 §11 L200).
            clk.t += 30_000;
            boolean trusted11 = turn(eng, pc, d, 11, true, web);
            check("a03: the turn after that trusts the habit again (consumed once, not a lingering flag)", trusted11);

            // relevance filter: a surprise on an UNRELATED tool leaves this habit trusted (Part 15 §11 L109).
            for (int i = 0; i < 8; i++) { app.next.add(true); eng.run(List.of(new Step("app.open", Map.<String, Object>of())),
                                                                       new Journal(d.resolve("journal"), "a" + i)); }
            app.next.add(false);
            eng.run(List.of(new Step("app.open", Map.<String, Object>of())), new Journal(d.resolve("journal"), "a-fail"));
            check("a03: a surprise on app.open arms only app.open", Dwar.I.breakArmed("app.open") && !Dwar.I.breakArmed("web.search"));
            clk.t += 30_000;
            check("a03: relevance-filtered — the web.search habit is still trusted after an app.open surprise",
                  turn(eng, pc, d, 12, true, web));

            // expiry: an armed-but-never-consumed breaker is actively cleared past its horizon (no stale flag later).
            clk.t += Dwar.BREAK_HORIZON_MS + 1_000;
            check("a03: an unconsumed breaker is cleared after its horizon (not still set turns later)",
                  !Dwar.I.breakArmed("app.open")
                  && Dwar.I.consumeBreak(java.util.Set.of("app.open")) == null && Dwar.I.breakCount() == 1);
        } finally { restore(); }
    }

    // ---------------------------------------------------------------------------------------------------------
    // B. Idle salient event → the REORIENT mode, reachable live: a due Kaal reminder drives the arbiter; the self-report
    //    reflects it; the background cycle yields to it; it decays back to INTERNAL (transient); a live task holds.
    // ---------------------------------------------------------------------------------------------------------
    public static void a03_due_reminder_reorients_when_idle_and_decays() throws Exception {
        Clk clk = new Clk();
        try {
            Dwar.I.setClock(clk);
            Dwar.I.resetMode();
            Path d = Files.createTempDirectory("vyom-a03-kaal");
            Files.writeString(d.resolve("intents.txt"), "1000|500|0|stretch your legs\n");   // a reminder already due
            Kaal k = new Kaal(d.resolve("intents.txt"));
            check("a03: idle before the reminder — the default mode drives", Dwar.I.mode() == Dhyaan.Mode.INTERNAL);
            long switches = Dwar.I.switchCount();
            k.fireDue(5_000);
            check("a03: a due reminder while idle drives the arbiter to REORIENT (reachable live)",
                  Dwar.I.mode() == Dhyaan.Mode.REORIENT && Dwar.I.switchCount() == switches + 1);
            check("a03: the self-report reflects the reorient from the real mode",
                  Antahkarana.assembleReport(null, Dwar.I.mode(), null, null, 0, null).contains("Something just came up"));
            // transient: within the dwell the reorient holds; past it the next idle arbitration returns to INTERNAL.
            clk.t += 500;
            check("a03: within the hysteresis dwell the reorient holds", Dwar.I.arbitrate(false, false) == Dhyaan.Mode.REORIENT);
            clk.t += Dhyaan.MIN_DWELL_MS + 1;
            boolean back = Dwar.I.arbitrate(false, false) == Dhyaan.Mode.INTERNAL;
            clk.t += 60_000; Dwar.I.arbitrate(false, false);
            clk.t += 60_000; Dwar.I.arbitrate(false, false);
            check("a03: the reorient decays back to INTERNAL and stays there (no stuck reorient turns later)",
                  back && Dwar.I.mode() == Dhyaan.Mode.INTERNAL && Dwar.I.modeHealth().equals("ok"));

            // during a live turn the task holds: a reminder firing mid-turn does not yank the arbiter off TASK.
            Files.writeString(d.resolve("intents2.txt"), "1000|500|0|drink water\n");
            Kaal k2 = new Kaal(d.resolve("intents2.txt"));
            BackgroundGate.enterTurn();
            try {
                Dwar.I.arbitrate(true, false);
                k2.fireDue(5_000);
                check("a03: a reminder during a live turn leaves the task in control (TASK holds)", Dwar.I.mode() == Dhyaan.Mode.TASK);
            } finally { BackgroundGate.exitTurn(); }
        } finally { restore(); }
    }

    public static void a03_due_reminder_makes_the_background_cycle_yield() throws Exception {
        Clk clk = new Clk();
        try {
            Dwar.I.setClock(clk);
            Dwar.I.resetMode();
            Path d = Files.createTempDirectory("vyom-a03-yield");
            Smriti sm = new Smriti(d.resolve("smriti"));
            for (int i = 0; i < 3; i++) sm.remember("Yash asked about the weather #" + i, 0.6);
            Manthan m = new Manthan(null, null, null, new Playbook(d.resolve("pb.db")), null, null, null);
            m.setConsolidationOrgans(sm, new PlanCache(d.resolve("plancache.txt")), null, null);
            m.setClock(clk);
            m.setBhaav(new Bhaav(clk));
            Files.writeString(d.resolve("intents.txt"), "1000|500|0|call mom\n");
            Kaal k = new Kaal(d.resolve("intents.txt"));
            clk.t += Manthan.MIN_GAP_MS + 1_000;
            m.betweenStagesForTest = () -> k.fireDue(5_000);                 // the reminder comes due mid-cycle
            boolean ran = m.tick();
            m.betweenStagesForTest = null;
            String tr = String.join(" | ", m.lastCycleTrace());
            check("a03: the idle cycle started in the default mode", ran && tr.contains("cycle start"));
            check("a03: a reminder coming due mid-cycle makes the cycle yield (Part 18 §11 L109)",
                  tr.contains("ABORT after replay") && !tr.contains("cycle done") && Dwar.I.mode() == Dhyaan.Mode.REORIENT);
        } finally { restore(); }
    }

    private static void restore(Object... unused) {
        try { Dwar.I.setClock(System::currentTimeMillis); } catch (Exception ignored) {}
        try { Dwar.I.resetMode(); } catch (Exception ignored) {}
        while (BackgroundGate.busy()) BackgroundGate.exitTurn();
    }
}
