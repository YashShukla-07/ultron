import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Yukti (युक्ति - "skilful method / strategy") - the plan SCHEDULER. It turns a flat plan into ordered execution
 * WAVES that maximise parallelism: all independent read-only steps run together, even when a dependent step sits
 * between them (which the old consecutive-only grouping could not do).
 *
 * Soundness is preserved by two rules, so a scheduled run gives exactly the result a sequential one would:
 *   1. DATA deps - a step that references {@code ${n}} runs in a LATER wave than step n, so its input is ready.
 *   2. WRITE barriers - any step whose tool is NOT a stateless read is a hard barrier: everything before it is in
 *      an earlier wave and everything after in a later one. This keeps write ordering, and guarantees a read that
 *      follows a write (even without an explicit ${n} link) still sees the write.
 * A plain dependent-READ is not a barrier - it only waits for its data - so independent reads can overtake it.
 *
 * Pure + static (no I/O, no engine state), so the scheduling is fully unit-testable; {@code ${n}} indices in a
 * plan are 1-based (step n), which {@link #refs} maps to 0-based plan positions.
 */
public final class Yukti {

    private Yukti() {}

    private static final Pattern REF = Pattern.compile("\\$\\{(\\d+)\\}");

    /**
     * The wave (0-based level) each step runs in. {@code parallelEligible} = a stateless read with no ${n} (may
     * share a wave); {@code barrier} = a tool that is not a stateless read (a hard ordering barrier). Pure.
     */
    public static int[] schedule(List<Step> plan, Predicate<Step> parallelEligible, Predicate<Step> barrier) {
        int n = (plan == null) ? 0 : plan.size();
        int[] wave = new int[n];
        int barrierFloor = 0;   // the earliest wave a step after the last barrier may occupy
        int maxWave = -1;
        for (int i = 0; i < n; i++) {
            Step s = plan.get(i);
            int depWave = -1;
            for (int m : refs(s)) if (m >= 0 && m < i) depWave = Math.max(depWave, wave[m]);   // only real back-refs
            int minWave = Math.max(barrierFloor, depWave + 1);

            if (barrier.test(s)) {
                wave[i] = Math.max(minWave, maxWave + 1);   // strictly after everything scheduled so far
                barrierFloor = wave[i] + 1;                 // and nothing may share or precede it afterwards
            } else if (parallelEligible.test(s)) {
                wave[i] = barrierFloor;                      // join the open parallel wave (no deps by definition)
            } else {
                wave[i] = minWave;                           // dependent read: after its data, but not a barrier
            }
            maxWave = Math.max(maxWave, wave[i]);
        }
        return wave;
    }

    /** The execution waves as ordered lists of 0-based plan indices (empty levels dropped). Pure. */
    public static List<List<Integer>> waves(List<Step> plan, Predicate<Step> parallelEligible, Predicate<Step> barrier) {
        int[] w = schedule(plan, parallelEligible, barrier);
        int max = -1;
        for (int x : w) max = Math.max(max, x);
        List<List<Integer>> out = new ArrayList<>();
        for (int level = 0; level <= max; level++) {
            List<Integer> wave = new ArrayList<>();
            for (int i = 0; i < w.length; i++) if (w[i] == level) wave.add(i);
            if (!wave.isEmpty()) out.add(wave);
        }
        return out;
    }

    /** The 0-based plan positions a step's args reference via ${n} (n is 1-based). Pure + static. */
    static List<Integer> refs(Step s) {
        List<Integer> out = new ArrayList<>();
        if (s == null || s.args() == null) return out;
        Matcher mt = REF.matcher(String.valueOf(s.args()));
        while (mt.find()) {
            try { out.add(Integer.parseInt(mt.group(1)) - 1); } catch (NumberFormatException ignored) {}
        }
        return out;
    }
}
