import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * CloudRoute (BRAIN-ROADMAP §D Phase 9 — "Quality: the engine + the online/cloud path") — the pure, static,
 * network-free core of goal-aware + HEALTH-aware cloud routing. It decides WHICH keyed cloud brains the router
 * should race for a turn, in what order, and classifies the cloud path's state so a degraded or dead path is a
 * DETECTED, reportable event instead of a silent fall-through to the slow local tier.
 *
 * <p><b>Why this exists (the Phase-9 gap).</b> {@link CloudPicker} already ranks models by GOAL (a strong
 * reasoner for a hard turn, a fast one for chit-chat). But the router's only health signal was the binary
 * {@link ModelHealth#usable} (DOWN or not), so a slow/degraded cloud read exactly the same as a fast healthy
 * one and was raced flat — "route to the best AVAILABLE brain" was not actually honoured, and when every cloud
 * was degraded the race just stalled and fell through to the local tier with nothing logged. That silent
 * fall-through is the exact anti-pattern the research names.
 *
 * <p><b>Research grounding (docs/brain-research, §E.1 — research-grounded, never invented).</b>
 * <ul>
 *   <li><b>Route around the failing path by reliability.</b> 06-basal-ganglia.md §11 (SOFTWARE-REPLICATION
 *       NOTES): "Arbitrate cached vs deliberate <b>by reliability</b> (Daw 2005). <b>Use the cache only while it
 *       has recently been right in this context.</b>" — prefer the recently-healthy brain; a degraded one is
 *       de-ranked, a dead one dropped. Also §11 "Selection should <b>release one and inhibit the rest</b>".</li>
 *   <li><b>Abandon a failing approach, don't retry blindly.</b> 11-cingulate-acc.md §11 (whose header reads
 *       "blueprint for Nirnay, Samiksha, Bodh and <b>Powertrain routing</b>"): "Accumulate evidence that the
 *       current approach is failing ... <b>Abandon it at a threshold that rises with switching cost</b> ... This
 *       <b>replaces fixed retry counts</b>." (Hayden 2011). The watchdog's DOWN/DEGRADED grade IS that
 *       accumulated evidence; tiering is the abandon-by-threshold.</li>
 *   <li><b>No silent failure.</b> 11-cingulate-acc.md §11 "Common mistakes when simplifying" #2:
 *       "<b>Checking nothing. No conflict/error monitor → silent failures.</b>" {@link Cloud#DOWN} makes the
 *       dead-cloud case an explicit, LAP-visible classification — the two-stage ERN/Pe "deliberate
 *       acknowledgement, a report" rather than a swallowed stall.</li>
 *   <li><b>Selection among competitors on one scale.</b> 12-prefrontal-cortex.md §11: "Selection among
 *       competitors (left IFG) — run an <b>explicit selection step</b>. Don't concatenate everything"; "Value in
 *       a common currency (OFC) — score candidate actions on <b>one comparable scale</b>." Goal-rank (quality)
 *       and health-grade (reliability) are composed into one explicit ordering.</li>
 * </ul>
 *
 * <p>Every method is pure + static, so the whole decision is unit-tested off the network (Phase9Tests). The
 * one reversibility knob lives in the router ({@code VYOM_ROUTE_HEALTH_TIERS}); here, {@link #tier} is the
 * IDENTITY of its input whenever every grade is UNKNOWN (no watchdog / offline), which is what keeps the
 * no-health path byte-parity with pre-Phase-9 behaviour.
 */
public final class CloudRoute {
    private CloudRoute() {}

    /**
     * The cloud-path's health for THIS turn, surfaced on the LAP line (route=cloud=…). HEALTHY: a trustworthy
     * brain (UP or never-observed) is in the race. DEGRADED: the only brains left are slow-but-up — answered,
     * but routed through a degraded path (logged). DOWN: no cloud was selectable (every keyed model cooling or
     * graded DOWN) — the one case where the fall-through to the local tier MUST be reported, not silent.
     */
    public enum Cloud { HEALTHY, DEGRADED, DOWN }

    /**
     * Stable health-tiering of a goal-ranked name order: bucket by {@link ModelHealth.Grade}
     * (UP, UNKNOWN, DEGRADED, DOWN) and concatenate, preserving the GOAL order within each tier. So a healthy
     * brain is always preferred over a slow one, a slow one over a dead one, and among equals the quality rank
     * (CloudPicker's goal order) still decides — quality and reliability composed, not one overriding the other.
     *
     * <p>Pure + static. When {@code grade} is null, or every name grades UNKNOWN (no watchdog set / offline),
     * the result is the IDENTITY of {@code order} — the property that makes the no-health router path
     * byte-parity with pre-Phase-9.
     */
    public static List<String> tier(List<String> order, Function<String, ModelHealth.Grade> grade) {
        if (order == null) return List.of();
        if (grade == null || order.size() < 2) return order;
        int tiers = ModelHealth.Grade.values().length;      // 4
        List<List<String>> buckets = new ArrayList<>(tiers);
        for (int i = 0; i < tiers; i++) buckets.add(new ArrayList<>());
        boolean reordered = false;
        int lastOrdinal = -1;
        for (String name : order) {
            ModelHealth.Grade g = grade.apply(name);
            if (g == null) g = ModelHealth.Grade.UNKNOWN;
            if (g.ordinal() < lastOrdinal) reordered = true;  // a later name outranks an earlier one -> order changes
            lastOrdinal = g.ordinal();
            buckets.get(g.ordinal()).add(name);
        }
        if (!reordered) return order;                        // already in tier order (incl. the all-UNKNOWN case) -> identity
        List<String> out = new ArrayList<>(order.size());
        for (List<String> b : buckets) out.addAll(b);
        return out;
    }

    /**
     * Classify the cloud path from the grades of the models actually SELECTED to race. HEALTHY if any is
     * UP/UNKNOWN; DEGRADED if the only ones selected are slow (DEGRADED); DOWN if nothing was selected (empty)
     * or every selected model is DOWN. This is what the router hands to the LAP so the chosen path is observable.
     */
    public static Cloud classify(List<ModelHealth.Grade> gradesOfSelected) {
        if (gradesOfSelected == null || gradesOfSelected.isEmpty()) return Cloud.DOWN;
        boolean anyHealthy = false, anyDegraded = false;
        for (ModelHealth.Grade g : gradesOfSelected) {
            if (g == ModelHealth.Grade.UP || g == ModelHealth.Grade.UNKNOWN) anyHealthy = true;
            else if (g == ModelHealth.Grade.DEGRADED) anyDegraded = true;
        }
        if (anyHealthy)  return Cloud.HEALTHY;
        if (anyDegraded) return Cloud.DEGRADED;
        return Cloud.DOWN;   // all selected models graded DOWN
    }

    /**
     * Compact, LAP-ready reason string. {@code keyed} is how many cloud models are keyed at all, so a benign
     * "no cloud configured" (0 keyed, offline-by-config) reads differently from a real outage (N keyed, 0
     * usable → the reportable failure). Never throws; purely a human-readable annotation of {@link #classify}.
     */
    public static String reason(Cloud state, List<String> selected, int keyed) {
        int n = selected == null ? 0 : selected.size();
        switch (state) {
            case HEALTHY:
                return "cloud=HEALTHY racing=" + n + (selected == null || selected.isEmpty() ? "" : " " + join(selected));
            case DEGRADED:
                return "cloud=DEGRADED all-slow racing=" + n + (selected == null || selected.isEmpty() ? "" : " " + join(selected));
            default:   // DOWN
                return keyed == 0
                     ? "cloud=DOWN no-cloud-keyed -> local"
                     : "cloud=DOWN " + keyed + " keyed/0 usable -> local";
        }
    }

    private static String join(List<String> xs) {
        StringBuilder b = new StringBuilder();
        for (String x : xs) { if (b.length() > 0) b.append(','); b.append(x); }
        return b.toString();
    }
}
