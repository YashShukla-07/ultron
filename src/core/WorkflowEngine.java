import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * WorkflowEngine - executes tool steps. Two entry points share one primitive:
 *   - run(List, Journal)          : the classic one-shot path - run a fixed plan to completion (unchanged).
 *   - runStep(Step, RunContext..) : the SINGLE-STEP primitive both paths use; the agentic loop drives this
 *                                   one step at a time, observing each result before choosing the next.
 * See docs/JARVIS-ROADMAP.md (#1 agentic loop).
 */
public class WorkflowEngine {

    private final Registry registry;
    private final Gate gate;

    /** Shared daemon pool for parallel tool execution — avoids creating/destroying a pool per invocation. */
    private final java.util.concurrent.ExecutorService parallelPool =
        java.util.concurrent.Executors.newCachedThreadPool(
            r -> { Thread t = new Thread(r, "vyom-parallel-tool"); t.setDaemon(true); return t; });

    public WorkflowEngine(Registry registry, Gate gate) {
        this.registry = registry;
        this.gate = gate;
    }

    /** Automatic pre-mutation snapshots (docs/JARVIS-ROADMAP.md, "Frontier gaps closed"). Optional: null = no checkpointing,
     *  so the classic path and the unit tests construct an engine without one and behave exactly as before. */
    private Checkpoints checkpoints;
    public void setCheckpoints(Checkpoints c) { this.checkpoints = c; }

    /** Sanchalan (BRAIN-ROADMAP §D Phase 4) — the cerebellar forward model. Optional: null = no prediction, so
     *  the classic path and the unit tests construct an engine without one and execute EXACTLY as before. When
     *  set, every tool step is wrapped predict → (run) → compare/correct, producing a genuine prediction error
     *  that routes to Prerna (RPE), Playbook (skill confidence) and Dwar (a large error → salient reorient). */
    private Sanchalan sanchalan;
    public void setSanchalan(Sanchalan s) { this.sanchalan = s; }

    private String lastError = "";
    /** why the most recent step stopped (empty if it completed). */
    public String lastError() { return lastError; }

    /** JARVIS self-correct hook: given a failed step + its error, return ONE alternative step to try
     *  (same tool with fixed args, or a better tool), or null to give up. Set by VyomEngine. */
    public interface Recovery {
        Step recover(Step failed, String error, Map<Integer, String> resultsSoFar, int stepIndex);
    }
    private Recovery recovery;
    public void setRecovery(Recovery r) { this.recovery = r; }

    /** outcome of a single executed step. */
    public enum StepStatus { OK, SKIPPED, FAILED, DECLINED, STOPPED, BUDGET }

    /** Classic entry point: run a fixed plan to completion. Behavior identical to before the refactor. */
    public boolean run(List<Step> steps, Journal journal) {
        lastError = "";
        RunContext ctx = new RunContext(journal.doneOutputs(), StepBudget.unlimited());
        int n = 0;
        for (Step step : steps) {
            n++;
            StepStatus s = runStep(step, ctx, journal, n);
            if (s == StepStatus.OK || s == StepStatus.SKIPPED) continue;
            return false;   // FAILED, DECLINED, or STOPPED - lastError already set
        }
        return true;
    }

    /**
     * Execute ONE step against the shared RunContext: skip-if-already-done, resolve ${n}, gate, run,
     * self-correct on failure (one alternative), and record to the journal + the observable trace.
     * Sets lastError on FAILED/DECLINED. This is the single primitive the agentic loop is built on.
     */
    public StepStatus runStep(Step step, RunContext ctx, Journal journal, int n) {
        Map<Integer, String> results = ctx.results();

        if (SpeakStream.cancelled()) {
            lastError = "stopped";
            return StepStatus.STOPPED;
        }
        if (ctx.budget().exhausted()) {
            lastError = "step budget " + ctx.budget().reason();
            return StepStatus.BUDGET;
        }

        if (results.containsKey(n)) {
            System.out.println("  step " + n + " skipped - already done");
            return StepStatus.SKIPPED;
        }

        Tool tool = registry.get(step.tool());
        if (tool == null) {
            lastError = "unknown tool: " + step.tool();
            journal.record(n, step.tool(), "FAILED", null);
            ctx.record(step.tool(), step.args(), false, lastError);
            Fault.note("plan step " + n, lastError);
            System.out.println("  step " + n + " FAILED - " + lastError);
            return StepStatus.FAILED;
        }

        Step filled = fill(step, results);

        if (!gate.approve(tool, filled)) {
            lastError = "you declined " + tool.name();
            journal.record(n, tool.name(), "DECLINED", null);
            ctx.record(tool.name(), filled.args(), false, lastError);
            System.out.println("  step " + n + " DECLINED by user");
            return StepStatus.DECLINED;
        }

        // Sanchalan (Phase 4): predict this step's outcome BEFORE it runs (the efference copy / forward model).
        // Cheap, in-memory, degrades to a no-op; it never blocks, delays or alters the step. The planned step's
        // prediction stands for the whole attempt (incl. any retry/recovery below) and is compared once at the
        // terminal outcome via sense(...). null when no forward model is wired (classic path / tests).
        Sanchalan.Prediction pred = sanchalan == null ? null : sanchalan.predict(filled, null);

        ctx.budget().tick();
        if (checkpoints != null) checkpoints.snapshotBefore(tool.name(), filled.args());   // undo net before a WRITE
        ToolResult result;
        try {
            result = tool.run(filled.args());
        } catch (Throwable t) {
            // A tool must never crash the run. An unexpected throw becomes a normal FAILED result, so retry /
            // recovery / partial-success handle it exactly like any other tool failure (and if it stays failed,
            // it's recorded as a fault at the final FAILED point below - one fault per definitively-failed step).
            result = ToolResult.fail(Fault.describe(t));
        }
        if (result == null) result = ToolResult.fail("tool returned no result");   // a null result can't be trusted either

        if (SpeakStream.cancelled()) {
            lastError = "stopped";
            if (result != null && result.ok()) {
                results.put(n, result.output());
                journal.record(n, tool.name(), "DONE", result.output());
                ctx.record(tool.name(), filled.args(), true, result.output(), result.data());
            }
            return StepStatus.STOPPED;
        }

        if (!result.ok()) {
            String err = result.error() == null ? "" : result.error();
            if ("stopped".equals(err)) {
                lastError = "stopped";
                return StepStatus.STOPPED;
            }
            // Self-debugging: a SAFE (read-only) step that failed with a TRANSIENT error (a timeout, a dropped
            // connection, a rate limit, a transient 5xx) is retried a couple of times with a short backoff
            // before we give up. Only read-only tools are retried, so no side effect can double-apply; a STOP
            // cuts the wait instantly.
            if (tool.risk() == Tool.Risk.SAFE && (result.retryable() || isTransient(err))) {
                for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
                    if (!backoff(attempt)) { lastError = "stopped"; return StepStatus.STOPPED; }
                    if (ctx.budget().exhausted()) {
                        lastError = "step budget " + ctx.budget().reason();
                        return StepStatus.BUDGET;
                    }
                    ctx.budget().tick();
                    ToolResult r;
                    try { r = tool.run(filled.args()); }
                    catch (Throwable t) { r = ToolResult.fail(Fault.describe(t)); }
                    if (r != null && r.ok()) {
                        results.put(n, r.output());
                        journal.record(n, tool.name(), "DONE", r.output());
                        ctx.record(tool.name(), filled.args(), true, r.output(), r.data());
                        System.out.println("  step " + n + " recovered on retry " + attempt);
                        sense(pred, n, true, null);
                        return StepStatus.OK;
                    }
                    if (r != null && r.error() != null && !r.error().isBlank()) err = r.error();
                    if (SpeakStream.cancelled()) { lastError = "stopped"; return StepStatus.STOPPED; }
                }
            }
            // JARVIS self-correct: try ONE alternative for this step before giving up.
            if (recovery != null && !SpeakStream.cancelled()) {
                Step alt = null;
                try { alt = recovery.recover(filled, err, results, n); } catch (Exception ignored) {}
                Tool altTool = (alt == null) ? null : registry.get(alt.tool());
                if (altTool != null) {
                    Step altFilled = fill(alt, results);
                    System.out.println("  step " + n + " failed - trying recovery: " + alt.tool());
                    if (gate.approve(altTool, altFilled)) {
                        if (ctx.budget().exhausted()) {
                            lastError = "step budget " + ctx.budget().reason();
                            return StepStatus.BUDGET;
                        }
                        ctx.budget().tick();
                        if (checkpoints != null) checkpoints.snapshotBefore(altTool.name(), altFilled.args());
                        ToolResult r2;
                        try { r2 = altTool.run(altFilled.args()); }
                        catch (Throwable t) { r2 = ToolResult.fail(Fault.describe(t)); }
                        if (r2 != null && r2.ok()) {
                            results.put(n, r2.output());
                            journal.record(n, altTool.name(), "DONE", r2.output());
                            ctx.record(altTool.name(), altFilled.args(), true, r2.output(), r2.data());
                            System.out.println("  step " + n + " recovered via " + altTool.name());
                            sense(pred, n, true, null);   // the planned step succeeded (via recovery)
                            return StepStatus.OK;
                        }
                        if (r2 != null && r2.error() != null && !r2.error().isBlank()) err = r2.error();
                    }
                }
            }
            lastError = err;
            journal.record(n, tool.name(), "FAILED", null);
            ctx.record(tool.name(), filled.args(), false, err);
            Fault.note(tool.name(), err);
            System.out.println("  step " + n + " FAILED - " + err);
            sense(pred, n, false, err);   // a predicted-success→failure is a large, surprising error
            return StepStatus.FAILED;
        }

        // Verify (Pariksha): the tool returned ok, but did it actually ACHIEVE its intent? A write can
        // "succeed" onto nothing, a document be "created" at the wrong place, a download land 0 bytes. A failed
        // verification is recorded as a real failure so the loop's route-around / retry / partial-success
        // handles it, instead of the run silently believing it worked. High-precision: it only flags a case it
        // is sure about, so a genuine success is never turned into a false failure.
        String verifyErr = Pariksha.verify(tool.name(), filled.args());
        if (verifyErr != null) {
            lastError = verifyErr;
            journal.record(n, tool.name(), "FAILED", null);
            ctx.record(tool.name(), filled.args(), false, verifyErr);
            Fault.note(tool.name() + " (verify)", verifyErr);
            System.out.println("  step " + n + " FAILED verification - " + verifyErr);
            sense(pred, n, false, verifyErr);   // "succeeded" onto nothing is still a failure to predict against
            return StepStatus.FAILED;
        }

        results.put(n, result.output());
        journal.record(n, tool.name(), "DONE", result.output());
        ctx.record(tool.name(), filled.args(), true, result.output(), result.data());
        System.out.println("  step " + n + " ok - " + result.output());
        sense(pred, n, true, null);   // predict → compare → correct: the error folds into Prerna/Playbook/Dwar
        return StepStatus.OK;
    }

    /** Compare a step's actual outcome against its prediction and route the error (Sanchalan, Phase 4). A no-op
     *  when no forward model is wired or the step was unpredicted; never throws, never alters control flow. */
    private void sense(Sanchalan.Prediction pred, int n, boolean ok, String err) {
        if (sanchalan == null || pred == null) return;
        try { sanchalan.observe(pred, n, ok, err); } catch (Throwable ignore) {}
    }

    /**
     * U5 - run a group of INDEPENDENT, read-only (SAFE) steps concurrently. Only the tool.run() calls (the slow
     * I/O) race, on a small daemon pool; EVERY mutation of ctx/journal/results happens sequentially on this thread
     * afterwards, so no shared state is ever written from two threads. The caller guarantees each step is SAFE
     * (no Gate needed) and carries no ${n} reference (so no cross-step substitution) - which is why this is sound
     * where general parallel execution is not. Returns OK only if every step succeeded, else FAILED (or STOPPED).
     * Pre-assigned indices {@code idx} key the results in order, matching what a sequential run would have used.
     */
    public StepStatus runParallelGroup(java.util.List<Step> group, RunContext ctx, Journal journal, int[] idx) {
        if (SpeakStream.cancelled()) { lastError = "stopped"; return StepStatus.STOPPED; }
        if (group == null || idx == null || group.isEmpty() || group.size() != idx.length)
            return StepStatus.FAILED;
        if (ctx.budget().remaining() < group.size()) {
            lastError = "step budget " + ctx.budget().reason();
            return StepStatus.BUDGET;
        }
        // This method is intentionally public for the engine, so preserve its safety contract here
        // too.  A future caller must not accidentally run a WRITE/DANGEROUS tool without Gate approval
        // merely by putting it in a "parallel" list.
        for (Step s : group) {
            Tool tool = s == null ? null : registry.get(s.tool());
            if (tool == null) { lastError = "unknown tool in parallel group"; return StepStatus.FAILED; }
            if (tool.risk() != Tool.Risk.SAFE) {
                lastError = "only SAFE tools may run in parallel: " + tool.name();
                return StepStatus.FAILED;
            }
            for (Object value : s.args().values()) {
                if (value != null && value.toString().contains("${")) {
                    lastError = "dependent step cannot run in parallel: " + tool.name();
                    return StepStatus.FAILED;
                }
            }
        }
        Map<Integer, String> results = ctx.results();
        // Use the shared daemon pool — no per-call pool creation/teardown.
        java.util.concurrent.ExecutorService pool = parallelPool;
        // Sanchalan (Phase 4): predict each parallel step before it fires, so every tool step — sequential or
        // parallel — is wrapped predict → compare/correct. null entries when no forward model is wired.
        Sanchalan.Prediction[] preds = new Sanchalan.Prediction[group.size()];
        for (int i = 0; i < group.size(); i++)
            preds[i] = sanchalan == null ? null : sanchalan.predict(group.get(i), null);
        // 1) fire the read-only tool calls concurrently (independent args, so no fill/substitution)
        java.util.List<java.util.concurrent.Future<ToolResult>> futs = new java.util.ArrayList<>();
        for (Step s : group) {
            Tool tool = registry.get(s.tool());
            ctx.budget().tick();
            futs.add(pool.submit(() -> {
                try { return tool == null ? ToolResult.fail("unknown tool: " + s.tool()) : tool.run(s.args()); }
                catch (Throwable t) { return ToolResult.fail(Fault.describe(t)); }
            }));
        }
        // 2) merge outcomes SEQUENTIALLY on this thread - ctx/journal/results touched by one thread only
        StepStatus agg = StepStatus.OK;
        for (int i = 0; i < group.size(); i++) {
            Step s = group.get(i); int n = idx[i];
            // Backstop: tools self-bound (Proc/HTTP/browser all have timeouts), but one that somehow hangs
            // must not wedge the whole turn. The cap is deliberately generous — far above any real read-only
            // tool — so it only ever fires on a genuine hang, never on a slow-but-working call.
            ToolResult r;
            try { r = futs.get(i).get(300, java.util.concurrent.TimeUnit.SECONDS); }
            catch (java.util.concurrent.TimeoutException te) { futs.get(i).cancel(true); r = ToolResult.fail("tool timed out: " + s.tool()); }
            catch (Exception e) { r = ToolResult.fail(String.valueOf(e)); }
            if (r != null && r.ok()) {
                results.put(n, r.output());
                journal.record(n, s.tool(), "DONE", r.output());
                ctx.record(s.tool(), s.args(), true, r.output());
                System.out.println("  step " + n + " ok (parallel) - " + r.output());
                sense(preds[i], n, true, null);
            } else {
                String err = (r == null || r.error() == null) ? "" : r.error();
                lastError = err;
                journal.record(n, s.tool(), "FAILED", null);
                ctx.record(s.tool(), s.args(), false, err);
                System.out.println("  step " + n + " FAILED (parallel) - " + err);
                sense(preds[i], n, false, err);
                if (agg == StepStatus.OK) agg = StepStatus.FAILED;
            }
        }
        return agg;
    }

    private static final int MAX_RETRIES = 2;

    /** true if an error looks TRANSIENT - worth another try: a timeout, a dropped/refused connection, a rate
     *  limit, or a transient 5xx. Deterministic + static so the retry policy is unit-testable. */
    static boolean isTransient(String err) {
        if (err == null) return false;
        String e = err.toLowerCase();
        return e.contains("timed out") || e.contains("timeout") || e.contains("temporarily")
            || e.contains("rate limit") || e.contains("429") || e.contains("503") || e.contains("502")
            || e.contains("504") || e.contains("connection reset") || e.contains("connection refused")
            || e.contains("connection closed") || e.contains("unreachable") || e.contains("try again")
            || e.contains("network") || e.contains("no route to host") || e.contains("broken pipe");
    }

    /** short, increasing, cancellable backoff before a retry. Returns false if a stop was requested during it. */
    private static boolean backoff(int attempt) {
        long end = System.currentTimeMillis() + 300L * attempt;
        while (System.currentTimeMillis() < end) {
            if (SpeakStream.cancelled()) return false;
            try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        }
        return !SpeakStream.cancelled();
    }

    static Step fill(Step step, Map<Integer, String> results) {
        Map<String, Object> args = new LinkedHashMap<>();
        boolean substituted = false;
        for (Map.Entry<String, Object> e : step.args().entrySet()) {
            String v0 = String.valueOf(e.getValue()), v = v0;
            for (Map.Entry<Integer, String> r : results.entrySet()) {
                v = v.replace("${" + r.getKey() + "}", r.getValue());
            }
            if (!v.equals(v0)) substituted = true;
            args.put(e.getKey(), v);
        }
        // An `ask` step that PRESENTS earlier results ("Tell the user the joke: ${1}") carries its unfilled wording, so
        // AskTool judges the question's difficulty from the INTENT, not from the fetched data pasted into it (raw JSON
        // / an HTTP status line once made a joke look like a HARD question and sent it to the debate panel).
        if (substituted && "ask".equals(step.tool()) && step.args().get("question") != null)
            args.put(TEMPLATE_ARG, String.valueOf(step.args().get("question")));
        return new Step(step.tool(), args);
    }

    /** Arg the engine adds to a filled `ask` step: its question as the plan wrote it, before ${n} substitution. */
    static final String TEMPLATE_ARG = "_template";
}
