import java.util.List;

/**
 * Words - boundary-aware keyword matching. The whole faculty layer (Manas, Ahamkara, Grounding, Knowledge,
 * Vivek) used to test intent with plain substring {@code contains}, which silently misfires: "ugh" matched
 * inside "through", "war" inside "toward", "now" inside "known". {@link #has} matches a needle only when it
 * sits on WORD boundaries, killing that entire class of bug in one place.
 *
 * A boundary is required only on an edge where the needle itself is alphanumeric - so a punctuation cue like
 * "!!!" still matches "now!!!", and a spaced phrase like " vs " or "trade off" still matches naturally, while
 * a plain word like "now" no longer matches "known". Pure + static, allocation-free, fully unit-testable.
 */
public final class Words {

    private Words() {}

    /** true when {@code needle} occurs in {@code hay} on word boundaries (both lowercased by the caller). */
    public static boolean has(String hay, String needle) {
        if (hay == null || needle == null || needle.isEmpty()) return false;
        int nlen = needle.length();
        boolean leftBoundary  = isWordChar(needle.charAt(0));
        boolean rightBoundary = isWordChar(needle.charAt(nlen - 1));
        int from = 0;
        while (true) {
            int i = hay.indexOf(needle, from);
            if (i < 0) return false;
            int end = i + nlen;
            boolean leftOk  = !leftBoundary  || i == 0            || !isWordChar(hay.charAt(i - 1));
            boolean rightOk = !rightBoundary || end >= hay.length() || !isWordChar(hay.charAt(end));
            if (leftOk && rightOk) return true;
            from = i + 1;
        }
    }

    /** true when ANY needle matches on word boundaries. */
    public static boolean hasAny(String hay, List<String> needles) {
        if (hay == null || needles == null) return false;
        for (String n : needles) if (has(hay, n)) return true;
        return false;
    }

    private static boolean isWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }
}
