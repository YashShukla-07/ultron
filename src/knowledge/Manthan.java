import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/**
 * Manthan (मंथन - "the churning", as in Samudra Manthan, the churning of the ocean to draw out the nectar)
 * - Vyom's background self-consolidation agent. While the user is idle, it reflects over long-term Memory
 * and distils it: merging duplicate/near-duplicate facts, dropping stale or contradicted ones, keeping only
 * what is durable. This is the "learns by itself while you sleep" organ - the counterpart to Prahari (health)
 * and Netra (vision). See docs/JARVIS-ROADMAP.md.
 *
 * Follows Prahari's daemon contract for SCHEDULING: a low-priority daemon thread on a slow interval, safe
 * defaults, never blocks a turn. The sleep CYCLE is scheduled by idle + sleep pressure only (the user has been
 * idle a while and enough time has passed since the last cycle - Part 21 §11), so its MODEL-FREE stages
 * (REPLAY, DOWNSCALE, MAINTAIN) run offline, without a cloud, under a LOCAL pin and under QUICK effort too. The
 * stages that CALL A MODEL (ABSTRACT, PROSPECT) keep today's gate: online with a cloud, not LOCAL/QUICK/busy, quota
 * not scarce, and (ABSTRACT) enough to be worth churning - otherwise they are traced as skipped, a no-op. The
 * rewrite itself is the model's call (full autonomy) - the
 * only guardrails are a memory.bak written before each write (in {@link Memory#replaceAll}) and skipping the
 * write entirely if the model returns nothing usable (never overwrite good memory with garbage).
 */
public class Manthan {

    // ---- tuning (deterministic scheduling; the pass itself is a single cheap cloud call). Phase 8 (BRAIN-ROADMAP
    //      §D Phase 8 — "hungrier to learn"): env-configurable + the idle/gap turned down so Vyom consolidates
    //      sooner and more often, so what Gyan gathers is churned into refined knowledge faster (learning
    //      compounds over use; the Phase-6 store plateau still holds — DOWNSCALE is unchanged). Reversible (the
    //      OLD value is each default); the live consolidation is a deferred Mac check (no cloud/network here). ----
    private static final long CHECK_INTERVAL_MS = Env.l("VYOM_MANTHAN_CHECK_MS", 30_000);   // how often the daemon wakes to consider a pass
    static final long IDLE_MS                   = Env.l("VYOM_MANTHAN_IDLE_MS", 30_000);    // Phase 8: was 45_000 (consolidate sooner)
    static final long MIN_GAP_MS                = Env.l("VYOM_MANTHAN_MIN_GAP_MS", 90_000L);// Phase 8: was 120_000 (churn more often)
    private static final int  MIN_FACTS         = Env.i("VYOM_MANTHAN_MIN_FACTS", 5);       // nothing to churn below this

    private final Memory memory;
    private final Habits habits;
    private final AiRouter router;
    private final Playbook playbook;   // where resolved-debate insights land (may be null)
    private final Bodh bodh;     // source of resolved-debate insights (may be null)
    private final Knowledge knowledge; // Gyan's raw per-field pool, which Manthan churns into refined knowledge (may be null)
    private final Atma atma;           // his soul - matured over time with TRUE reflections on how he's grown (may be null)

    private static final int KNOW_MIN_REFINE = 6;   // don't churn a field until it has a few raw facts
    // Batched refinement: a field can hold up to Knowledge.MAX_PER_FIELD (5000) raw facts, so churning a whole
    // field in ONE prompt would blow the model's context. Instead we split each field into digestible BATCHES
    // and refine them - now CONCURRENTLY (bounded), which is safe because CloudModel rotates through many keys
    // on a 429. One idle pass churns EVERY refinable field, not just one, so the growing pool stays refined.
    private static final int REFINE_BATCH       = 50;   // raw facts per model call - a digestible prompt
    private static final int REFINE_CONCURRENCY = 32;   // God-Tier: massive parallel refine calls per pass
    private static final List<String> REFINE_ORDER = List.of("mistral-small", "gemini", "groq");
    private static final int REFLECT_DELTA = 15;    // only mature the soul after this much genuine new knowledge
    private int lastReflectSize = 0;                // knowledge size at his last self-reflection

