import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/**
 * Manthan (मंथन - "the churning", as in Samudra Manthan, the churning of the ocean to draw out the nectar)
 * - Vyom's background self-consolidation agent. While the user is idle, it reflects over long-term Memory
 * and distils it: merging duplicate/near-duplicate facts, dropping stale or contradicted ones, keeping only
 * what is durable. This is the "learns by itself while you sleep" organ - the counterpart to Prahari (health)
 * and Netra (vision). See docs/JARVIS-ROADMAP.md.
 *
 * Follows Prahari's daemon contract for SCHEDULING: a low-priority daemon thread on a slow interval, safe
 * defaults, never blocks a turn, and a complete no-op when offline. It only ever runs a consolidation pass
 * when: online with a cloud, the user has been idle a while, enough time has passed since the last pass, and
 * there are enough facts to be worth churning. The rewrite itself is the model's call (full autonomy) - the
 * only guardrails are a memory.bak written before each write (in {@link Memory#replaceAll}) and skipping the
 * write entirely if the model returns nothing usable (never overwrite good memory with garbage).
 */
public class Manthan {

    // ---- tuning (deterministic scheduling; the pass itself is a single cheap cloud call) ----
    private static final long CHECK_INTERVAL_MS = 30_000;        // how often the daemon wakes to consider a pass
    private static final long IDLE_MS           = 45_000;        // user must be idle this long before a pass
    private static final long MIN_GAP_MS        = 2 * 60_000L;   // min time between consolidation passes (God-Tier rapid churn)
    private static final int  MIN_FACTS         = 5;             // nothing to churn below this

    private final Memory memory;
    private final Habits habits;
    private final AiRouter router;
    private final Playbook playbook;   // where resolved-debate insights land (may be null)
    private final Bodh bodh;     // source of resolved-debate insights (may be null)
    private final Knowledge knowledge; // Gyan's raw per-field pool, which Manthan churns into refined knowledge (may be null)
    private final Atma atma;           // his soul - matured over time with TRUE reflections on how he's grown (may be null)

    private static final int KNOW_MIN_REFINE = 6;   // don't churn a field until it has a few raw facts
    // Batched refinement: a field can hold up to Knowledge.MAX_PER_FIELD (5000) raw facts, so churning a whole
    // field in ONE prompt would blow the model's context. Instead we split each field into digestible BATCHES
    // and refine them - now CONCURRENTLY (bounded), which is safe because CloudModel rotates through many keys
    // on a 429. One idle pass churns EVERY refinable field, not just one, so the growing pool stays refined.
    private static final int REFINE_BATCH       = 50;   // raw facts per model call - a digestible prompt
    private static final int REFINE_CONCURRENCY = 32;   // God-Tier: massive parallel refine calls per pass
    private static final List<String> REFINE_ORDER = List.of("mistral-small", "gemini", "groq");
    private static final int REFLECT_DELTA = 15;    // only mature the soul after this much genuine new knowledge
    private int lastReflectSize = 0;                // knowledge size at his last self-reflection

    private volatile long lastActivity = System.currentTimeMillis();
    private volatile long lastPass     = System.currentTimeMillis();   // don't churn the instant the app opens
    private volatile boolean started   = false;
    private volatile boolean stopped   = false;
    private Thread thread;
    private Consumer<String> log = s -> {};

    public Manthan(Memory memory, Habits habits, AiRouter router) {
        this(memory, habits, router, null, null, null, null);
    }

    public Manthan(Memory memory, Habits habits, AiRouter router, Playbook playbook, Bodh bodh, Knowledge knowledge) {
        this(memory, habits, router, playbook, bodh, knowledge, null);
    }

    /** full form: fold Bodh insights into the Playbook, churn Gyan's raw Knowledge, AND mature Vyom's soul (Atma). */
    public Manthan(Memory memory, Habits habits, AiRouter router, Playbook playbook, Bodh bodh, Knowledge knowledge, Atma atma) {
        this.memory = memory;
        this.habits = habits;
        this.router = router;
        this.playbook = playbook;
        this.bodh = bodh;
        this.knowledge = knowledge;
        this.atma = atma;
    }

    /** route Manthan's notices to a log sink (e.g. the HUD activity feed). */
    public void setLog(Consumer<String> log) { if (log != null) this.log = log; }

    /** the front end calls this on every user turn so Manthan knows the user is active (defers a pass). */
    public void touch() { lastActivity = System.currentTimeMillis(); }

