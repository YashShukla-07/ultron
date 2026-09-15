import java.util.ArrayList;
import java.util.List;

/**
 * Hetu (हेतु - "cause, reason, motive") - the Causal faculty: reading the LEAD-UP to something from Vyom's own
 * activity timeline. "What led to X?" / "what was I doing before that?" - Hetu walks back through the recorded
 * activity to the run of things that came just before, and lays them out in the order they happened.
 *
 * Deliberately HONEST about the limits of causation: correlation over a timeline is a lead-up, NOT a proven cause,
 * so Hetu only ever presents the SEQUENCE ("A → B → X, in that order") with an explicit caveat that it's context,
 * not a claimed cause. It never asserts "Y caused X". Pure + static over an ordered list of activity labels
 * (newest-first, as {@link Timeline#recent} gives), so it is fully unit-testable and touches no I/O itself.
 */
public final class Hetu {

    private Hetu() {}

    /**
     * The lead-up chain ending at a target activity, oldest→newest. Input is newest-first. When {@code target}
     * is given, the chain is anchored at the most recent activity whose label contains it (else empty); with no
     * target it anchors at the latest activity. Consecutive repeats of the same activity collapse to one, and at
     * most {@code maxSteps} lead-up entries precede the anchor. Pure.
     */
    static List<String> leadUp(List<String> newestFirst, String target, int maxSteps) {
        List<String> out = new ArrayList<>();
        if (newestFirst == null || newestFirst.isEmpty() || maxSteps < 0) return out;

        int anchor = 0;
        if (target != null && !target.isBlank()) {
            String t = target.toLowerCase().strip();
            anchor = -1;
            for (int i = 0; i < newestFirst.size(); i++) {
                String e = newestFirst.get(i);
                if (e != null && e.toLowerCase().contains(t)) { anchor = i; break; }
            }
            if (anchor < 0) return out;   // nothing in the timeline matches the target
        }

        // Walk from the anchor toward OLDER entries (increasing index), collecting distinct labels: the anchor
        // plus up to maxSteps that preceded it. Built newest→oldest here, reversed to oldest→newest at the end.
        List<String> back = new ArrayList<>();
        String last = null;
        for (int i = anchor; i < newestFirst.size() && back.size() <= maxSteps; i++) {
            String e = clean(newestFirst.get(i));
            if (e.isEmpty() || e.equalsIgnoreCase(last)) continue;   // skip blanks + consecutive repeats
            back.add(e);
            last = e;
        }
        for (int i = back.size() - 1; i >= 0; i--) out.add(back.get(i));
        return out;
    }

    /**
     * A hedged, plain-English rendering of a lead-up chain (oldest→newest), or "" when there's no real lead-up
     * (fewer than two distinct activities). Never claims causation.
     */
    static String phrase(List<String> chainOldestToNewest) {
        if (chainOldestToNewest == null || chainOldestToNewest.size() < 2) return "";
        String target = chainOldestToNewest.get(chainOldestToNewest.size() - 1);
        return "Leading up to \"" + target + "\":\n  " + String.join("  →  ", chainOldestToNewest)
             + "\n(That's the order it happened in — context, not necessarily the cause.)";
    }

    /** convenience: the hedged lead-up for a target (or the latest activity), straight from a newest-first list. */
    public static String explain(List<String> newestFirst, String target, int maxSteps) {
        return phrase(leadUp(newestFirst, target, maxSteps));
    }

    private static String clean(String s) {
        if (s == null) return "";
        return s.replace('\n', ' ').replace('\t', ' ').strip();
    }
}
