import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kaushal (कौशल - "skill, proficiency") - Skill Evolution: the promotion layer above {@link Playbook}.
 *
 * Playbook keeps a flat, recent list of approaches that worked; PlanCache replays the exact same goal.
 * Neither notices when the SAME approach keeps proving itself. Kaushal does: it counts how often each
 * distinct tool-chain (e.g. "web.search -> web.fetch -> ask") succeeds, and once a chain has worked enough
 * times it is PROMOTED into a named, reusable SKILL - a competency Vyom knows he has, can show you ("here's
 * what I've gotten good at"), and can deliberately prefer as a proven route. Skills that fall out of use are
 * pruned, so the repertoire stays honest.
 *
 * Singleton like the live faculties (Jagat.I / Sankalp.I) so the engine records into it, the planner reads
 * from it, and the HUD/skills command lists it - all without threading it through every constructor. The
 * signature/label logic is pure + static (unit-testable); the store persists atomically under workspace.
 */
public class Kaushal {

    static final int  PROMOTE_AT = 3;                    // successes before a chain becomes a named skill
    static final int  MAX        = 1000;                  // cap distinct chains tracked
    static final long STALE_MS   = 60L * 24 * 3600_000;  // prune a chain unused for ~60 days

    /** a proven approach, on its way to (or already) a named skill. */
    public static final class Skill {
        public final String chain;      // "web.search -> web.fetch -> ask" - the identity
        public final String label;      // friendly render: "search web → read page → answer"
        public int uses;
        public long firstAt, lastAt;
        public String exampleGoal;      // a representative goal this approach accomplished
        Skill(String chain, String label, long now, String exampleGoal) {
            this.chain = chain; this.label = label; this.firstAt = now; this.lastAt = now;
            this.exampleGoal = exampleGoal;
        }
        public boolean promoted() { return uses >= PROMOTE_AT; }
    }

    private final Path file;
    private final Map<String, Skill> byChain = new LinkedHashMap<>();

    private Kaushal() { this(Paths.get(AppDirs.workspace(), "kaushal.tsv")); }

    /** test seam: back the store with an explicit file so unit tests never touch the real one. */
    Kaushal(Path file) { this.file = file; load(); }

    /**
     * Record that a multi-step approach just SUCCEEDED. Single-step plans aren't skills (nothing to learn),
     * so only chains of 2+ tools count. Increments the chain's use count, promoting it once it crosses the
     * threshold. Deterministic + instant - no model call.
     */
    public synchronized void observe(String goal, List<Step> plan) {
        if (plan == null || plan.size() < 2) return;
        String chain = signature(plan);
        long now = System.currentTimeMillis();
        Skill s = byChain.get(chain);
        if (s == null) {
            if (byChain.size() >= MAX) evictWeakest();
            s = new Skill(chain, label(chain), now, distillGoal(goal));
            byChain.put(chain, s);
        }
        s.uses++;
        s.lastAt = now;
        if ((s.exampleGoal == null || s.exampleGoal.isBlank()) && goal != null) s.exampleGoal = distillGoal(goal);
        prune(now);
        save();
    }

    /** the PROMOTED skills (proven ≥ PROMOTE_AT times), strongest first. This is Vyom's learned repertoire. */
    public synchronized List<Skill> skills() {
        List<Skill> out = new ArrayList<>();
        for (Skill s : byChain.values()) if (s.promoted()) out.add(s);
        out.sort(Comparator.<Skill>comparingInt(s -> s.uses).thenComparingLong(s -> s.lastAt).reversed());
        return out;
    }

    /** one-line summary for the HUD, or "" when nothing has been promoted yet. */
    public synchronized String summary() {
        int n = skills().size();
        return n == 0 ? "" : "learned " + n + " skill" + (n == 1 ? "" : "s");
    }

    /**
     * The proven skills most RELEVANT to this goal, for the planner - so a new goal reuses a route Vyom has
     * already made work, marked as proven. Only promoted skills that actually overlap the goal are shown
     * (an unrelated skill is noise). "" when nothing fits.
     */
    public synchronized String forPrompt(String goal, int k) {
        if (goal == null || goal.isBlank()) return "";
        List<Skill> promoted = skills();
        if (promoted.isEmpty()) return "";
        java.util.Set<String> q = Relevance.tokens(goal);
        promoted.sort((a, b) -> Integer.compare(
                Relevance.score(b.label + " " + b.exampleGoal, q), Relevance.score(a.label + " " + a.exampleGoal, q)));
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (Skill s : promoted) {
            if (shown >= k || Relevance.score(s.label + " " + s.exampleGoal, q) == 0) break;
            if (shown == 0) sb.append("\nProven skills you've used before for this kind of goal (prefer them):\n");
            sb.append("- ").append(s.chain).append("  (worked ").append(s.uses).append("×)\n");
            shown++;
        }
        return sb.toString();
    }

    // ================================ pure logic (unit-tested) ================================

    /** the tool-chain signature of a plan - the skill's identity. Pure + static. */
    static String signature(List<Step> plan) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < plan.size(); i++) sb.append(i == 0 ? "" : " -> ").append(plan.get(i).tool());
        return sb.toString();
    }

    private static final Map<String, String> VERB = Map.ofEntries(
        Map.entry("web.search", "search web"),   Map.entry("web.fetch", "read page"),
        Map.entry("web.open", "open browser"),   Map.entry("web.read", "read page"),
        Map.entry("web.goto", "open page"),      Map.entry("fs.read", "read file"),
        Map.entry("fs.write", "write file"),     Map.entry("fs.find", "find file"),
        Map.entry("fs.list", "list folder"),     Map.entry("fs.edit", "edit file"),
        Map.entry("fs.move", "move file"),       Map.entry("ask", "answer"),
        Map.entry("image.look", "view image"),   Map.entry("image.generate", "make image"),
        Map.entry("screen.read", "read screen"), Map.entry("shell.run", "run command"),
        Map.entry("code.map", "map code"),       Map.entry("app.open", "open app"),
        Map.entry("photo.show", "show photo"),   Map.entry("video.show", "play video"),
        Map.entry("link.check", "check link"));

    /** the one skill store. MUST be declared AFTER the static config it reads while constructing (PROMOTE_AT,
     *  MAX, STALE_MS) and the VERB map (used by label() during load) — Java runs static initialisers in textual
     *  order, so a singleton that loads persisted state at class-init has to come last, or it sees those fields
     *  still at their defaults (VERB null → NPE, STALE_MS 0 → every skill wrongly pruned). Do not move it up. */
    public static final Kaushal I = new Kaushal();

    /** a friendly, human render of a chain signature ("web.search -> ask" -> "search web → answer"). Pure. */
    static String label(String chain) {
        if (chain == null || chain.isBlank()) return "";
        String[] parts = chain.split(" -> ");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++)
            sb.append(i == 0 ? "" : " → ").append(VERB.getOrDefault(parts[i].strip(), parts[i].strip()));
        return sb.toString();
    }

    /** trim a goal to a short, clean example line (whitespace collapsed, capped, tabs/newlines stripped). Pure. */
    static String distillGoal(String goal) {
        if (goal == null) return "";
        String g = goal.strip().replaceAll("\\s+", " ");
        return g.length() > 60 ? g.substring(0, 60).strip() + "…" : g;
    }

    // ================================ housekeeping ================================

    /** drop chains unused past the stale horizon (keeps the repertoire honest). */
    private void prune(long now) {
        byChain.values().removeIf(s -> now - s.lastAt > STALE_MS);
    }

    /** when the store is full, evict the weakest chain: fewest uses, oldest last-use. */
    private void evictWeakest() {
        String weakest = null; Skill w = null;
        for (Map.Entry<String, Skill> e : byChain.entrySet()) {
            Skill s = e.getValue();
            if (w == null || s.uses < w.uses || (s.uses == w.uses && s.lastAt < w.lastAt)) { w = s; weakest = e.getKey(); }
        }
        if (weakest != null) byChain.remove(weakest);
    }

    // ---- persistence (atomic TSV: chain \t uses \t firstAt \t lastAt \t exampleGoal) ----
    private void load() {
        if (!Files.exists(file)) return;
        try {
            long now = System.currentTimeMillis();
            for (String line : Files.readAllLines(file)) {
                if (line.isBlank()) continue;
                String[] p = line.split("\t", 5);
                if (p.length < 4) continue;
                try {
                    Skill s = new Skill(p[0], label(p[0]), Long.parseLong(p[2].strip()), p.length >= 5 ? p[4] : "");
                    s.uses = Math.max(0, Integer.parseInt(p[1].strip()));
                    s.lastAt = Long.parseLong(p[3].strip());
                    if (now - s.lastAt <= STALE_MS) byChain.put(p[0], s);   // skip stale on load
                } catch (NumberFormatException ignore) {}
            }
            while (byChain.size() > MAX) evictWeakest();
        } catch (IOException e) {
            System.out.println("  kaushal load failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Skill s : byChain.values()) {
                String ex = s.exampleGoal == null ? "" : s.exampleGoal.replace('\t', ' ').replace('\n', ' ');
                sb.append(s.chain).append('\t').append(s.uses).append('\t').append(s.firstAt)
                  .append('\t').append(s.lastAt).append('\t').append(ex).append('\n');
            }
            AppDirs.writeAtomic(file, sb.toString());
        } catch (IOException e) {
            System.out.println("  kaushal save failed: " + e.getMessage());
        }
    }
}