    /** start the background daemon (idempotent). Called when the app opens (from VyomCore). */
    public synchronized void start() {
        if (started) return;
        started = true;
        thread = new Thread(this::loop, "vyom-manthan");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /**
     * Stop the daemon cleanly (called when the app closes). Idempotent. There is no state to flush - every
     * consolidation persists to disk atomically the moment it happens - so this just ends the loop so the
     * thread doesn't keep waking after shutdown begins.
     */
    public synchronized void stop() {
        stopped = true;
        if (thread != null) thread.interrupt();
    }

    private void loop() {
        while (!stopped) {
            try {
                Thread.sleep(CHECK_INTERVAL_MS);
                if (dueForPass()) consolidate();
            } catch (InterruptedException e) {
                return;
            } catch (Exception ignored) {
                // never let a bad pass kill the daemon; try again next interval.
            }
        }
    }

    private boolean dueForPass() {
        long now = System.currentTimeMillis();
        if (!BackgroundGate.allowed(router)) return false;          // busy / QUICK / LOCAL -> stay light (RAM)
        if (now - lastActivity < IDLE_MS) return false;             // user is active - stay out of the way
        if (now - lastPass < MIN_GAP_MS) return false;              // not long enough since the last pass
        if (SpeakStream.cancelled()) return false;                  // mid barge-in - leave it alone
        if (!router.online() || router.clouds().isEmpty()) return false;   // offline - no-op
        if (FastRouter.underPressure()) return false;               // quota scarce - yield it to live answers
        if (memory.snapshot().size() >= MIN_FACTS) return true;
        if (bodh != null && playbook != null && bodh.hasInsights()) return true;  // debates to fold in
        if (knowledge != null && anyFieldRefinable()) return true;                      // raw Gyan pool to churn
        return habits != null && !habits.detect(3, 2).isEmpty();    // or there's a fresh habit worth folding in
    }

    /**
     * One idle pass: (1) ask a cloud to distil the fact list (merge/prune/de-dupe), then (2) fold any
     * detected habits in as durable facts. A single memory write covers both, and only happens if something
     * actually changed - so a quiet pass writes nothing (and makes no backup).
     */
    void consolidate() {
        lastPass = System.currentTimeMillis();   // set first, so a failure doesn't cause a tight retry loop
        List<String> facts = memory.snapshot();
        List<String> working = new ArrayList<>(facts);

        // (1) model consolidation of the existing facts (only worth a call once there are a few)
        if (facts.size() >= MIN_FACTS) {
            List<String> cleaned = parseReply(router.askClouds(prompt(facts), List.of("mistral-small", "gemini")));
            if (cleaned != null && !sameSet(facts, cleaned)) working = cleaned;
        }

        // (2) fold in habits: one current line per habit, replacing any earlier version of the same one
        if (habits != null) {
            for (String h : habits.detect(3, 2)) {
                String prefix = h.contains(" (") ? h.substring(0, h.indexOf(" (")) : h;
                working.removeIf(f -> f.startsWith(prefix));   // drop the stale count/time version
                working.add(h);
            }
        }

        // (3) fold the Bodh's resolved debates into the Playbook: a hard-won verdict becomes a reusable
        // approach note, so a similar future goal draws on it and Vyom is permanently a little smarter. This
        // is independent of the memory rewrite below - a quiet-memory pass can still consolidate debates.
        if (bodh != null && playbook != null) {
            List<String> drained = bodh.drainInsights();
            if (!drained.isEmpty()) {
                for (String insight : drained) playbook.record(insight);
                log.accept("manthan: folded " + drained.size() + " bodh insight(s) into the playbook");
            }
        }

        // (4) churn Gyan's RAW knowledge pool into refined, connected knowledge - the mythological heart of
        // this daemon: gyan gathers raw, manthan does the churning (merge, drop contradictions, connect the
        // dots). One field per pass (round-robin), so it stays cheap and every field is refined over time.
        if (knowledge != null) refineKnowledge();

        // (5) mature his SOUL: once he's genuinely grown, add one TRUE reflection to his self-narrative (Atma).
        // Runs before the memory short-circuit below, since it depends on knowledge growth, not memory changes.
        reflectSoul();

        if (sameSet(facts, working)) return;     // nothing changed -> don't rewrite (or back up) for nothing
        memory.replaceAll(working);
        log.accept("manthan: consolidated memory (" + facts.size() + " -> " + working.size() + " facts)");
    }

    /**
     * Mature Vyom's sense of self over time - the ONLY honest way: a reflection derived from what has really
     * happened, never an invented event. When his knowledge has genuinely grown (by {@link #REFLECT_DELTA}
     * since the last reflection), he notes one true line about how he's grown and where he's deepest, so his
     * soul ({@link Atma}) visibly matures alongside what he actually knows. Paced, so the narrative stays meaningful.
     */
    void reflectSoul() {
        if (atma == null || knowledge == null) return;
        int total = knowledge.size();
        if (total - lastReflectSize < REFLECT_DELTA) return;   // wait for real growth - no idle self-flattery
        lastReflectSize = total;
        String top = dominantField();
        if (top == null) return;
        atma.note("I keep growing - I now hold " + total + " things I've learned, deepest in " + top + " lately.");
        log.accept("manthan: matured Vyom's sense of self (" + total + " facts, deepest " + top + ")");
    }

    /** the field Vyom knows most about right now (for a truthful self-reflection), or null if he knows nothing. */
    private String dominantField() {
        String best = null; int bestN = 0;
        for (String f : Knowledge.FIELDS) {
            int n = knowledge.snapshot(f).size();
            if (n > bestN) { bestN = n; best = f; }
        }
        return bestN > 0 ? best : null;
    }

    /** is any field's raw pool big enough to be worth a churn? */
    private boolean anyFieldRefinable() {
        for (String f : Knowledge.FIELDS)
            if (knowledge.snapshot(f).size() >= KNOW_MIN_REFINE) return true;
        return false;
    }

    /**
     * Churn Gyan's raw knowledge into refined knowledge - the model merges duplicates, drops contradicted/
     * trivial facts, and CONNECTS related notes into clearer combined statements. Now BATCHED and CONCURRENT:
     * every refinable field is churned this pass, and each field's raw pool is split into {@link #REFINE_BATCH}
     * chunks that refine in parallel (bounded by {@link #REFINE_CONCURRENCY}) - efficient model use that stays
     * safe because {@link CloudModel} rotates keys on a 429. Data is never lost: a batch the model can't refine
     * (null/empty/failed) keeps its own raw facts, so a bad pass only fails to improve, it never wipes. A field
     * is rewritten only when the churn actually changed it.
     */
    void refineKnowledge() {
        List<String> fields = new ArrayList<>();
        for (String f : Knowledge.FIELDS)
            if (knowledge.snapshot(f).size() >= KNOW_MIN_REFINE) fields.add(f);
        if (fields.isEmpty()) return;

        ExecutorService pool = Executors.newFixedThreadPool(REFINE_CONCURRENCY, r -> {
            Thread t = new Thread(r, "vyom-manthan-refine");
            t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        int refinedFields = 0;
        try {
            for (String field : fields) {
                if (SpeakStream.cancelled()) break;                       // user came back mid-churn - stop politely
                List<String> raw = knowledge.snapshot(field);
                List<List<String>> batches = chunk(raw, REFINE_BATCH);
                List<Future<List<String>>> futures = new ArrayList<>();
                for (List<String> batch : batches)                        // each batch refines concurrently
                    futures.add(pool.submit(() -> {
                        List<String> r = parseReply(router.askClouds(refinePrompt(field, batch), REFINE_ORDER));
                        return (r == null || r.isEmpty()) ? batch : r;    // unusable churn -> keep this batch's raw
                    }));
                List<String> refined = new ArrayList<>();
                for (Future<List<String>> fu : futures) {
                    try { refined.addAll(fu.get()); }
                    catch (Exception e) { /* a failed batch simply contributes nothing extra */ }
                }
                refined = dedup(refined);
                // Race guard: Gyan may have appended new facts to this field while we were refining (the refine
                // window is seconds long). Re-read right before the replace and carry any fact that wasn't in our
                // original snapshot, so replaceField never clobbers what Gyan just gathered. The residual window
                // (this re-read -> replace) is two back-to-back synchronized calls, i.e. negligible.
                java.util.Set<String> hadRaw = new java.util.HashSet<>(raw);
                for (String fresh : knowledge.snapshot(field))
                    if (!hadRaw.contains(fresh)) refined.add(fresh);
                refined = dedup(refined);
                if (!refined.isEmpty() && !sameSet(raw, refined)) {
                    knowledge.replaceField(field, refined);
                    refinedFields++;
                    log.accept("manthan: refined " + field + " knowledge (" + raw.size() + " -> "
                            + refined.size() + ", " + batches.size() + " batch" + (batches.size() == 1 ? "" : "es") + ")");
                }
            }
        } finally {
            pool.shutdown();
        }
        if (refinedFields > 1) log.accept("manthan: batch-refined " + refinedFields + " fields this pass");
    }

    /** split a list into consecutive batches of at most {@code size}. Pure + static (unit-testable). */
    static List<List<String>> chunk(List<String> items, int size) {
        List<List<String>> out = new ArrayList<>();
        if (items == null || items.isEmpty() || size < 1) return out;
        for (int i = 0; i < items.size(); i += size)
            out.add(new ArrayList<>(items.subList(i, Math.min(i + size, items.size()))));
        return out;
    }

    /** order-preserving de-duplication, so concatenated refined batches don't reintroduce repeats. Pure + static. */
    static List<String> dedup(List<String> items) {
        return new ArrayList<>(new LinkedHashSet<>(items));
    }

    private static String refinePrompt(String field, List<String> raw) {
        StringBuilder sb = new StringBuilder(
            "You are refining an AI assistant's RAW gathered knowledge about the field: " + field + ".\n"
            + "Below are raw factual notes it collected from the web. Churn them into refined knowledge:\n"
            + "- Merge duplicates and near-duplicates into one clear statement.\n"
            + "- Drop anything trivial, contradicted by another note, or that you are not confident is factual.\n"
            + "- CONNECT related notes: where several point at the same idea, combine them into one richer, "
            + "clearer fact (synthesise - don't just copy).\n"
            + "- Keep only durable, general-knowledge facts, each standing on its own, one per line.\n"
            + "Return the refined facts, ONE per line, no numbering and no commentary. If the notes are already "
            + "clean and need no change, reply with exactly: NONE\n\nRAW NOTES:\n");
        int i = 1;
        for (String r : raw) sb.append(i++).append(". ").append(r).append("\n");
        return sb.toString();
    }

    private static String prompt(List<String> facts) {
        StringBuilder sb = new StringBuilder(
            "You are consolidating an AI assistant's long-term memory about its user. Below are the stored "
            + "facts, numbered oldest to newest (a HIGHER number is more recent). Rewrite them into a clean, "
            + "deduplicated list:\n"
            + "- Merge duplicates and near-duplicates into one clear line.\n"
            + "- Drop anything a more recent fact contradicts, plus anything stale, trivial, or not durable.\n"
            + "- Keep only durable facts/preferences about the user or their setup, phrased in the third person.\n"
            + "- NEVER include sensitive data (passwords, cards, IDs, precise home/work location).\n"
            + "Return the cleaned facts, ONE per line, no numbering and no commentary. If the list is already "
            + "clean and needs no change, reply with exactly: NONE\n\nFacts:\n");
        int i = 1;
        for (String f : facts) sb.append(i++).append(". ").append(f).append("\n");
        return sb.toString();
    }

    /**
     * Parse a consolidation reply into a fact list, or null to signal "make no change" (the model said NONE,
     * or returned nothing usable). Strips bullets/numbering and drops empty and lone-NONE lines. Package-
     * private and static so it can be unit-tested without a live model.
     */
    static List<String> parseReply(String reply) {
        if (reply == null) return null;
        String r = reply.strip();
        if (r.isEmpty()) return null;
        if (r.equalsIgnoreCase("NONE")) return null;
        List<String> out = new ArrayList<>();
        for (String raw : r.split("\\r?\\n")) {
            String line = raw.strip()
                    .replaceFirst("^[-*\\u2022]\\s+", "")       // leading bullet
                    .replaceFirst("^\\d+[.)]\\s+", "")           // leading "1. " / "1) "
                    .strip();
            if (line.isEmpty()) continue;
            if (line.equalsIgnoreCase("NONE")) continue;
            out.add(line);
        }
        return out.isEmpty() ? null : out;
    }

    /** order-independent equality on the trimmed lines, so a pure reorder isn't treated as a change. */
    private static boolean sameSet(List<String> a, List<String> b) {
        if (a.size() != b.size()) return false;
        java.util.Set<String> sa = new java.util.HashSet<>();
        for (String s : a) sa.add(s.strip());
        for (String s : b) if (!sa.contains(s.strip())) return false;
        return true;
    }
}
