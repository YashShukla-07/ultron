import java.util.List;

/**
 * Phase 9 — Quality: the engine + the online/cloud path (BRAIN-ROADMAP §D Phase 9). The one lever wiring can't
 * move is raw answer QUALITY on hard turns; the lever Phase 9 CAN move is making the cloud path RELIABLE — route
 * to the best AVAILABLE brain, route AROUND a degraded/failing one, and never let a dead cloud be a SILENT
 * fall-through to the slow local tier. This file PINS the deterministic, network-free core of that routing
 * decision ({@link CloudRoute}), the richer health grade ({@link ModelHealth.Grade} + {@link Prahari#grade}),
 * the router's exposed route decision ({@link AiRouter#lastRouteReason}), and the LAP visibility seam
 * ({@link Lap#route}), so a later edit that broke parity, dropped the health tiering, or re-hid the dead-cloud
 * case fails the suite.
 *
 * <p><b>Research grounding (§E.1 — research-grounded, never invented).</b> Each check traces to a SPECIFIC
 * claim in docs/brain-research:
 * <ul>
 *   <li>Route around the failing path by reliability — 06-basal-ganglia.md §11 "arbitrate ... by reliability —
 *       use the cache only while it has recently been right in this context" (Daw 2005); "release one and
 *       inhibit the rest".</li>
 *   <li>Abandon a failing approach, replace fixed retries — 11-cingulate-acc.md §11 "abandon it at a threshold
 *       that rises with switching cost ... replaces fixed retry counts" (Hayden 2011).</li>
 *   <li>No silent failure — 11-cingulate-acc.md §11 common mistake #2 "Checking nothing ... → silent failures";
 *       two-stage error handling "deliberate acknowledgement, a report".</li>
 *   <li>Explicit selection among competitors on one scale — 12-prefrontal-cortex.md §11 "run an explicit
 *       selection step"; "score candidate actions on one comparable scale".</li>
 * </ul>
 * The live answer-QUALITY confirmation on a labelled hard-question set needs a running engine (cloud/Ollama)
 * and is deferred to the Mac checklist in docs/brain-research/PHASE9-LOG.md; here everything is deterministic.
 *
 * <p>Runs with no {@code VYOM_*} set, so these assert the shipped Phase-9 defaults (health tiering ON).
 */
