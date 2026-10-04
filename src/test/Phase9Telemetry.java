import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Phase 9 — deterministic OLD-vs-NEW routing capture (BRAIN-ROADMAP §D Phase 9). A cloud session can compile +
 * run the suite but CANNOT run the live app (no cloud keys / Ollama / GUI), so it cannot measure live answer
 * QUALITY on a labelled hard-question set. What it CAN measure, deterministically and off the network, is the
 * routing DECISION that quality rests on: given a labelled hard-question set and a simulated cloud-health
 * scenario, which brains does the pre-Phase-9 FLAT router race, vs the Phase-9 HEALTH-TIERED router? This is the
 * evidence for "route to the best AVAILABLE brain" + "a degraded cloud is detected + routed around, visible",
 * shown side by side. The live quality confirmation is deferred to the Mac checklist in PHASE9-LOG.md.
 *
 * <p>Run (never auto-run by TestRunner — it is a {@code main}, not a {@code *Tests}):
 * <pre>java -cp "build/classes:lib/*:lib/jcef/*" Phase9Telemetry</pre>
 * Pure + read-only: it touches no store, no network — it drives {@link CloudPicker} + {@link CloudRoute} over a
 * fixed health map, exactly the decision {@link AiRouter#resolveCands} makes.
 *
 * <p>Research (§E.1): 06-basal-ganglia.md §11 "arbitrate ... by reliability — use the cache only while it has
 * recently been right"; 11-cingulate-acc.md §11 "abandon [the failing approach] ... replaces fixed retry
 * counts" + mistake #2 "no monitor → silent failures"; 12-prefrontal-cortex.md §11 "explicit selection step".
 */
public class Phase9Telemetry {

    private static final int RACE = 3;   // mirrors AiRouter.RACE_LIMIT

    public static void main(String[] args) {
        System.out.println("=== Phase 9 — cloud routing: FLAT (pre-Phase-9) vs HEALTH-TIERED (shipped) ===\n");
        System.out.println("The labelled hard-question set (each -> CloudPicker.order, the goal-ranked candidates):\n");

        // A labelled HARD-question set — the turns Phase 9 is judged on (hard reasoning / math / science / code).
        String[] hard = {
            "analyze the trade-offs of event sourcing vs a CRUD store and justify carefully",   // HARD reasoning
            "solve this probability problem step by step",                                       // MATH
            "explain the thermodynamics of a heat pump",                                         // SCIENCE
            "refactor this function and debug the off-by-one",                                   // CODE
        };

        // Scenario: the usual sub-second lead (groq) is in a real OUTAGE (DOWN), and the next strong open reasoner
        // (or-deepseek) is DEGRADED (slow but up) — the exact "a provider is failing" case the router must handle.
        // Everything else is healthy/unknown. This is a plausible partial-cloud degradation, not a contrived one.
        Map<String, ModelHealth.Grade> health = new LinkedHashMap<>();
        health.put("groq",        ModelHealth.Grade.DOWN);       // outage
        health.put("or-deepseek", ModelHealth.Grade.DEGRADED);   // slow but up
        // (all other names: unobserved -> UNKNOWN, treated optimistically)

        System.out.println("Simulated health: groq=DOWN (outage), or-deepseek=DEGRADED (slow); all others UNKNOWN.\n");
        System.out.printf("%-56s | %-26s | %-26s | %s%n", "hard turn", "OLD race (flat, !DOWN)", "NEW race (health-tiered)", "NEW cloud-state");
        System.out.println("-".repeat(140));

        int oldHealthyLead = 0, newHealthyLead = 0;
        for (String q : hard) {
            List<String> order = CloudPicker.order(q);
            List<String> oldRace = flatExcludeDown(order, health, RACE);     // pre-Phase-9: raw order, drop DOWN, cap
            List<String> newRace = tieredExcludeDown(order, health, RACE);   // Phase-9: health-tier, drop DOWN, cap
            CloudRoute.Cloud state = CloudRoute.classify(gradesOf(newRace, health));
            if (!oldRace.isEmpty() && isHealthy(oldRace.get(0), health)) oldHealthyLead++;
            if (!newRace.isEmpty() && isHealthy(newRace.get(0), health)) newHealthyLead++;
            System.out.printf("%-56s | %-26s | %-26s | %s%n",
                clip(q, 56), clip(String.join(",", oldRace), 26), clip(String.join(",", newRace), 26), state);
        }

        System.out.println("\nLead-brain health across the set (the brain whose answer the race is most likely to take):");
        System.out.printf("  OLD (flat):          %d/%d hard turns led by a HEALTHY brain%n", oldHealthyLead, hard.length);
        System.out.printf("  NEW (health-tiered): %d/%d hard turns led by a HEALTHY brain%n", newHealthyLead, hard.length);
        System.out.println("  -> Phase 9 routes the HARD turns to the best AVAILABLE brain; the degraded/dead lead is de-ranked,\n"
            + "     not raced first. Same candidate SET, better ORDER — quality steered by reliability (06 §11 / 11 §11).");

        // The no-silent-failure case: ALL candidates degraded/down -> the path is still classified + reported.
        System.out.println("\n=== No silent failure: an all-degraded / all-dead roster is DETECTED, not a silent local stall ===\n");
        Map<String, ModelHealth.Grade> allSlow = new LinkedHashMap<>();
        Map<String, ModelHealth.Grade> allDead = new LinkedHashMap<>();
        List<String> probe = CloudPicker.order(hard[0]).subList(0, Math.min(RACE, CloudPicker.order(hard[0]).size()));
        for (String n : probe) { allSlow.put(n, ModelHealth.Grade.DEGRADED); allDead.put(n, ModelHealth.Grade.DOWN); }
        List<String> slowRace = tieredExcludeDown(probe, allSlow, RACE);
        CloudRoute.Cloud slowState = CloudRoute.classify(gradesOf(slowRace, allSlow));
        CloudRoute.Cloud deadState = CloudRoute.classify(gradesOf(List.of(), allDead));   // all DOWN -> excluded -> empty -> DOWN
        System.out.println("  all-DEGRADED roster -> state=" + slowState + "  LAP: " + CloudRoute.reason(slowState, slowRace, probe.size()));
        System.out.println("  all-DOWN     roster -> state=" + deadState + "  LAP: " + CloudRoute.reason(deadState, List.of(), probe.size()));
        System.out.println("  -> a degraded path still answers (flagged DEGRADED); a dead path is DOWN + '-> local', so the");
        System.out.println("     fall-through is a reported event, not the silent 75s stall of 11-cingulate-acc.md §11 mistake #2.");

        // Parity: with no watchdog (health == null / all UNKNOWN) NEW == OLD == the raw goal order.
        System.out.println("\n=== Parity: no watchdog (offline / un-instrumented) -> NEW routing == pre-Phase-9 ===\n");
        boolean parity = true;
        for (String q : hard) {
            List<String> order = CloudPicker.order(q);
            List<String> old = flatExcludeDown(order, Map.of(), RACE);
            List<String> neu = tieredExcludeDown(order, Map.of(), RACE);
            if (!old.equals(neu)) { parity = false; break; }
        }
        System.out.println("  all-UNKNOWN grade -> NEW race list == OLD race list on every hard turn: " + parity
            + "  (CloudRoute.tier is the identity -> byte-parity, the invariant that keeps the no-health path unchanged)");
    }

    // --- the two routers, emulated purely from a name->grade map (exactly AiRouter.resolveCands' logic) ---

    /** PRE-PHASE-9: walk the raw goal order, drop only models graded DOWN (the old binary usable()), cap at RACE. */
    private static List<String> flatExcludeDown(List<String> order, Map<String, ModelHealth.Grade> h, int cap) {
        List<String> out = new ArrayList<>();
        for (String n : order) { if (out.size() >= cap) break; if (grade(n, h) != ModelHealth.Grade.DOWN) out.add(n); }
        return out;
    }

    /** PHASE-9: health-tier the order first (UP > UNKNOWN > DEGRADED > DOWN), THEN drop DOWN, cap at RACE. */
    private static List<String> tieredExcludeDown(List<String> order, Map<String, ModelHealth.Grade> h, int cap) {
        List<String> out = new ArrayList<>();
        for (String n : CloudRoute.tier(order, x -> grade(x, h))) {
            if (out.size() >= cap) break;
            if (grade(n, h) != ModelHealth.Grade.DOWN) out.add(n);
        }
        return out;
    }

    private static List<ModelHealth.Grade> gradesOf(List<String> names, Map<String, ModelHealth.Grade> h) {
        List<ModelHealth.Grade> gs = new ArrayList<>();
        for (String n : names) gs.add(grade(n, h));
        return gs;
    }
    private static ModelHealth.Grade grade(String name, Map<String, ModelHealth.Grade> h) {
        return h.getOrDefault(name, ModelHealth.Grade.UNKNOWN);
    }
    private static boolean isHealthy(String name, Map<String, ModelHealth.Grade> h) {
        ModelHealth.Grade g = grade(name, h);
        return g == ModelHealth.Grade.UP || g == ModelHealth.Grade.UNKNOWN;
    }
    private static String clip(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 1) + "…"; }
}
