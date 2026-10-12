import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * PlanCache - remembers a working plan per goal so a repeated task replays instantly instead of
 * re-planning. It also LEARNS FROM OUTCOMES (self-learning, docs/JARVIS-ROADMAP.md): every entry
 * carries a win/loss score. A run that succeeds {@link #reinforce}s its plan (promote); a remembered
 * plan that later fails is {@link #penalize}d (demote) and evicted once it has failed more than it has
 * worked. So the cache doesn't just memorise the first attempt - it keeps what keeps working and lets
 * go of what stops working, with no model call. Deterministic and instant.
 *
 * File format (tab-separated), backward compatible with the original 2-column file:
 *   key \t serializedPlan [ \t wins \t losses \t lastUsedMillis ]
 * Old 2-column lines load as a trusted plan (wins=1), so upgrading loses nothing.
 */
public class PlanCache {

    private final Path file;
    private final Map<String, Entry> cache = new LinkedHashMap<>();

    // Cap the learned-plan store so it can't grow without bound over the app's lifetime. A successful
    // plan is never demoted, so without this the map — and its persisted file — would keep one entry per
    // distinct goal forever. 500 is far above real use; when over it, drop the least-recently-replayed
    // entry (lowest lastUsed), which is exactly the plan we've gone longest without needing.
    private static final int MAX_ENTRIES = 500;

    /** one learned plan and how it has fared. score = wins - losses; kept only while score >= 0. */
    private static final class Entry {
        List<Step> plan;
        int wins;
        int losses;
        long lastUsed;
        Entry(List<Step> plan, int wins, int losses, long lastUsed) {
            this.plan = plan; this.wins = wins; this.losses = losses; this.lastUsed = lastUsed;
        }
        int score() { return wins - losses; }
    }

    public PlanCache() {
        this(Paths.get(AppDirs.workspace(), "plancache.txt"));
    }

    /** test seam: back the cache with an explicit file so unit tests never touch the real store. */
    PlanCache(Path file) {
        this.file = file;
        load();
    }

    private String key(String goal) {
        return goal.strip().toLowerCase().replaceAll("\\s+", " ");
    }

    /** the remembered plan for this goal, or null if none is trusted (unknown, or demoted below zero).
     *  A live self/world-state goal ("am I charging?", "what time is it?") is never replayed from cache:
     *  it must be answered by perception now, not a remembered approach (frozen-replay rule, BRAIN-ROADMAP
     *  §B.1 — P2, Part 08 "memory answers what WAS; perception answers what IS"). */
    public List<Step> get(String goal) {
        if (Jagat.isLiveStateQuestion(goal)) return null;
        Entry e = cache.get(key(goal));
        if (e != null && e.score() >= 0) return e.plan;
        return semanticGet(goal, semanticMin());   // exact miss → optional meaning match (opt-in, guarded)
    }

    // ---- paraphrase reuse (opt-in) -------------------------------------------------------------------------------
    // A learned plan is keyed by the exact goal text, so "volume up" and "turn the volume up a bit" miss each other
    // and both re-plan. isair/Priler reuse a command across paraphrases; the ROOT fix for that is tool+slot-template
    // learning (a separate, larger build). This is a bounded accelerator for the common case until then: on an exact
    // miss, the goal whose MEANING is closest (Vichar embeddings) is reused — but ONLY when it is structurally safe,
    // so a cached plan's concrete referents can never be replayed for a different request:
    //   1) high similarity floor (VYOM_PLANCACHE_SEMANTIC_MIN, 0.80), and
    //   2) EVERY argument value in the matched plan still appears in the new goal (argsCovered) — so a plan with
    //      prompt=BMW M5 is never reused for "a sunny day", and app.open|name=Calculator never for "open safari".
    // Default OFF (VYOM_PLANCACHE_SEMANTIC): it is a heuristic over concrete plans, not the slot-learning root fix,
    // and it needs live embeddings; when embeddings are unavailable it returns null and the caller re-plans as before.

    // Floor default 0.80: measured with nomic-embed-text on this box, safe paraphrases score 0.82–0.89 ("volume up"
    // ~ "turn the volume up a bit" 0.823; "open calculator" ~ "open the calculator now" 0.887), while same-noun /
    // opposite-verb and different-target pairs sit well below ("play music" ~ "pause the music" 0.709; "open
    // calculator" ~ "open safari" 0.547) — so the floor, not just argsCovered, rejects an antonym paraphrase.
    static boolean semanticEnabled() { return "1".equals(Env.get("VYOM_PLANCACHE_SEMANTIC")); }
    static double semanticMin() {
        double d = Env.d("VYOM_PLANCACHE_SEMANTIC_MIN", 0.80);
        return (d > 0 && d <= 1) ? d : 0.80;
    }

    /** Exact-miss meaning match, fully guarded. Package-private so a test drives it with an injected embedder. */
    List<Step> semanticGet(String goal, double minScore) {
        if (!semanticEnabled() || goal == null || goal.isBlank()) return null;
        if (Jagat.isLiveStateQuestion(goal)) return null;
        if (cache.isEmpty()) return null;
        // Vichar.nearest returns null when embeddings are unavailable, so no explicit availability probe is needed.
        java.util.List<String> keys = new ArrayList<>();
        for (Map.Entry<String, Entry> me : cache.entrySet()) if (me.getValue().score() >= 0) keys.add(me.getKey());
        if (keys.isEmpty()) return null;
        String hitKey = Vichar.nearest(key(goal), keys, minScore);
        if (hitKey == null) return null;
        Entry e = cache.get(hitKey);
        if (e == null || e.score() < 0) return null;
        if (!argsCovered(e.plan, goal)) return null;   // a concrete referent is missing from the new goal → re-plan
        return e.plan;
    }

    /**
     * SAFETY GUARD for paraphrase reuse: true only when every goal-specific argument VALUE in {@code plan} still
     * appears (word-wise, case-insensitive) in {@code goal}. A value that is itself a multi-word phrase must appear
     * as a contiguous run of goal words. Pure + static so it is unit-tested without any embedder. Values that carry
     * no concrete referent (a step reference like {@code ${1}}, a blank, or a pure number/symbol) are skipped — they
     * are structural, not something that could bind to the wrong thing.
     */
    static boolean argsCovered(List<Step> plan, String goal) {
        if (plan == null || plan.isEmpty()) return false;
        java.util.List<String> gt = words(goal);
        if (gt.isEmpty()) return false;
        for (Step s : plan) {
            for (Object vo : s.args().values()) {
                String v = String.valueOf(vo);
                if (v == null || v.isBlank()) continue;
                if (v.contains("${")) continue;                 // a step-reference, not a literal referent
                java.util.List<String> vt = words(v);
                if (vt.isEmpty()) continue;                      // pure punctuation/symbols
                boolean onlyNumeric = true;
                for (String w : vt) if (!w.chars().allMatch(Character::isDigit)) { onlyNumeric = false; break; }
                if (onlyNumeric) continue;                       // a bare number is not a nameable referent
                if (!containsRun(gt, vt)) return false;          // this referent is not in the new goal → unsafe
            }
        }
        return true;
    }

    /** lower-cased word tokens (letters/digits), punctuation dropped. */
    private static java.util.List<String> words(String s) {
        java.util.List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String w : s.toLowerCase().split("[^\\p{L}\\p{Nd}]+")) if (!w.isBlank()) out.add(w);
        return out;
    }

    /** true when {@code needle} appears as a contiguous run inside {@code hay}. */
    private static boolean containsRun(java.util.List<String> hay, java.util.List<String> needle) {
        if (needle.isEmpty()) return true;
        for (int i = 0; i + needle.size() <= hay.size(); i++) {
            boolean ok = true;
            for (int j = 0; j < needle.size(); j++) if (!hay.get(i + j).equals(needle.get(j))) { ok = false; break; }
            if (ok) return true;
        }
        return false;
    }

    /**
     * Seed a plan for a goal (trusted). Kept for the terminal REPL's cache-on-plan behaviour; the GUI
     * prefers {@link #reinforce} (cache-on-success). Seeding an existing goal refreshes the plan without
     * inflating its win count.
     */
    public void put(String goal, List<Step> plan) {
        if (Jagat.isLiveStateQuestion(goal)) return;   // a perception query is never seeded as a replayable plan
        String k = key(goal);
        Entry e = cache.get(k);
        if (e == null) {
            cache.put(k, new Entry(plan, 1, 0, System.currentTimeMillis()));
            evictIfOverCap();
        } else {
            e.plan = plan;
            if (e.wins < 1) e.wins = 1;
            e.lastUsed = System.currentTimeMillis();
        }
        save();
    }

    /**
     * A run for this goal SUCCEEDED with this plan - learn it. Creates the entry if new (wins=1), or
     * promotes the existing one (wins++). If the plan that actually worked differs from what was stored
     * (the agentic loop revised it), the working plan replaces the stored one and its losses reset -
     * Vyom remembers the version that works, not the one that didn't.
     */
    public synchronized void reinforce(String goal, List<Step> plan) {
        if (plan == null || plan.isEmpty()) return;
        if (Jagat.isLiveStateQuestion(goal)) return;   // never settle a live self/world-state goal as a replayable plan
        String k = key(goal);
        Entry e = cache.get(k);
        long now = System.currentTimeMillis();
        if (e == null) {
            cache.put(k, new Entry(plan, 1, 0, now));
            evictIfOverCap();
        } else if (samePlan(e.plan, plan)) {
            e.wins++;
            e.lastUsed = now;
        } else {
            e.plan = plan;               // the working revision wins
            e.wins = Math.max(1, e.wins);
            e.losses = 0;
            e.lastUsed = now;
        }
        save();
    }

    /**
     * A REMEMBERED plan for this goal just failed - demote it. Once it has failed more than it has
     * worked (score < 0) it is evicted, so a stale plan stops being replayed and the next run re-plans
     * fresh. No-op for goals that were never cached.
     */
    public synchronized void penalize(String goal) {
        String k = key(goal);
        Entry e = cache.get(k);
        if (e == null) return;
        e.losses++;
        e.lastUsed = System.currentTimeMillis();
        if (e.score() < 0) cache.remove(k);   // failed more than it worked -> forget it
        save();
    }

    public int size() { return cache.size(); }

    /**
     * Homeostatic DOWNSCALE — the paired weakening for {@link #reinforce} (BRAIN-ROADMAP §D Phase 6; SHY,
     * Part 21 §11; Turrigiano multiplicative rescale, Part 22 §11). Without this, a plan replayed forever grows
     * its win count without bound (saturation): reinforce only ever strengthens. Each pass PROPORTIONALLY shrinks
     * every entry's win/loss counters toward zero (so the score magnitude plateaus instead of running away), while:
     *   · SPARING the proven-strong — an entry within {@link Vismriti#SPARE_FRACTION} of the top score is left
     *     untouched (SHY spares the large synapses), so what is clearly working never fades;
     *   · PROTECTING the recently-used — a plan used within the horizon keeps at least one win, so an active skill
     *     is never silently demoted below replayable;
     *   · letting the WEAK + STALE fade — only an entry that has decayed to a non-positive score AND has gone
     *     unused past {@link Vismriti#HORIZON_MS} is evicted. Nothing valuable (strong, or recently used) is lost.
     * Relative ranking is preserved (same factor applied to all), so {@link #winners} is unchanged in order.
     * Returns the number of entries pruned. Called by Manthan's DOWNSCALE stage; a no-op on an empty cache.
     */
    public synchronized int downscale(double factor) { return downscale(factor, System.currentTimeMillis()); }

    /** test seam: downscale as of an explicit {@code now}, so staleness-driven eviction is deterministic. */
    synchronized int downscale(double factor, long now) {
        if (cache.isEmpty()) return 0;
        int max = 0;
        for (Entry e : cache.values()) max = Math.max(max, e.score());
        List<String> evict = new ArrayList<>();
        for (Map.Entry<String, Entry> me : cache.entrySet()) {
            Entry e = me.getValue();
            // PROPORTIONALLY scale every counter (ranking preserved — Part 22); floor() so an unprotected
            // weight can actually reach zero and fade, rather than sticking at 1 under rounding.
            boolean strong = Vismriti.strong(e.score(), max, Vismriti.SPARE_FRACTION);  // SHY: a large synapse
            boolean recent = !Vismriti.stale(e.lastUsed, now);                          // an active skill
            boolean protect = strong || recent;
            // Protected entries RETAIN their strength (round → they plateau near 1/(1−factor), not collapse); the
            // unprotected FADE (floor → they can reach zero). Either way the scale is proportional, so when several
            // entries share the same rule their relative ranking — the learned content — survives (Part 22).
            int w = protect ? (int) Math.round(Vismriti.scale(e.wins, factor))
                            : (int) Math.floor(Vismriti.scale(e.wins, factor));
            int l = protect ? (int) Math.round(Vismriti.scale(e.losses, factor))
                            : (int) Math.floor(Vismriti.scale(e.losses, factor));
            e.wins   = protect && e.wins >= 1 ? Math.max(1, w) : Math.max(0, w);        // never demote an active skill below replayable
            e.losses = Math.max(0, l);
            if (!strong && !recent && e.score() <= 0 && e.wins <= 0) evict.add(me.getKey());  // weak AND stale → fade
        }
        for (String k : evict) cache.remove(k);
        save();
        return evict.size();
    }

    /**
     * Proven goal -> plan pairs: entries that have really worked (at least one win and a net score >= minScore).
     * This is the raw material the training-data flywheel ({@link Sadhana}) learns Vyom's own successful
     * behaviour from. Read-only snapshot (a copy of the map); the Step plans are shared and never mutated here.
     */
    public synchronized Map<String, List<Step>> winners(int minScore) {
        Map<String, List<Step>> out = new LinkedHashMap<>();
        for (Map.Entry<String, Entry> e : cache.entrySet()) {
            Entry en = e.getValue();
            if (en.wins >= 1 && en.score() >= minScore && en.plan != null && !en.plan.isEmpty())
                out.put(e.getKey(), en.plan);
        }
        return out;
    }

    /** Drop least-recently-replayed entries until the store is within {@link #MAX_ENTRIES}. O(n) per
     *  eviction, but only runs when actually over the cap (i.e. after a fresh insert, or a legacy file). */
    private void evictIfOverCap() {
        while (cache.size() > MAX_ENTRIES) {
            String lruKey = null; long oldest = Long.MAX_VALUE;
            for (Map.Entry<String, Entry> me : cache.entrySet()) {
                long u = me.getValue().lastUsed;
                if (u < oldest) { oldest = u; lruKey = me.getKey(); }
            }
            if (lruKey == null) break;
            cache.remove(lruKey);
        }
    }

    private static boolean samePlan(List<Step> a, List<Step> b) {
        if (a == b) return true;
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Step x = a.get(i), y = b.get(i);
            if (!x.tool().equals(y.tool()) || !x.args().equals(y.args())) return false;
        }
        return true;
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Entry> me : cache.entrySet()) {
                Entry e = me.getValue();
                sb.append(me.getKey()).append("\t").append(serialize(e.plan))
                  .append("\t").append(e.wins).append("\t").append(e.losses)
                  .append("\t").append(e.lastUsed).append("\n");
            }
            AppDirs.writeAtomic(file, sb.toString());
        } catch (IOException e) {
            System.out.println("  plancache save failed: " + e.getMessage());
        }
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) {
                if (line.isBlank()) continue;
                String[] cols = line.split("\t", -1);
                if (cols.length < 2) continue;
                String g = cols[0];
                List<Step> steps = deserialize(cols[1]);
                if (steps.isEmpty()) continue;
                int wins   = cols.length > 2 ? parseInt(cols[2], 1) : 1;   // old 2-col line -> trusted
                int losses = cols.length > 3 ? parseInt(cols[3], 0) : 0;
                long used  = cols.length > 4 ? parseLong(cols[4], System.currentTimeMillis())
                                             : System.currentTimeMillis();
                if (wins - losses < 0) continue;   // never load an already-demoted plan
                cache.put(g, new Entry(steps, wins, losses, used));
            }
            evictIfOverCap();   // a legacy file from before the cap could be over it
        } catch (Exception e) {
            System.out.println("  plancache load failed: " + e.getMessage());
        }
    }

    private static int parseInt(String s, int def) {
        try { return Integer.parseInt(s.strip()); } catch (Exception e) { return def; }
    }
    private static long parseLong(String s, long def) {
        try { return Long.parseLong(s.strip()); } catch (Exception e) { return def; }
    }

    private String serialize(List<Step> plan) {
        List<String> parts = new ArrayList<>();
        for (Step s : plan) {
            StringBuilder one = new StringBuilder(s.tool());
            for (Map.Entry<String, Object> a : s.args().entrySet()) {
                String v = String.valueOf(a.getValue())
                        .replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")
                        .replace("|", "\\p").replace(";;", "\\s");
                one.append("|").append(a.getKey()).append("=").append(v);
            }
            parts.add(one.toString());
        }
        return String.join(" ;; ", parts);
    }

    private List<Step> deserialize(String s) {
        List<Step> steps = new ArrayList<>();
        for (String chunk : s.split(" ;; ")) {
            String[] parts = chunk.split("\\|");
            if (parts.length == 0 || parts[0].isBlank()) continue;
            String tool = parts[0].strip();
            Map<String, Object> args = new LinkedHashMap<>();
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                if (eq <= 0) continue;
                String k = parts[i].substring(0, eq);
                String v = parts[i].substring(eq + 1)
                        .replace("\\s", ";;").replace("\\p", "|")
                        .replace("\\t", "\t").replace("\\n", "\n").replace("\\\\", "\\");
                args.put(k, v);
            }
            steps.add(new Step(tool, args));
        }
        return steps;
    }
}