public class Phase9Tests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    // A minimal ModelHealth that implements ONLY the pre-Phase-9 contract (usable/observe) and inherits the
    // default grade() — proves backward-compat + offline degradation: any old watchdog keeps working, grade
    // falls out of usable() with no finer signal invented.
    private static final class BinaryHealth implements ModelHealth {
        private final java.util.Set<String> down;
        BinaryHealth(String... downNames) { this.down = java.util.Set.of(downNames); }
        public boolean usable(String model) { return !down.contains(model); }
        public void observe(String model, boolean ok, long latencyMs) { }
    }

    // ===================================================================================================
    // CloudRoute.tier — PARITY: with no finer health signal the goal order is untouched (byte-parity with
    //   pre-Phase-9). This is the property that keeps the whole router's no-health path identical to before.
    //   Research: the tiering only COMPOSES reliability onto quality; absent reliability data, quality stands.
    // ===================================================================================================
    public static void tier_parity_when_no_health_signal() {
        List<String> order = List.of("groq", "gemini-3.8", "mistral-small", "or-lightning");
        // null grade fn -> identity (same reference: no allocation, no reorder).
        check("phase9: tier(null grade) is the identity of the goal order (parity)",
              CloudRoute.tier(order, null) == order);
        // every name UNKNOWN (never-observed watchdog) -> identity (same reference).
        check("phase9: tier(all-UNKNOWN) is the identity of the goal order (parity)",
              CloudRoute.tier(order, n -> ModelHealth.Grade.UNKNOWN) == order);
        // a null grade for a name is treated as UNKNOWN, not a crash, and still identity here.
        check("phase9: tier(grade->null) degrades to UNKNOWN, stays identity (never throws)",
              CloudRoute.tier(order, n -> null) == order);
        // empty / single-element orders are returned as-is.
        check("phase9: tier(empty) == empty", CloudRoute.tier(List.of(), n -> ModelHealth.Grade.DOWN).isEmpty());
        check("phase9: tier(singleton) is identity",
              CloudRoute.tier(List.of("groq"), n -> ModelHealth.Grade.DOWN).equals(List.of("groq")));
        check("phase9: tier(null order) -> empty (never NPE)", CloudRoute.tier(null, n -> ModelHealth.Grade.UP).isEmpty());
    }

    // ===================================================================================================
    // CloudRoute.tier — ORDERING: route TO the healthy brain, AROUND the failing one. UP first, then
    //   never-observed (optimistic), then DEGRADED (slow), then DOWN (dead) last — goal order preserved WITHIN
    //   each tier. Research: 06-basal-ganglia.md §11 "arbitrate ... by reliability"; 11 §11 "abandon ... the
    //   failing approach". This is the health-aware "route to the best AVAILABLE brain" deliverable.
    // ===================================================================================================
    public static void tier_prefers_healthy_then_degrades_then_dead() {
        // goal order is deliberately WORST-first so only health reordering can fix it.
        List<String> goal = List.of("dead", "slow", "fast", "fresh");
        java.util.Map<String, ModelHealth.Grade> g = java.util.Map.of(
            "dead",  ModelHealth.Grade.DOWN,
            "slow",  ModelHealth.Grade.DEGRADED,
            "fast",  ModelHealth.Grade.UP,
            "fresh", ModelHealth.Grade.UNKNOWN);
        List<String> tiered = CloudRoute.tier(goal, g::get);
        check("phase9: tier routes UP first, then UNKNOWN, then DEGRADED, then DOWN last",
              tiered.equals(List.of("fast", "fresh", "slow", "dead")));
        // within one tier, the GOAL order is preserved (quality still decides among equals).
        List<String> twoUp = List.of("b", "a", "c");   // all UP
        check("phase9: within a tier the goal order is preserved (quality among equals)",
              CloudRoute.tier(twoUp, n -> ModelHealth.Grade.UP).equals(List.of("b", "a", "c")));
        // a DEGRADED-but-reachable model is DE-RANKED below a healthy one, not dropped (still a fallback).
        List<String> mix = List.of("slow", "ok");
        check("phase9: a degraded model is de-ranked below a healthy one, not dropped",
              CloudRoute.tier(mix, n -> n.equals("slow") ? ModelHealth.Grade.DEGRADED : ModelHealth.Grade.UP)
                  .equals(List.of("ok", "slow")));
    }

    // ===================================================================================================
    // CloudRoute.classify + reason — NO SILENT FAILURE. The cloud-path state is an explicit, LAP-visible
    //   classification; an all-dead path is DOWN and its reason says "-> local", so the fall-through is a
    //   DETECTED, reported event. Research: 11-cingulate-acc.md §11 mistake #2 "no monitor → silent failures";
    //   two-stage handling "a report".
    // ===================================================================================================
    public static void classify_is_explicit_never_silent() {
        // any UP/UNKNOWN in the raced set -> HEALTHY.
        check("phase9: classify HEALTHY when a trustworthy brain is racing (UP present)",
              CloudRoute.classify(List.of(ModelHealth.Grade.DEGRADED, ModelHealth.Grade.UP)) == CloudRoute.Cloud.HEALTHY);
        check("phase9: classify HEALTHY when an un-observed brain is racing (UNKNOWN present)",
              CloudRoute.classify(List.of(ModelHealth.Grade.UNKNOWN)) == CloudRoute.Cloud.HEALTHY);
        // only slow brains left -> DEGRADED (answered, but routed through a degraded path, logged).
        check("phase9: classify DEGRADED when the only brains racing are slow",
              CloudRoute.classify(List.of(ModelHealth.Grade.DEGRADED, ModelHealth.Grade.DEGRADED)) == CloudRoute.Cloud.DEGRADED);
        // nothing selectable, or everything dead -> DOWN (the reportable case).
        check("phase9: classify DOWN when nothing is selectable (empty)",
              CloudRoute.classify(List.of()) == CloudRoute.Cloud.DOWN);
        check("phase9: classify DOWN when every selected brain is dead",
              CloudRoute.classify(List.of(ModelHealth.Grade.DOWN, ModelHealth.Grade.DOWN)) == CloudRoute.Cloud.DOWN);
        check("phase9: classify(null) -> DOWN (never NPE)", CloudRoute.classify(null) == CloudRoute.Cloud.DOWN);

        // reason strings: a real outage (N keyed, 0 usable) reads differently from a benign local-only box.
        String outage = CloudRoute.reason(CloudRoute.Cloud.DOWN, List.of(), 5);
        check("phase9: DOWN-with-keys reason names the outage + the local fall-through",
              outage.contains("5 keyed/0 usable") && outage.contains("-> local"));
        String noCloud = CloudRoute.reason(CloudRoute.Cloud.DOWN, List.of(), 0);
        check("phase9: DOWN-no-key reason is the benign 'no-cloud-keyed' case",
              noCloud.contains("no-cloud-keyed") && noCloud.contains("-> local"));
        check("phase9: HEALTHY reason names the racing models",
              CloudRoute.reason(CloudRoute.Cloud.HEALTHY, List.of("groq", "gemini"), 5).contains("cloud=HEALTHY")
                  && CloudRoute.reason(CloudRoute.Cloud.HEALTHY, List.of("groq", "gemini"), 5).contains("groq,gemini"));
        check("phase9: DEGRADED reason is flagged all-slow",
              CloudRoute.reason(CloudRoute.Cloud.DEGRADED, List.of("slow"), 5).contains("cloud=DEGRADED all-slow"));
    }

    // ===================================================================================================
    // ModelHealth.grade — DEFAULT (backward-compat + offline degradation). A watchdog that implements only the
    //   old binary contract still works: grade falls out of usable() with no neuroscience invented. §E.1 +
    //   invariant "offline degradation preserved".
    // ===================================================================================================
    public static void default_grade_derives_from_usable() {
        ModelHealth h = new BinaryHealth("deadModel");
        check("phase9: default grade(usable) -> UNKNOWN (optimistic, no finer signal)",
              h.grade("anyLiveModel") == ModelHealth.Grade.UNKNOWN);
        check("phase9: default grade(!usable) -> DOWN",
              h.grade("deadModel") == ModelHealth.Grade.DOWN);
        // a binary watchdog never fabricates UP/DEGRADED — only the real watchdog (Prahari) distinguishes those.
        check("phase9: default grade never fabricates UP (that needs real state)",
              h.grade("anyLiveModel") != ModelHealth.Grade.UP);
        // tiering through a binary watchdog still de-ranks the dead model below the live ones.
        List<String> tiered = CloudRoute.tier(List.of("deadModel", "liveA", "liveB"), h::grade);
        check("phase9: a binary watchdog still routes around its DOWN model",
              tiered.equals(List.of("liveA", "liveB", "deadModel")));
    }

    // ===================================================================================================
    // Prahari.grade — the REAL watchdog maps its tri-state health (UP/DEGRADED/DOWN) onto the routing grade, so
    //   the router can prefer a fast brain over a slow one. Driven purely through observe() (no network, no
    //   daemon). Research: 06-basal-ganglia.md §11 reliability arbitration; the DEGRADED/DOWN hysteresis is the
    //   accumulated "evidence the approach is failing" of 11 §11.
    // ===================================================================================================
    public static void prahari_grade_maps_tristate_health() {
        Prahari p = new Prahari(new AiRouter(tmpBrain()));
        check("phase9: Prahari grade(unobserved) -> UNKNOWN (optimistic start)",
              p.grade("never-seen") == ModelHealth.Grade.UNKNOWN && p.usable("never-seen"));

        // a fast success -> UP.
        p.observe("fast", true, 100);
        check("phase9: Prahari grade(fast ok) -> UP", p.grade("fast") == ModelHealth.Grade.UP);
        check("phase9: a healthy model is usable", p.usable("fast"));

        // a slow-but-up success -> DEGRADED (ema over the slow threshold, Part 03 §11 hysteresis).
        p.observe("slow", true, 30_000);
        check("phase9: Prahari grade(slow ok) -> DEGRADED (slow but up)", p.grade("slow") == ModelHealth.Grade.DEGRADED);
        check("phase9: a degraded model is STILL usable (slow != dead)", p.usable("slow"));

        // three REAL failures -> DOWN (the anti-flap FAIL_THRESHOLD).
        p.observe("dead", false, 0);
        p.observe("dead", false, 0);
        check("phase9: two fails is not yet DOWN (anti-flap)", p.grade("dead") != ModelHealth.Grade.DOWN);
        p.observe("dead", false, 0);
        check("phase9: Prahari grade(3 fails) -> DOWN", p.grade("dead") == ModelHealth.Grade.DOWN);
        check("phase9: a DOWN model is not usable (grade/usable consistent)", !p.usable("dead"));

        // the whole roster tiered by the live watchdog: healthy, then slow, then dead last.
        List<String> tiered = CloudRoute.tier(List.of("dead", "slow", "fast"), p::grade);
        check("phase9: Prahari-graded tiering routes fast > slow > dead",
              tiered.equals(List.of("fast", "slow", "dead")));
    }

    // ===================================================================================================
    // AiRouter — the route decision is RECORDED + exposed, and a dead/absent cloud is never silent. A router
    //   with no clouds keyed records the benign 'no-cloud-keyed' decision (and still returns "" so the caller
    //   falls back locally). A LOCAL pin short-circuits before any routing. No network touched.
    // ===================================================================================================
    public static void router_records_route_and_falls_back_cleanly() {
        AiRouter r = new AiRouter(tmpBrain());   // AUTO by default, zero clouds added
        String out = r.askCloudsRace("q", List.of("groq", "gemini"));
        check("phase9: no cloud keyed -> askCloudsRace returns '' (caller falls back local)", out.isEmpty());
        check("phase9: the no-cloud route decision is RECORDED, not silent",
              r.lastRouteReason().contains("cloud=DOWN") && r.lastRouteReason().contains("no-cloud-keyed"));

        // a LOCAL pin is answered on-device by choice: it short-circuits BEFORE routing, so the recorded reason
        // does not change (no spurious DOWN alarm for a deliberate local answer).
        AiRouter local = new AiRouter(tmpBrain());
        local.setBrain(AiRouter.Brain.LOCAL);
        String before = local.lastRouteReason();
        String lr = local.askCloudsRace("q", List.of("groq"));
        check("phase9: LOCAL pin -> askCloudsRace '' and no routing attempted", lr.isEmpty());
        check("phase9: LOCAL pin leaves the route decision untouched (no false alarm)",
              local.lastRouteReason().equals(before));
    }

    // ===================================================================================================
    // Lap — the route decision is VISIBLE on the LAP line (acceptance: "a degraded cloud is detected + routed
    //   around, visible in LAP"), consumed ONCE like the other trace seams (a later same-thread ask does not
    //   re-emit it).
    // ===================================================================================================
    public static void lap_shows_route_token_consumed_once() {
        java.io.PrintStream realOut = System.out;
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        try {
            System.setOut(new java.io.PrintStream(buf, true));
            Lap l1 = new Lap(FastRouter.Complexity.COMPLEX);
            Lap.route("cloud=DEGRADED all-slow racing=2 slow-a,slow-b");
            l1.won("cloud-race", "slow-a");
            l1.emit(true);
            // a second turn on the SAME thread with no route set must NOT re-emit the first turn's token.
            Lap l2 = new Lap(FastRouter.Complexity.SIMPLE);
            l2.won("fast:8000", "vyom-fast:3b");
            l2.emit(true);
        } finally {
            System.setOut(realOut);
        }
        String[] lines = buf.toString().split("\\R");
        String lap1 = firstContaining(lines, "model=slow-a");
        String lap2 = firstContaining(lines, "model=vyom-fast:3b");
        check("phase9: the LAP line shows the route token (visible in LAP)",
              lap1 != null && lap1.contains("route=cloud=DEGRADED all-slow"));
        check("phase9: the route token is consumed ONCE (not re-emitted next turn)",
              lap2 != null && !lap2.contains("route="));
    }

    // ---- helpers (parameterised, so TestRunner's 0-arg reflection never invokes them as tests) ----
    private static java.nio.file.Path tmpBrain() {
        try { return java.nio.file.Files.createTempFile("vyom-phase9-brain", ".txt"); }
        catch (Exception e) { return java.nio.file.Paths.get(System.getProperty("java.io.tmpdir"), "vyom-phase9-brain.txt"); }
    }
    private static String firstContaining(String[] lines, String needle) {
        for (String s : lines) if (s.contains(needle)) return s;
        return null;
    }
}