    // ---- Phase 6: staged sleep cycle (BRAIN-ROADMAP §C.4) + paired downscaling organs (optional; null ⇒ that
    //      stage degrades to a no-op, so offline/unwired Manthan behaves exactly as before) ----
    private static final int REPLAY_N = 24;              // how many Dhyaan-tagged episodes a REPLAY stage revisits
    private Smriti smriti;                                // Stage 1 REPLAY source (episodic timeline)
    private PlanCache planCache;                          // Stage 3 DOWNSCALE target (paired with reinforce)
    private Antara antara;                                // Phase 14: the user-model, consolidated (grown + pruned) here
    private Antahkarana antahkarana;                      // Stage 5 PROSPECT (rehearse the last hard thing)
    private Prerna prerna;                                // RPE / drive (reserved for prioritised replay)
    private final List<String> lastTrace = Collections.synchronizedList(new ArrayList<>());
    private volatile long activitySeq;                   // monotonic tick bumped on every touch() (abort seam)
    private volatile long cycleStartActivity;            // the activitySeq a cycle began with
    private volatile long lastDownscaleActivity = -1;    // the activitySeq of the last PlanCache/Playbook renormalisation
    Runnable betweenStagesForTest;                       // test seam: invoked after REPLAY to simulate a mid-cycle touch()
    private volatile boolean inCycle;                    // true only while runCycle() runs (scopes the intra-stage yield)
    private volatile long cycleStartSwitches;            // Dwar.I.switchCount() when the cycle began (arbiter-yield seam)

    // the scheduler's clock and the ACh source — wall clock + the global Bhaav bus live; injectable (package-private
    // seams below) so the IDLE SCHEDULER path (tick → dueForCycle → runCycle) is driven deterministically, no sleeps.
    private volatile java.util.function.LongSupplier clock = System::currentTimeMillis;
    private volatile Bhaav bhaav = Bhaav.I;

    private volatile long lastActivity = System.currentTimeMillis();
    private volatile long lastPass     = System.currentTimeMillis();   // don't churn the instant the app opens
    private volatile boolean started   = false;
    private volatile boolean stopped   = false;
    private Thread thread;
    private Consumer<String> log = s -> {};

    public Manthan(Memory memory, Habits habits, AiRouter router) {
        this(memory, habits, router, null, null, null, null);
    }

    public Manthan(Memory memory, Habits habits, AiRouter router, Playbook playbook, Bodh bodh, Knowledge knowledge) {
        this(memory, habits, router, playbook, bodh, knowledge, null);
    }

    /** full form: fold Bodh insights into the Playbook, churn Gyan's raw Knowledge, AND mature Vyom's soul (Atma). */
    public Manthan(Memory memory, Habits habits, AiRouter router, Playbook playbook, Bodh bodh, Knowledge knowledge, Atma atma) {
        this.memory = memory;
        this.habits = habits;
        this.router = router;
        this.playbook = playbook;
        this.bodh = bodh;
        this.knowledge = knowledge;
        this.atma = atma;
    }

    /** route Manthan's notices to a log sink (e.g. the HUD activity feed). */
    public void setLog(Consumer<String> log) { if (log != null) this.log = log; }

    /**
     * Phase 6 wiring (BRAIN-ROADMAP §C.4): hand Manthan the organs its staged sleep cycle needs beyond the ones it
     * was built with — the episodic store it REPLAYS ({@link Smriti}), the learning loop it DOWNSCALES
     * ({@link PlanCache}), and the inner life it PROSPECTS with ({@link Antahkarana}). All optional and null-safe:
     * any that is null simply makes that stage a no-op, so an unwired Manthan runs exactly as it did before.
     */
    /** Phase 14: the durable user-model consolidation grows (via {@link Antara#note} in waking) and PRUNES (the
     *  SHY downscale in the sleep cycle below). Optional + null-safe. */
    public void setAntara(Antara a) { this.antara = a; }

    public void setConsolidationOrgans(Smriti smriti, PlanCache planCache, Antahkarana antahkarana, Prerna prerna) {
        this.smriti = smriti;
        this.planCache = planCache;
        this.antahkarana = antahkarana;
        this.prerna = prerna;
    }

    /** the stage-by-stage trace of the most recent sleep cycle (for the HUD + deterministic tests). */
    public List<String> lastCycleTrace() { return new ArrayList<>(lastTrace); }

    /** the front end calls this on every user turn so Manthan knows the user is active (defers a pass). The
     *  activity tick also makes an in-flight sleep cycle yield instantly (§C.4 "yield on Mastak.touch()"). */
    public void touch() { lastActivity = now(); activitySeq++; }

    private long now() { return clock.getAsLong(); }

    /** test seam: drive the scheduler from a controllable clock (the idle/gap windows restart at the clock's now). */
    void setClock(java.util.function.LongSupplier c) {
        if (c == null) return;
        clock = c;
        long t = c.getAsLong();
        lastActivity = t; lastPass = t;
    }

    /** test seam: the ACh source the DOWNSCALE stage reads (live: {@link Bhaav#I}, the bus Sanchalan writes). */
    void setBhaav(Bhaav b) { bhaav = b; }

