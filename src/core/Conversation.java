import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Rolling short-term memory of the dialogue: the last configurable turns
 * (each = what the user asked + what Vyom did/said). Each turn is COMPACTED (not
 * hard-truncated) so more real meaning survives per turn while it still fits in a
 * prompt. Two renderings:
 *   - forPrompt()    : for the PLANNER, to resolve references ("it", "that file").
 *   - flowContext()  : for the ANSWER model, to keep conversational continuity.
 */
public class Conversation {

    private static int maxTurns() {
        String e = Env.get("VYOM_CONV_TURNS");
        if (e != null && !e.isBlank()) try { return Integer.parseInt(e.trim()); } catch (Exception ignored) {}
        return 40;
    }
    
    private static int maxOutcome() {
        String e = Env.get("VYOM_CONV_OUTCOME");
        if (e != null && !e.isBlank()) try { return Integer.parseInt(e.trim()); } catch (Exception ignored) {}
        return 2000;
    }
    
    private static int maxUser() {
        String e = Env.get("VYOM_CONV_USER");
        if (e != null && !e.isBlank()) try { return Integer.parseInt(e.trim()); } catch (Exception ignored) {}
        return 1000;
    }
    
    private static int maxSummary() {
        String e = Env.get("VYOM_CONV_SUMMARY");
        if (e != null && !e.isBlank()) try { return Integer.parseInt(e.trim()); } catch (Exception ignored) {}
        return 1200;
    }

    private record Turn(String user, String outcome) {}
    private final Deque<Turn> turns = new ArrayDeque<>();
    // Absolute count of turns ever appended — the anchor that lets a history window HOP (see windowFrom) even after
    // the deque has evicted its oldest turns.
    private long added = 0;

    /**
     * PREFIX-STABLE HISTORY (VYOM_HISTORY_HOP, default ON). The history sits right after the answer prompt's stable
     * persona block, so if its FIRST line changes every turn, Ollama's KV cache can reuse nothing past the persona and
     * the whole history is re-evaluated on every local turn (measured on the M3: ~210 tok/s of new prompt → 1–3 s per
     * turn, the warm-"hii" regression vs A1). Windows therefore HOP: the start moves only every few turns and new turns
     * are appended in between, so consecutive prompts share the history as a prefix. A window NEVER shows fewer turns
     * than the old sliding one (it shows n..n+step-1), so no context is lost. =0 restores the sliding window exactly.
     */
    static boolean hopEnabled() {
        String v = Env.get("VYOM_HISTORY_HOP");
        if (v == null || v.isBlank()) return true;
        v = v.trim().toLowerCase();
        return !(v.equals("0") || v.equals("false") || v.equals("off") || v.equals("no"));
    }

    /** Hop step for a window of n: n/3 (so a 12-exchange window spans 12..15; a window of 3 or less never hops). */
    static int hopStep(int n) { return Math.max(1, n / 3); }

    /** Index into {@link #turns} where a window of (at least) the last {@code n} turns starts. Hopping: the absolute
     *  start advances in steps of {@link #hopStep}, so it holds still between steps; sliding (flag off): size - n. */
    private int windowFrom(int n) {
        int k = turns.size();
        if (n <= 0) return k;
        if (!hopEnabled() || added <= n) return Math.max(0, k - n);
        long step = hopStep(n);
        long startAbs = ((added - n) / step) * step;      // <= added - n  ⇒  never fewer than n turns
        long firstAbs = added - k;                         // absolute index of the deque's oldest turn
        return (int) Math.max(0, Math.min(k - n, startAbs - firstAbs));
    }

    /** Eviction slack: past maxTurns the deque folds its oldest turns into the summary in a BATCH of this many, so
     *  the summary + history change only once per batch (it holds maxTurns..maxTurns+slack, never fewer). 0 = old
     *  one-at-a-time eviction. */
    private static int evictSlack(int cap) { return hopEnabled() ? Math.max(0, cap / 8) : 0; }

    /** Fold the oldest turns into the summary once the deque passes its cap (+ the hop slack). */
    private void evictPastCap() {
        int cap = maxTurns();
        if (turns.size() > cap + evictSlack(cap))
            while (turns.size() > cap) foldIntoSummary(turns.removeFirst());
    }

    // #5 compaction: turns evicted past the window aren't lost - they fold into a terse rolling summary
    // (deterministic, no model call) so long sessions keep continuity beyond the last turns.
    private final StringBuilder older = new StringBuilder();

    /** Optional auto-save path. When set, the conversation is persisted after every add(). */
    private volatile java.nio.file.Path savePath;
    private volatile long lastSaveMs;
    private static final long SAVE_DEBOUNCE_MS = 1000;

    public synchronized void add(String userGoal, String outcome) {
        turns.addLast(new Turn(compact(userGoal, maxUser()), compact(outcome, maxOutcome())));
        added++;
        evictPastCap();
        autoSave();
    }

