import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Phase 10 — Robustness & failure-mode hardening (BRAIN-ROADMAP §D Phase 10). The integrated brain must stay
 * correct and BOUNDED under stress: a fault in a faculty degrades the turn, never breaks it, and a long run neither
 * hangs nor leaks.
 *
 * <p><b>Brain basis.</b> Part 03 (brainstem/RAS) §11 L169-177 — arousal (level), awareness (content) and OUTPUT
 * (the ability to respond) are three separate axes and "each case needs its own detection and handling": a content
 * faculty that fails or errors must be contained so the OUTPUT axis survives (the turn still speaks, degraded). The
 * offline-degradation invariant (§E.1) requires every model-backed path to fall back to today's keyword behaviour
 * when the model is unavailable.
 *
 * <p><b>Verify-first.</b> Each check is a deterministic driver over the REAL faculties and their real seams (no
 * mocks of the unit under test). The throwing-embedder containment (increment's genuine fix) was reproduced on the
 * unfixed Vichar first (every method propagated the exception); these guard the fix and the already-present
 * degradation paths against regression.
 */
public class Phase10ChaosTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static Dwar.TurnContext ctx(String g) {
        Vivek.Level lvl = Vivek.classify(g);
        Manas.Mood mood = Manas.read(g);
        return new Dwar.TurnContext(g, false, false, lvl, mood, Dhyaan.salience(g, mood, lvl));
    }
    private static Dwar.Enrichment good() {
        return Dwar.enrichment("good", x -> true, x -> 1.0, x -> Fresh.now("[ctx]", "good", 1.0));
    }

    // ---- 1. The gate contains a throwing faculty: the turn still returns with the healthy context ----
    static void gate_throwingBidDegradesSilent() {
        Dwar.Enrichment boom = Dwar.enrichment("boom", x -> true, x -> 1.0, x -> { throw new RuntimeException("boom"); });
        Dwar.Admit a = Dwar.I.admit(ctx("hello"), List.of(good(), boom), 3, Dwar.ADMIT_THRESHOLD);
        check("p10 gate: a throwing faculty still returns a turn", a != null);
        check("p10 gate: the healthy faculty's context is admitted", a != null && a.context.contains("[ctx]"));
        check("p10 gate: the faulted faculty contributes nothing", a != null && !a.context.contains("boom"));
    }

    // ---- 2. The gate frees the slot of a faculty that produces nothing (absent datum), no crash ----
    static void gate_absentContributionFreesSlot() {
        Dwar.Enrichment empty = Dwar.enrichment("empty", x -> true, x -> 1.0, x -> Fresh.<String>none("empty"));
        Dwar.Admit a = Dwar.I.admit(ctx("hello"), List.of(good(), empty), 3, Dwar.ADMIT_THRESHOLD);
        check("p10 gate: an absent contribution still returns a turn", a != null);
        check("p10 gate: the healthy context survives an absent neighbour", a != null && a.context.contains("[ctx]"));
    }

    // ---- 2b. A STALE datum (past its freshness horizon) is WITHHELD at the gate, never asserted as current
    //          (BRAIN-AUDIT #8 / §B.1 — the relay drops anything outside its validity window). The third fault mode
    //          of the chaos triad: fail / stall / stale. ----
    static void gate_staleDatumIsWithheldNotAsserted() {
        long sensed10sAgo = System.currentTimeMillis() - 10_000;
        Dwar.Enrichment staleSensor = Dwar.enrichment("stale-sensor", x -> true, x -> 1.0,
            x -> Fresh.at("[old-reading]", sensed10sAgo, "sensor", 0.9), 1_000L);   // 1s horizon, datum is 10s old
        Dwar.Admit a = Dwar.I.admit(ctx("hello"), List.of(good(), staleSensor), 3, Dwar.ADMIT_THRESHOLD);
        check("p10 gate: a stale datum is WITHHELD, not asserted as current", a != null && !a.context.contains("[old-reading]"));
        check("p10 gate: the stale contribution is marked 'stale' (not 'admitted')",
              a != null && a.contributions.size() == 2 && "stale".equals(a.contributions.get(1).disposition));
        check("p10 gate: fresh context is still admitted alongside a withheld stale one", a != null && a.context.contains("[ctx]"));
    }

    // ---- 3. Offline degradation: with the embedder UNAVAILABLE every Vichar gate returns its safe fallback, so
    //         callers keep their keyword result and ABSTRACT's de-dup is a no-op (no data loss). (§E.1) ----
    static void semanticLayer_unavailableEmbedderFallsBackCleanly() {
        Function<String, float[]> saved = Vichar.embedder;
        try {
            Vichar.embedder = s -> null;                     // the "unavailable" signal
            Vichar.clearCacheForTest();
            check("p10 vichar/offline: similarity → -1", Vichar.similarity("a river", "a mountain") == -1);
            check("p10 vichar/offline: matches → false", !Vichar.matches("a river", List.of("water body"), 0.6));
            check("p10 vichar/offline: classify → null", Vichar.classify("a river", Map.of("geo", List.of("water body")), 0.6) == null);
            check("p10 vichar/offline: nearest → null", Vichar.nearest("a river", List.of("water body"), 0.6) == null);
            List<String> in = new ArrayList<>(List.of("fact A about rivers", "fact B about rivers"));
            List<String> out = Manthan.semanticDedup(in);
            check("p10 vichar/offline: semanticDedup is a no-op (no fold, no loss)", out.size() == 2);
        } finally { Vichar.embedder = saved; Vichar.clearCacheForTest(); }
    }

    // ---- 4. Error containment (the increment's fix): an embedder that THROWS is contained exactly like
    //         unavailable — the fault never propagates into the answer path. Reproduced on unfixed Vichar first. ----
    static void semanticLayer_throwingEmbedderContained() {
        Function<String, float[]> saved = Vichar.embedder;
        try {
            Vichar.embedder = s -> { throw new RuntimeException("embedder exploded"); };
            Vichar.clearCacheForTest();
            boolean threw = false;
            double sim = 0; Object cls = "x", near = "x"; boolean mat = true; int dedup = -1;
            try {
                sim = Vichar.similarity("a river", "a mountain");
                mat = Vichar.matches("a river", List.of("water body"), 0.6);
                cls = Vichar.classify("a river", Map.of("geo", List.of("water body")), 0.6);
                near = Vichar.nearest("a river", List.of("water body"), 0.6);
                dedup = Manthan.semanticDedup(new ArrayList<>(List.of("a about rivers", "b about rivers"))).size();
            } catch (Throwable t) { threw = true; }
            check("p10 vichar/error: a throwing embedder never propagates", !threw);
            check("p10 vichar/error: similarity degrades to -1", sim == -1);
            check("p10 vichar/error: matches degrades to false", !mat);
            check("p10 vichar/error: classify degrades to null", cls == null);
            check("p10 vichar/error: nearest degrades to null", near == null);
            check("p10 vichar/error: semanticDedup keeps all items (no loss)", dedup == 2);
        } finally { Vichar.embedder = saved; Vichar.clearCacheForTest(); }
    }

    // ---- 4b. The ANSWER PATH itself always returns: an uncaught fault from ANY faculty on the real turn
    //          (planner, grounding, Bodh, Gyan, Nirnay, Samiksha, a reflex…) is contained by VyomEngine.guardTurn
    //          so the OUTPUT axis survives — it degrades to an honest reply instead of propagating a raw exception.
    //          Reproduced first: run() wrapped runInner in try/FINALLY (no catch), so a thrown fault propagated. ----
    static void answerPath_guardContainsAnyFacultyFault() {
        // NOTE: the bodies are anonymous classes, not no-arg lambdas — TestRunner reflects over every static no-arg
        // method on a *Tests class, and a no-arg lambda would be mis-invoked by the harness as if it were a test.
        VyomEngine.TurnBody throwsException = new VyomEngine.TurnBody() { public String run() { throw new RuntimeException("faculty exploded"); } };
        VyomEngine.TurnBody healthy         = new VyomEngine.TurnBody() { public String run() { return "the real answer"; } };
        VyomEngine.TurnBody throwsError     = new VyomEngine.TurnBody() { public String run() { throw new StackOverflowError("deep"); } };

        boolean propagated = false; String out = null;
        try { out = VyomEngine.guardTurn("some goal", throwsException); }
        catch (Throwable t) { propagated = true; }
        check("p10 turn: a thrown faculty fault never propagates out of the turn", !propagated);
        check("p10 turn: the faulted turn degrades to a non-blank honest reply", out != null && !out.isBlank());

        String ok = VyomEngine.guardTurn("x", healthy);
        check("p10 turn: a healthy turn is returned verbatim (parity)", "the real answer".equals(ok));

        // a fatal Error (OOM / StackOverflow) is deliberately NOT swallowed — only Exceptions degrade to a reply
        boolean errorPropagated = false;
        try { VyomEngine.guardTurn("x", throwsError); }
        catch (Throwable t) { errorPropagated = t instanceof Error; }
        check("p10 turn: a fatal Error is NOT swallowed (only Exceptions degrade)", errorPropagated);
    }

    // ---- 4c. Degraded cloud: when the cloud is unavailable (user pinned LOCAL, or no cloud is reachable) the router
    //          degrades to the EMPTY "fall-to-local" signal and never throws — the caller then answers locally. The
    //          production cloud call (CloudModel.ask) already swallows every 429/non-200/exception to "" (reviewed),
    //          and a hypothetical THROWING cloud is backstopped by VyomEngine.guardTurn; CloudModel's private
    //          constructors mean a failing cloud can't be injected in a test, so this pins the offline contract. ----
    static void degradedCloud_unavailableFallsToLocalSignalNoError() throws Exception {
        Path bf = Files.createTempDirectory("vyom-p10-cloud").resolve("brain.txt");
        AiRouter r = new AiRouter(bf);
        boolean threw = false; String localPin = null, noClouds = null;
        List<String> order = List.of("groq", "openrouter", "mistral", "gemini");
        try {
            r.setBrain(AiRouter.Brain.LOCAL);              // cloud pinned OFF
            localPin = r.askClouds("hello", order);
            r.setBrain(AiRouter.Brain.AUTO);               // AUTO but zero clouds registered → nothing reachable
            noClouds = r.askClouds("hello", order);
        } catch (Throwable t) { threw = true; }
        check("p10 cloud: a degraded cloud never throws from the router", !threw);
        check("p10 cloud: LOCAL-pin → empty fall-to-local signal", localPin != null && localPin.isBlank());
        check("p10 cloud: no reachable cloud → empty fall-to-local signal", noClouds != null && noClouds.isBlank());
    }

    // ---- 5. Long run stays bounded: many turns' worth of gate + forward-model work neither throws nor leaks
    //         threads (Part 03 §11 bounded operating point; Phase 10 "long-run counts flat"). ----
    static void longRun_noThreadLeakOrFault() throws Exception {
        Path d = Files.createTempDirectory("vyom-p10-longrun");
        Playbook pb = new Playbook(d.resolve("pb.db"));
        Bhaav b = new Bhaav(System::currentTimeMillis);
        Sanchalan s = new Sanchalan(null, pb, d.resolve("sanchalan"), b);
        List<Dwar.Enrichment> bids = List.of(good(),
            Dwar.enrichment("sometimes", x -> true, x -> 0.5, x -> Fresh.now("[s]", "sometimes", 1.0)));
        // warm up one-time daemons (e.g. Sanchalan's debounced save thread) so they aren't counted as a "leak"
        for (int i = 0; i < 20; i++) {
            Dwar.I.admit(ctx("warm " + i), bids, 3, Dwar.ADMIT_THRESHOLD);
            s.correct(s.compare(s.predict(new Step("web.search", Map.of("q", "x")), null), true, 0));
        }
        int threadsBefore = ManagementFactory.getThreadMXBean().getThreadCount();
        boolean faulted = false;
        try {
            for (int i = 0; i < 500; i++) {
                Dwar.I.admit(ctx("turn " + i), bids, 3, Dwar.ADMIT_THRESHOLD);
                s.correct(s.compare(s.predict(new Step("web.search", Map.of("q", "x" + (i % 7))), null), i % 3 != 0, 0));
            }
        } catch (Throwable t) { faulted = true; }
        int threadsAfter = ManagementFactory.getThreadMXBean().getThreadCount();
        check("p10 longrun: 500 gate+forward-model turns complete without a fault", !faulted);
        check("p10 longrun: thread count stays flat (Δ=" + (threadsAfter - threadsBefore) + " ≤ 8)", threadsAfter - threadsBefore <= 8);
    }
}
