/**
 * Prefix-stable conversation history (the measured warm-"hii" regression): the history sits right after the stable
 * persona block, so if its FIRST line changes every turn, Ollama's KV cache can reuse nothing past the persona and the
 * whole history is re-evaluated on every local turn (measured: ~210 tok/s → 1–3 s per turn). The casual window and the
 * 40-turn deque must HOP (move their start only every few turns) instead of sliding by one — while never showing FEWER
 * turns than before (no quality drop). VYOM_HISTORY_HOP=0 restores the old sliding window byte-for-byte.
 * No lambdas; helpers take parameters (TestRunner invokes every static zero-arg method).
 */
public class HistoryHopTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    static int commonPrefix(String a, String b) {
        int i = 0, m = Math.min(a.length(), b.length());
        while (i < m && a.charAt(i) == b.charAt(i)) i++;
        return i;
    }

    /** How many of {@code turns} consecutive casual prompts keep the previous history as an exact prefix. */
    static int stableTurns(Conversation c, int window, int turns, int[] minShown) {
        String prev = null; int stable = 0; minShown[0] = Integer.MAX_VALUE;
        for (int i = 1; i <= turns; i++) {
            c.add("question number " + i, "answer number " + i);
            String now = c.recentFlow(window);
            int shown = now.split("User: ", -1).length - 1;
            if (i >= window) minShown[0] = Math.min(minShown[0], shown);   // once n exist, never fewer than n
            if (prev != null && now.startsWith(prev)) stable++;
            prev = now;
        }
        return stable;
    }

    public static void casual_window_hops_so_the_history_prefix_survives() {
        int[] min = new int[1];
        int stable = stableTurns(new Conversation(), 12, 40, min);
        check("history hop: most consecutive casual prompts keep the previous history as an exact prefix (" + stable + "/39)",
                stable >= 25);
        check("history hop: the casual window never shows FEWER than 12 exchanges once 12 exist (min=" + min[0] + ")",
                min[0] >= 12);
        Conversation c = new Conversation();
        for (int i = 1; i <= 30; i++) c.add("question number " + i, "answer number " + i);
        String r = c.recentFlow(12);
        int shown = r.split("User: ", -1).length - 1;
        check("history hop: window bounded n..n+n/3-1 (12..15), shown=" + shown, shown >= 12 && shown <= 15);
        check("history hop: the newest exchange is always present", r.contains("question number 30"));
    }

    public static void deque_eviction_hops_and_never_keeps_fewer_turns() {
        Conversation c = new Conversation();
        String prev = null; int stable = 0, minDetailed = Integer.MAX_VALUE;
        for (int i = 1; i <= 120; i++) {
            c.add("question number " + i, "answer number " + i);
            String now = c.flowContext();
            if (i > 40) {
                minDetailed = Math.min(minDetailed, now.split("User: ", -1).length - 1);
                if (prev != null && now.startsWith(prev)) stable++;
            }
            prev = now;
        }
        check("history hop: past 40 turns, most full-history prompts keep the previous one as a prefix (" + stable + "/79)",
                stable >= 55);
        check("history hop: the full history never carries FEWER than 40 detailed turns (min=" + minDetailed + ")",
                minDetailed >= 40);
    }

    public static void flag_off_restores_the_sliding_window() {
        System.setProperty("VYOM_HISTORY_HOP", "0");
        try {
            int[] min = new int[1];
            int stable = stableTurns(new Conversation(), 12, 40, min);
            check("history hop: VYOM_HISTORY_HOP=0 -> the old window slides every turn once full (stable=" + stable + ")",
                    stable <= 12);
            Conversation c = new Conversation();
            for (int i = 1; i <= 30; i++) c.add("question number " + i, "answer number " + i);
            String r = c.recentFlow(12);
            check("history hop: flag off -> exactly the last 12 exchanges",
                    r.contains("question number 19") && !r.contains("question number 18\n"));
        } finally { System.clearProperty("VYOM_HISTORY_HOP"); }
    }
}