    private void foldIntoSummary(Turn t) {
        older.append("· ").append(compact(t.user(), 60)).append(" -> ").append(compact(t.outcome(), 60)).append('\n');
        while (older.length() > maxSummary()) {          // keep only the most recent, drop oldest lines
            int nl = older.indexOf("\n");
            if (nl < 0) { older.setLength(0); break; }
            older.delete(0, nl + 1);
        }
    }

    /** condensed summary of turns that fell out of the window (empty until the window overflows). */
    private String summaryBlock() {
        if (older.length() == 0) return "";
        return "\nEarlier in this session (condensed, oldest first):\n" + older;
    }

    /**
     * Compact a turn instead of blunt-truncating it: collapse whitespace/newlines
     * (so multi-line answers don't waste the budget on indentation), then, only if
     * still over budget, trim at a clean SENTENCE end - or failing that a WORD
     * boundary - near the limit, so the memory reads as a whole thought, not a
     * mid-word cut. Deterministic and instant: no model call, no extra RAM.
     */
    private static String compact(String s, int max) {
        if (s == null) return "";
        String c = s.strip().replaceAll("\\s+", " ");
        if (c.length() <= max) return c;
        String cut = c.substring(0, max);
        int sentence = Math.max(cut.lastIndexOf(". "),
                       Math.max(cut.lastIndexOf("! "), cut.lastIndexOf("? ")));
        if (sentence >= max * 0.6) return cut.substring(0, sentence + 1) + " …";
        int space = cut.lastIndexOf(' ');
        if (space >= max * 0.5) cut = cut.substring(0, space);
        return cut.strip() + " …";
    }

    public synchronized boolean isEmpty() { return turns.isEmpty(); }

    /** the most recent user message (the last turn's goal), or null when there's none - so a correction
     *  ("no, that's wrong") can re-work the PREVIOUS question with tools instead of being answered as fresh chat. */
    public synchronized String lastUserGoal() { return turns.isEmpty() ? null : turns.peekLast().user(); }

    public synchronized void clear() { turns.clear(); older.setLength(0); added = 0; }

    /** Set the auto-save path. If the file already exists, its contents are loaded (resume from last session). */
    public void setSavePath(java.nio.file.Path p) {
        this.savePath = p;
        if (p != null && java.nio.file.Files.exists(p)) {
            try { importState(java.nio.file.Files.readString(p)); }
            catch (Exception e) { System.out.println("conversation: could not load " + p + ": " + e.getMessage()); }
        }
    }

    /** Debounced auto-save: writes at most once per second, crash-safe via AppDirs.writeAtomic. */
    private void autoSave() {
        java.nio.file.Path p = savePath;
        if (p == null) return;
        long now = System.currentTimeMillis();
        if (now - lastSaveMs < SAVE_DEBOUNCE_MS) return;
        lastSaveMs = now;
        try {
            java.nio.file.Files.createDirectories(p.getParent());
            AppDirs.writeAtomic(p, export());
        } catch (Exception e) {
            System.out.println("conversation: auto-save failed: " + e.getMessage());
        }
    }

    /**
     * Manually compact the live window (the "/compact" shortcut): fold every current turn into the condensed
     * rolling summary and release the detailed turns — the SAME eviction that happens automatically past
     * configurable, done on demand. Continuity survives (the summary is what later prompts still carry);
     * the heavy per-turn context is freed. Returns a short human-readable report. Deterministic, no model call.
     */
    public synchronized String compact() {
        int folded = turns.size();
        if (folded == 0) return "Nothing to compact — the conversation window is already empty.";
        while (!turns.isEmpty()) foldIntoSummary(turns.removeFirst());
        return "Compacted " + folded + " turn" + (folded == 1 ? "" : "s")
             + " into the rolling summary (" + older.length() + " chars). Continuity kept; detailed context released.";
    }

    /** Serialize the whole context (older summary + every turn) so a session's memory can be saved to disk. */
    public synchronized String export() {
        StringBuilder sb = new StringBuilder();
        sb.append("OLDER\t").append(esc(older.toString())).append('\n');
        for (Turn t : turns)
            sb.append("TURN\t").append(esc(t.user())).append('\t').append(esc(t.outcome())).append('\n');
        return sb.toString();
    }