    /** start the background daemon (idempotent). Called when the app opens (from VyomCore). */
    public synchronized void start() {
        if (started) return;
        started = true;
        thread = new Thread(this::loop, "vyom-manthan");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /**
     * Stop the daemon cleanly (called when the app closes). Idempotent. There is no state to flush - every
     * consolidation persists to disk atomically the moment it happens - so this just ends the loop so the
     * thread doesn't keep waking after shutdown begins.
     */
    public synchronized void stop() {
        stopped = true;
        if (thread != null) thread.interrupt();
    }

    private void loop() {
        while (!stopped) {
            try {
                Thread.sleep(CHECK_INTERVAL_MS);
                tick();
            } catch (InterruptedException e) {
                return;
            } catch (Exception ignored) {
                // never let a bad pass kill the daemon; try again next interval.
            }
        }
    }

    // =====================================================================================================
    // The staged sleep cycle (BRAIN-ROADMAP §C.4; Part 21 "protected offline mode: replay → abstract → downscale
    // → maintain → prospect"; Part 18 the resting brain is the productive default mode). ORDERED and INTERRUPTIBLE:
    // every stage yields the instant the user returns (Mastak.touch → activitySeq bumps), the arbiter (Dwar.I) switches
    // away from the default mode, or a barge-in cancels — and ABSTRACT also yields between its model calls. Offline /
    // no cloud / LOCAL / QUICK → the model stages are skipped (a no-op, as today) while the model-free REPLAY /
    // DOWNSCALE / MAINTAIN still run, so no learning loop is left reinforce-only. ZERO hot-path cost: this only ever
    // runs on the idle daemon, never on a turn.
    // =====================================================================================================

    /**
     * ONE daemon wake-up — exactly what the live loop runs every {@link #CHECK_INTERVAL_MS}, exposed (package-private)
     * so the idle scheduler path is testable without threads or sleeps. The cycle is scheduled by idle + sleep
     * pressure ONLY (Part 21 §11 L108), never by network/cloud/effort/brain: those gate the model-calling stages
     * inside it ({@link #modelBlock}). Returns true when a cycle ran.
     */
    boolean tick() {
        if (!dueForCycle()) return false;
        if (!engageDefaultMode()) return false;          // the arbiter holds TASK/REORIENT (dwell) → try next tick
        runCycle();
        return true;
    }

    /**
     * Phase 7 — the cycle IS the default mode's work (Part 18 §11 L99 "When no user task is active, Vyom enters a
     * default mode: Manthan consolidates…"), and one component owns which mode drives (Part 19 §11 L102). So the
     * arbiter is asked to engage INTERNAL (idle + quiet). It refuses only inside its hysteresis dwell or for a live
     * REORIENT, and then the cycle simply waits for the next tick. A broken arbiter never blocks hygiene.
     */
    private boolean engageDefaultMode() {
        try { return Dwar.I.arbitrate(false, false) == Dhyaan.Mode.INTERNAL; }
        catch (Throwable t) { return true; }
    }

    /**
     * Run one protected offline consolidation cycle through its five stages, aborting the moment the user returns.
     * The MODEL-FREE stages (REPLAY, DOWNSCALE, MAINTAIN) always run; the stages that can call a model (ABSTRACT,
     * PROSPECT) run only when {@link #modelBlock} allows, otherwise they are traced as skipped — so the paired
     * weakening is never held hostage by the cloud stage (Part 21 §11 L111/L119; Part 22 §11 L109).
     */
    void runCycle() {
        lastPass = now();                             // set first, so a failure never causes a tight retry loop
        cycleStartActivity = activitySeq;             // the abort seam: any touch() bumps activitySeq off this
        cycleStartSwitches = arbiterSwitches();       // the arbiter-yield seam: a switch to TASK/REORIENT after this
        lastTrace.clear();
        inCycle = true;
        trace("cycle start");
        try {
            List<String> replayed = stageReplay();
            if (betweenStagesForTest != null) betweenStagesForTest.run();   // test seam only; null in production
            if (aborted()) { trace("ABORT after replay (user active)"); return; }
            String block = modelBlock();                      // null ⇒ model stages allowed (probes online() once, cached)
            String abstractBlock = block != null ? block : (worthAbstracting() ? null : "nothing-to-churn");
            if (abstractBlock == null) stageAbstract(replayed);
            else trace("abstract: skipped (" + abstractBlock + ")");
            if (aborted()) { trace("ABORT after abstract (user active)"); return; }
            stageDownscale(abstractBlock == null);           if (aborted()) { trace("ABORT after downscale (user active)"); return; }
            stageMaintain();                                 if (aborted()) { trace("ABORT after maintain (user active)"); return; }
            if (block == null) stageProspect(replayed);
            else trace("prospect: skipped (" + block + ")");
            trace("cycle done");
        } catch (Exception e) {
            Fault.note("manthan:cycle", e);               // a bad cycle is logged, never fatal
        } finally {
            inCycle = false;
        }
    }

    /** the cycle yields the instant the user returns (touch() bumps lastActivity off the start snapshot), a
     *  barge-in cancels, the daemon is stopping, or the ARBITER switched away from the default mode since the cycle
     *  began — "yield instantly on Mastak.touch()" (§C.4); Part 18 §11 L109 "it yields immediately to a salient
     *  interrupt". */
    private boolean aborted() {
        return stopped || SpeakStream.cancelled() || activitySeq != cycleStartActivity || arbiterLeftDefault();
    }

    /** the arbiter switched to TASK or REORIENT during this cycle. Keyed on a switch AFTER the cycle began, so a stale
     *  global mode (e.g. a unit test calling runCycle() directly) never aborts a cycle nobody interrupted. */
    private boolean arbiterLeftDefault() {
        try { return Dwar.I.switchCount() != cycleStartSwitches && Dwar.I.mode() != Dhyaan.Mode.INTERNAL; }
        catch (Throwable t) { return false; }
    }

    private static long arbiterSwitches() {
        try { return Dwar.I.switchCount(); } catch (Throwable t) { return 0; }
    }

    /** intra-stage yield for ABSTRACT's blocking model calls: true only INSIDE a cycle whose user has come back
     *  (so a direct consolidate() outside a cycle behaves exactly as before). */
    private boolean yieldNow() { return inCycle && aborted(); }

    /**
     * Stage 1 — REPLAY (Part 21 "replay the TAGGED memories in a protected state", prioritised salient-first).
     * Revisits the Dhyaan-tagged episodes so the later stages consolidate what actually mattered. Read-only — replay
     * never mutates the episodic store. Returns the replayed episode texts for ABSTRACT + PROSPECT; empty when there
     * is no episodic store wired (degrade to today).
     */
    List<String> stageReplay() {
        if (smriti == null) { trace("replay: no episodic store"); return Collections.emptyList(); }
        List<String> ep = smriti.replayTagged(REPLAY_N);
        trace("replay: " + ep.size() + " episode(s) (" + smriti.taggedCount() + " Dhyaan-tagged)");
        return ep;
    }

    /**
     * Stage 2 — ABSTRACT (Part 8/21 "promote episodic → semantic; extract gist, de-dup onto invariant concepts").
     * The existing consolidation pass IS the abstraction: it distils Memory (merge/prune), churns Gyan's raw pool
     * into refined connected knowledge (episodic/raw → semantic gist, now with a Vichar near-paraphrase guard), folds
     * resolved Bodh debates into the Playbook, and matures the soul. {@code replayed} biases nothing destructive — it
     * is passed for provenance/trace. All of it already degrades to a no-op offline.
     */
    void stageAbstract(List<String> replayed) {
        consolidate();
        trace("abstract: consolidated memory + refined knowledge (replayed " + replayed.size() + ")");
    }

    /**
     * Stage 3 — DOWNSCALE (Part 21 SHY / Part 22 homeostasis): the paired WEAKENING for every learning loop, so none
     * is reinforce-only (§D acceptance #1). PlanCache win/loss counters and Playbook skill confidence are
     * PROPORTIONALLY downscaled toward their baselines — sparing the proven-strong, protecting the recently-used,
     * fading the weak + stale — and each knowledge field is trimmed back toward its soft cap (the gist survives in the
     * refined facts from ABSTRACT). The downscale magnitude is gated by the ACh encode/consolidate switch (Phase 5;
     * see {@link Vismriti#factorFor}): full strength at resting/low ACh, lighter while ACh is still raised by recent
     * encoding; a neutral/offline Bhaav gives the default factors exactly (parity). This is the step that makes the
     * stores PLATEAU instead of growing unbounded.
     *
     * <p>The Knowledge soft-cap trim runs only when ABSTRACT ran in this cycle ({@code abstracted}): it drops the
     * OLDEST raw facts on the premise that their gist was just merged (Part 21 §11 L110 "Episodes are promoted into
     * semantic gist offline, then the raw episode can age out"). Without that merge (offline / LOCAL / QUICK) the trim
     * is deferred and the field stays bounded by Knowledge's hard FIFO ceiling — exactly today's offline behaviour.
     */
    void stageDownscale() { stageDownscale(true); }

    void stageDownscale(boolean abstracted) {
        double ach = achLevel();
        double factor = Vismriti.factorFor(Vismriti.DOWNSCALE_FACTOR, ach);
        double pull   = Vismriti.pullFor(Playbook.CONFIDENCE_PULL, ach);
        // ONE renormalisation per waking period (BRAIN-AUDIT #2 follow-up). SHY: "Net synaptic strength rises in
        // waking and is globally, proportionally downscaled in sleep" (Part 21 L10; ~18% "across sleep", L57) — the
        // downscale compensates a waking period's potentiation. Now that the cycle runs whenever idle (offline /
        // LOCAL / QUICK too), it repeats every MIN_GAP_MS through one long idle; renormalising again with NO new
        // waking would compound the shrink pass after pass (an overnight idle = hundreds of pulls) — forgetting, not
        // homeostasis. So the PlanCache/Playbook renormalisation runs only when a user turn (touch) happened since
        // the last one; the Knowledge soft-cap trim is a cap (idempotent) and is unaffected.
        boolean woke = cycleStartActivity != lastDownscaleActivity;
        int pc = 0, pb = 0, kf = 0, am = 0;
        if (woke) {
            lastDownscaleActivity = cycleStartActivity;
            if (planCache != null) try { pc = planCache.downscale(factor); } catch (Exception e) { Fault.note("manthan:downscale:plancache", e); }
            if (playbook  != null) try { pb = playbook.downscale(pull); }   catch (Exception e) { Fault.note("manthan:downscale:playbook", e); }
            // Phase 14: consolidate the user-model too — the SHY downscale that keeps it CURRENT (recurring interests
            // spared, abandoned ones faded + pruned), so personalization sharpens over weeks instead of accreting.
            if (antara    != null) try { am = antara.downscale(factor); }   catch (Exception e) { Fault.note("manthan:downscale:antara", e); }
        }
        if (knowledge != null && abstracted)
            for (String f : Knowledge.FIELDS)
                try { kf += knowledge.downscale(f, Knowledge.SOFT_CAP_PER_FIELD, Knowledge.KEEP_FRACTION); }
                catch (Exception e) { Fault.note("manthan:downscale:knowledge", e); }
        trace("downscale: " + (woke ? "ach=" + fmt(ach) + " factor=" + fmt(factor) + " pull=" + fmt(pull)
                                    + " plancache-pruned=" + pc + " playbook-pruned=" + pb + " usermodel-pruned=" + am
                                  : "renormalise=skipped(no waking since the last pass)")
            + (knowledge != null && !abstracted ? " knowledge-trim=deferred(no-abstract)" : " knowledge-trimmed=" + kf));
    }

    /**
     * Stage 4 — MAINTAIN (Part 21 housekeeping / glymphatic analogue): stale-horizon sweeps and compaction folded
     * into the same offline window. Today it sweeps the episodic timeline past the forgetting horizon; other stores
     * self-compact on write. Light and best-effort.
     */
    void stageMaintain() {
        int forgotten = 0;
        if (smriti != null) try { forgotten = smriti.maintain(); } catch (Exception e) { Fault.note("manthan:maintain", e); }
        trace("maintain: episodic-forgotten=" + forgotten);
    }

    /**
     * Stage 5 — PROSPECT (Part 18 default-mode prospection): close the cycle by rehearsing the last hard thing and
     * seeding Gyan with it, via {@link Antahkarana#prospectOnce}. Think-only, inside the boundary, best-effort — a
     * no-op when the inner life isn't wired.
     */
    void stageProspect(List<String> replayed) {
        if (antahkarana == null) { trace("prospect: no inner life"); return; }
        String target = null;
        try { target = antahkarana.prospectOnce(); } catch (Exception e) { Fault.note("manthan:prospect", e); }
        trace("prospect: " + (target == null ? "nothing to rehearse" : "rehearsed \"" + shorten(target) + "\""));
    }

    /** the ACh encode/consolidate level (Phase 5, {@link Bhaav}); neutral 0.5 when Bhaav is unavailable → parity. */
    private double achLevel() {
        try { Bhaav b = bhaav; return b == null ? Bhaav.NEUTRAL : b.ach(); } catch (Throwable t) { return Bhaav.NEUTRAL; }
    }

    private void trace(String line) {
        lastTrace.add(line);
        log.accept("manthan[sleep]: " + line);
    }

    private static String fmt(double v) { return String.format("%.2f", v); }
    private static String shorten(String s) {
        String t = s == null ? "" : s.strip().replaceAll("\\s+", " ");
        return t.length() <= 60 ? t : t.substring(0, 60) + "…";
    }

    /**
     * Is a sleep cycle due? Idle + sleep pressure ONLY (Part 21 §11 L108 "scheduled by idle + 'sleep pressure' (time
     * since last consolidation…)"; L119 "Consolidation runs only offline (no live task, idle + sufficient sleep
     * pressure)"). Deliberately NOT gated on network / cloud keys / LOCAL / QUICK: those are levers for MODEL work and
     * gate only the stages that call a model ({@link #modelBlock}). Gating the whole cycle on them left every learning
     * loop reinforce-only offline (BRAIN-AUDIT finding #2; Part 21 L129 "Never scheduling offline mode at all → the
     * sleep-deprivation failure"). Cheap, in-memory, no I/O.
     */
    boolean dueForCycle() {
        long now = now();
        if (stopped) return false;
        if (!BackgroundGate.allowedLocal()) return false;          // a user turn is in flight - never mid-task (L108)
        if (now - lastActivity < IDLE_MS) return false;             // user is active - stay out of the way
        if (now - lastPass < MIN_GAP_MS) return false;              // not long enough since the last cycle
        if (SpeakStream.cancelled()) return false;                  // mid barge-in - leave it alone
        return true;
    }

    /**
     * May the MODEL-CALLING stages (ABSTRACT, PROSPECT) run in this cycle? null when yes, else a one-word reason
     * for the stage trace: {@code no-router} · {@code busy}/{@code quick}/{@code local} (BackgroundGate's RAM levers)
     * · {@code no-cloud} · {@code quota} · {@code offline}. The network probe ({@link AiRouter#online}, cached 15 s)
     * is consulted last so the cheaper vetoes never pay for it. Today's exact gate for the cloud work, moved here.
     */
    String modelBlock() {
        if (router == null) return "no-router";
        String gate = BackgroundGate.blockReason(router);
        if (gate != null) return gate;                              // busy / QUICK / LOCAL -> stay light (RAM)
        if (router.clouds().isEmpty()) return "no-cloud";
        if (FastRouter.underPressure()) return "quota";             // quota scarce - yield it to live answers
        if (!router.online()) return "offline";
        return null;
    }

    /** is there anything for ABSTRACT to churn? (today's "worth a pass" test, now scoped to the model stage only;
     *  null-safe on every organ). */
    boolean worthAbstracting() {
        if (memory != null && memory.snapshot().size() >= MIN_FACTS) return true;
        if (bodh != null && playbook != null && bodh.hasInsights()) return true;  // debates to fold in
        if (knowledge != null && anyFieldRefinable()) return true;                 // raw Gyan pool to churn
        return habits != null && !habits.detect(3, 2).isEmpty();    // or there's a fresh habit worth folding in
    }

    /**
     * One idle pass: (1) ask a cloud to distil the fact list (merge/prune/de-dupe), then (2) fold any
     * detected habits in as durable facts. A single memory write covers both, and only happens if something
     * actually changed - so a quiet pass writes nothing (and makes no backup).
     */
    void consolidate() {
        lastPass = now();                        // set first, so a failure doesn't cause a tight retry loop
        // Null-safe (BRAIN-ROADMAP §E.1 "degrade to today's behaviour"): an unwired/offline Manthan (no Memory or
        // no router — e.g. the staged-cycle degradation path) still runs the Bodh/knowledge/soul steps it CAN, and
        // simply skips the Memory rewrite it cannot. In production both are always present.
        List<String> facts = memory == null ? new ArrayList<>() : memory.snapshot();
        List<String> working = new ArrayList<>(facts);

        // (1) model consolidation of the existing facts (only worth a call once there are a few)
        if (router != null && facts.size() >= MIN_FACTS && !yieldNow()) {   // yield before a blocking model call
            List<String> cleaned = parseReply(router.askClouds(prompt(facts), List.of("mistral-small", "gemini")));
            if (cleaned != null && !sameSet(facts, cleaned)) working = cleaned;
        }

        // (2) fold in habits: one current line per habit, replacing any earlier version of the same one
        if (habits != null) {
            for (String h : habits.detect(3, 2)) {
                String prefix = h.contains(" (") ? h.substring(0, h.indexOf(" (")) : h;
                working.removeIf(f -> f.startsWith(prefix));   // drop the stale count/time version
                working.add(h);
            }
        }

        // (3) fold the Bodh's resolved debates into the Playbook: a hard-won verdict becomes a reusable
        // approach note, so a similar future goal draws on it and Vyom is permanently a little smarter. This
        // is independent of the memory rewrite below - a quiet-memory pass can still consolidate debates.
        if (bodh != null && playbook != null) {
            List<String> drained = bodh.drainInsights();
            if (!drained.isEmpty()) {
                for (String insight : drained) playbook.record(insight);
                log.accept("manthan: folded " + drained.size() + " bodh insight(s) into the playbook");
            }
        }

        // (4) churn Gyan's RAW knowledge pool into refined, connected knowledge - the mythological heart of
        // this daemon: gyan gathers raw, manthan does the churning (merge, drop contradictions, connect the
        // dots). One field per pass (round-robin), so it stays cheap and every field is refined over time.
        if (knowledge != null && router != null && !yieldNow()) refineKnowledge();

        // (5) mature his SOUL: once he's genuinely grown, add one TRUE reflection to his self-narrative (Atma).
        // Runs before the memory short-circuit below, since it depends on knowledge growth, not memory changes.
        reflectSoul();

        if (sameSet(facts, working)) return;     // nothing changed -> don't rewrite (or back up) for nothing
        memory.replaceAll(working);
        log.accept("manthan: consolidated memory (" + facts.size() + " -> " + working.size() + " facts)");
    }

    /**
     * Mature Vyom's sense of self over time - the ONLY honest way: a reflection derived from what has really
     * happened, never an invented event. When his knowledge has genuinely grown (by {@link #REFLECT_DELTA}
     * since the last reflection), he notes one true line about how he's grown and where he's deepest, so his
     * soul ({@link Atma}) visibly matures alongside what he actually knows. Paced, so the narrative stays meaningful.
     */
    void reflectSoul() {
        if (atma == null || knowledge == null) return;
        int total = knowledge.size();
        if (total - lastReflectSize < REFLECT_DELTA) return;   // wait for real growth - no idle self-flattery
        lastReflectSize = total;
        String top = dominantField();
        if (top == null) return;
        atma.note("I keep growing - I now hold " + total + " things I've learned, deepest in " + top + " lately.");
        log.accept("manthan: matured Vyom's sense of self (" + total + " facts, deepest " + top + ")");
    }

    /** the field Vyom knows most about right now (for a truthful self-reflection), or null if he knows nothing. */
    private String dominantField() {
        String best = null; int bestN = 0;
        for (String f : Knowledge.FIELDS) {
            int n = knowledge.snapshot(f).size();
            if (n > bestN) { bestN = n; best = f; }
        }
        return bestN > 0 ? best : null;
    }

    /** is any field's raw pool big enough to be worth a churn? */
    private boolean anyFieldRefinable() {
        for (String f : Knowledge.FIELDS)
            if (knowledge.snapshot(f).size() >= KNOW_MIN_REFINE) return true;
        return false;
    }

    /**
     * Churn Gyan's raw knowledge into refined knowledge - the model merges duplicates, drops contradicted/
     * trivial facts, and CONNECTS related notes into clearer combined statements. Now BATCHED and CONCURRENT:
     * every refinable field is churned this pass, and each field's raw pool is split into {@link #REFINE_BATCH}
     * chunks that refine in parallel (bounded by {@link #REFINE_CONCURRENCY}) - efficient model use that stays
     * safe because {@link CloudModel} rotates keys on a 429. Data is never lost: a batch the model can't refine
     * (null/empty/failed) keeps its own raw facts, so a bad pass only fails to improve, it never wipes. A field
     * is rewritten only when the churn actually changed it.
     */
    void refineKnowledge() {
        List<String> fields = new ArrayList<>();
        for (String f : Knowledge.FIELDS)
            if (knowledge.snapshot(f).size() >= KNOW_MIN_REFINE) fields.add(f);
        if (fields.isEmpty()) return;

        ExecutorService pool = Executors.newFixedThreadPool(REFINE_CONCURRENCY, r -> {
            Thread t = new Thread(r, "vyom-manthan-refine");
            t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        int refinedFields = 0;
        try {
            for (String field : fields) {
                if (SpeakStream.cancelled() || yieldNow()) break;         // user came back mid-churn - stop politely
                List<String> raw = knowledge.snapshot(field);
                List<List<String>> batches = chunk(raw, REFINE_BATCH);
                List<Future<List<String>>> futures = new ArrayList<>();
                for (List<String> batch : batches)                        // each batch refines concurrently
                    futures.add(pool.submit(() -> {
                        if (yieldNow()) return batch;                     // user is back: skip the call, keep the raw
                        List<String> r = parseReply(router.askClouds(refinePrompt(field, batch), REFINE_ORDER));
                        return (r == null || r.isEmpty()) ? batch : r;    // unusable churn -> keep this batch's raw
                    }));
                List<String> refined = new ArrayList<>();
                for (Future<List<String>> fu : futures) {
                    try { refined.addAll(fu.get()); }
                    catch (Exception e) { /* a failed batch simply contributes nothing extra */ }
                }
                refined = dedup(refined);
                // Race guard: Gyan may have appended new facts to this field while we were refining (the refine
                // window is seconds long). Re-read right before the replace and carry any fact that wasn't in our
                // original snapshot, so replaceField never clobbers what Gyan just gathered. The residual window
                // (this re-read -> replace) is two back-to-back synchronized calls, i.e. negligible.
                java.util.Set<String> hadRaw = new java.util.HashSet<>(raw);
                for (String fresh : knowledge.snapshot(field))
                    if (!hadRaw.contains(fresh)) refined.add(fresh);
                refined = dedup(refined);
                refined = semanticDedup(refined);   // ABSTRACT: fold near-paraphrases onto one invariant concept (Vichar)
                if (!refined.isEmpty() && !sameSet(raw, refined)) {
                    knowledge.replaceField(field, refined);
                    refinedFields++;
                    log.accept("manthan: refined " + field + " knowledge (" + raw.size() + " -> "
                            + refined.size() + ", " + batches.size() + " batch" + (batches.size() == 1 ? "" : "es") + ")");
                }
            }
        } finally {
            pool.shutdown();
        }
        if (refinedFields > 1) log.accept("manthan: batch-refined " + refinedFields + " fields this pass");
    }

    /** split a list into consecutive batches of at most {@code size}. Pure + static (unit-testable). */
    static List<List<String>> chunk(List<String> items, int size) {
        List<List<String>> out = new ArrayList<>();
        if (items == null || items.isEmpty() || size < 1) return out;
        for (int i = 0; i < items.size(); i += size)
            out.add(new ArrayList<>(items.subList(i, Math.min(i + size, items.size()))));
        return out;
    }

    /** order-preserving de-duplication, so concatenated refined batches don't reintroduce repeats. Pure + static. */
    static List<String> dedup(List<String> items) {
        return new ArrayList<>(new LinkedHashSet<>(items));
    }

    /** near-paraphrases collapse onto one concept above this meaning-similarity (ABSTRACT, Part 16 "invariant concepts"). */
    static final double SEMANTIC_DEDUP_MIN = 0.92;

    /**
     * ABSTRACT de-dup onto invariant concepts (Part 16 §110 hub-and-spoke; Part 8 "dedupe on true identity, not
     * surface words"): keep the first of any set of near-paraphrases, drop the rest — two facts that MEAN the same
     * thing collapse to one even when the words differ. A PURE optional accelerator: when embeddings are unavailable
     * {@link Vichar#similarity} returns −1 (< the floor), so nothing is dropped and the exact-dedup result stands —
     * zero behaviour change offline. Order-preserving. Package-private + static (near-deterministic with a stub embedder).
     */
    static List<String> semanticDedup(List<String> items) {
        if (items == null || items.size() < 2 || !Vichar.available()) return items;
        List<String> kept = new ArrayList<>();
        for (String it : items) {
            boolean dup = false;
            for (String k : kept)
                if (Vichar.similarity(it, k) >= SEMANTIC_DEDUP_MIN) { dup = true; break; }
            if (!dup) kept.add(it);
        }
        return kept;
    }

    private static String refinePrompt(String field, List<String> raw) {
        StringBuilder sb = new StringBuilder(
            "You are refining an AI assistant's RAW gathered knowledge about the field: " + field + ".\n"
            + "Below are raw factual notes it collected from the web. Churn them into refined knowledge:\n"
            + "- Merge duplicates and near-duplicates into one clear statement.\n"
            + "- Drop anything trivial, contradicted by another note, or that you are not confident is factual.\n"
            + "- CONNECT related notes: where several point at the same idea, combine them into one richer, "
            + "clearer fact (synthesise - don't just copy).\n"
            + "- Keep only durable, general-knowledge facts, each standing on its own, one per line.\n"
            + "Return the refined facts, ONE per line, no numbering and no commentary. If the notes are already "
            + "clean and need no change, reply with exactly: NONE\n\nRAW NOTES:\n");
        int i = 1;
        for (String r : raw) sb.append(i++).append(". ").append(r).append("\n");
        return sb.toString();
    }

    private static String prompt(List<String> facts) {
        StringBuilder sb = new StringBuilder(
            "You are consolidating an AI assistant's long-term memory about its user. Below are the stored "
            + "facts, numbered oldest to newest (a HIGHER number is more recent). Rewrite them into a clean, "
            + "deduplicated list:\n"
            + "- Merge duplicates and near-duplicates into one clear line.\n"
            + "- Drop anything a more recent fact contradicts, plus anything stale, trivial, or not durable.\n"
            + "- Keep only durable facts/preferences about the user or their setup, phrased in the third person.\n"
            + "- NEVER include sensitive data (passwords, cards, IDs, precise home/work location).\n"
            + "Return the cleaned facts, ONE per line, no numbering and no commentary. If the list is already "
            + "clean and needs no change, reply with exactly: NONE\n\nFacts:\n");
        int i = 1;
        for (String f : facts) sb.append(i++).append(". ").append(f).append("\n");
        return sb.toString();
    }

    /**
     * Parse a consolidation reply into a fact list, or null to signal "make no change" (the model said NONE,
     * or returned nothing usable). Strips bullets/numbering and drops empty and lone-NONE lines. Package-
     * private and static so it can be unit-tested without a live model.
     */
    static List<String> parseReply(String reply) {
        if (reply == null) return null;
        String r = reply.strip();
        if (r.isEmpty()) return null;
        if (r.equalsIgnoreCase("NONE")) return null;
        List<String> out = new ArrayList<>();
        for (String raw : r.split("\\r?\\n")) {
            String line = raw.strip()
                    .replaceFirst("^[-*\\u2022]\\s+", "")       // leading bullet
                    .replaceFirst("^\\d+[.)]\\s+", "")           // leading "1. " / "1) "
                    .strip();
            if (line.isEmpty()) continue;
            if (line.equalsIgnoreCase("NONE")) continue;
            out.add(line);
        }
        return out.isEmpty() ? null : out;
    }

    /** order-independent equality on the trimmed lines, so a pure reorder isn't treated as a change. */
    private static boolean sameSet(List<String> a, List<String> b) {
        if (a.size() != b.size()) return false;
        java.util.Set<String> sa = new java.util.HashSet<>();
        for (String s : a) sa.add(s.strip());
        for (String s : b) if (!sa.contains(s.strip())) return false;
        return true;
    }
}