    /** Replace the current context with a previously {@link #export()}ed one - resuming a saved session. */
    public synchronized void importState(String data) {
        clear();
        if (data == null || data.isBlank()) return;
        for (String line : data.split("\n")) {
            if (line.isEmpty()) continue;
            String[] p = line.split("\t", -1);
            if (p[0].equals("OLDER") && p.length >= 2) older.append(unesc(p[1]));
            else if (p[0].equals("TURN") && p.length >= 3) turns.addLast(new Turn(unesc(p[1]), unesc(p[2])));
        }
        while (turns.size() > maxTurns()) foldIntoSummary(turns.removeFirst());   // a resumed session starts at the cap
        added = turns.size();
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n");
    }
    private static String unesc(String s) {
        StringBuilder o = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                o.append(n == 't' ? '\t' : n == 'n' ? '\n' : n);
            } else o.append(c);
        }
        return o.toString();
    }

    /** Drop the most recent turn - used when the UI "rewinds" the last command so the model forgets it too. */
    public synchronized void removeLast() { if (!turns.isEmpty()) turns.removeLast(); }

    /**
     * Barge-in: the user only heard part of the last reply. Replace that outcome so later
     * turns do not pretend Vyom finished a sentence that never played.
     * {@code script} is the full text that was queued for TTS; if it does not match the last
     * turn (live TTS during an in-flight run), this is a no-op.
     */
    public synchronized void replaceLastOutcome(String heard, String script) {
        if (turns.isEmpty()) return;
        Turn t = turns.removeLast();
        String o = t.outcome() == null ? "" : t.outcome().replace(" …", "").strip();
        String sc = script == null ? "" : script.strip();
        boolean same = !sc.isEmpty() && !o.isEmpty()
                && (sc.startsWith(o)
                    || o.startsWith(sc.substring(0, Math.min(48, sc.length())))
                    || sc.contains(o.substring(0, Math.min(32, o.length()))));
        if (!same) {
            turns.addLast(t);
            return;
        }
        String h = (heard == null || heard.isBlank()) ? "(interrupted)" : heard;
        turns.addLast(new Turn(t.user(), compact(h, maxOutcome())));
    }

    /** planner view: resolve words like 'it', 'that', 'the file' against recent turns. */
    public synchronized String forPrompt() {
        if (turns.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(
            "\nRecent conversation (use it to resolve words like 'it', 'that', 'the file'):\n");
        for (Turn t : turns) sb.append("You: ").append(t.user())
                               .append("\nVyom did: ").append(t.outcome()).append("\n");
        return sb.toString();
    }

    /** answer-model view: keep continuity and understand the flow of the chat so far. */
    public synchronized String flowContext() {
        if (turns.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(summaryBlock());   // #5: older context, condensed
        sb.append(
            "\n\nRecent conversation so far (oldest first) - use it to keep continuity and to "
          + "understand references like 'it', 'that', 'the last one'. Answer the NEW question; "
          + "do not restate this history:\n");
        for (Turn t : turns) sb.append("User: ").append(t.user())
                               .append("\nVyom: ").append(t.outcome()).append("\n");
        return sb.toString();
    }

    /**
     * A1: the same rendering as {@link #flowContext()} but only the last {@code n} exchanges and no condensed older
     * summary — for a CASUAL answer (a greeting/thanks needs the recent thread, not the whole session), so the
     * answer prompt's volatile tail stays small and the stable persona prefix in front of it is never truncated.
     */
    public synchronized String recentFlow(int n) {
        if (turns.isEmpty() || n <= 0) return "";
        java.util.List<Turn> recent = new java.util.ArrayList<>(turns);
        StringBuilder sb = new StringBuilder(
            "\n\nRecent conversation so far (oldest first) - use it to keep continuity and to "
          + "understand references like 'it', 'that', 'the last one'. Answer the NEW question; "
          + "do not restate this history:\n");
        for (Turn t : recent.subList(windowFrom(n), recent.size()))   // hops: prefix-stable across turns
            sb.append("User: ").append(t.user()).append("\nVyom: ").append(t.outcome()).append("\n");
        return sb.toString();
    }

    /**
     * CONTEXT the planner gets for THIS goal. Vyom used to send NOTHING unless a keyword heuristic judged the
     * goal "contextual" - so it often planned blind and answered a follow-up generically. Now it ALWAYS carries
     * the recent thread (like a mind that never forgets what you were just saying): the FULL {@code maxTurns}
     * window plus the condensed older summary when the goal clearly leans on the dialogue, and a short recency
     * window (the last few turns) otherwise. The model is still told to answer the NEW request, not restate it.
     */
    public synchronized String contextFor(String goal, int maxTurns) {
        if (turns.isEmpty()) return "";
        boolean strong = FastRouter.isContextual(goal);
        int window = strong ? Math.max(1, maxTurns) : Math.min(6, turns.size());
        java.util.List<Turn> recent = new java.util.ArrayList<>(turns);
        int from = windowFrom(window);   // hops like recentFlow, so the planner prompt stays prefix-stable too
        // Always carry the condensed older thread (it's "" until the window overflows, so it costs nothing early
        // and stays terse after). The keyword gate that sets `strong` is brittle - a real follow-up it misreads as
        // non-contextual must NOT be planned blind to everything before the last few turns. `strong` still widens
        // the DETAILED recency window below; the summary is now unconditional so continuity never silently drops.
        StringBuilder sb = new StringBuilder(summaryBlock());
        sb.append(
            "\n\nRecent conversation (oldest first) - this is the thread you're in. UNDERSTAND the new message "
          + "as part of it: resolve references ('it', 'that', 'the last one') AND terse topic follow-ups (after "
          + "ISRO, 'about mission mars' means ISRO's Mars mission) by carrying the specific subject forward into "
          + "your tool args and answer. Answer the NEW request; do not restate this history:\n");
        for (int i = from; i < recent.size(); i++)
            sb.append("User: ").append(recent.get(i).user())
              .append("\nVyom: ").append(recent.get(i).outcome()).append("\n");
        return sb.toString();
    }
}
