import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sadhana (साधना - "disciplined practice / training") - the TRAINING-DATA FLYWHEEL. Vyom already remembers every
 * plan that truly WORKED ({@link PlanCache}, reinforced only on a full success). Sadhana turns those proven
 * goal -> plan pairs into fine-tuning examples in exactly the format {@code models/train/gen_dataset.py} emits
 * (MLX chat JSONL), appending the new, deduplicated, quality-gated ones to {@code models/train/data/train.jsonl}.
 * So Vyom's offline self learns from his OWN best behaviour - the data bottleneck the training README calls out
 * ("more, higher-quality examples beat more iterations every time").
 *
 * It ONLY prepares DATA - it never trains (that is a separate, opt-in, compute-heavy step run by hand). It reads
 * PlanCache and writes one file inside the project (inside the {@link Seema} boundary); a bad or empty run is a
 * clean no-op. The formatting + gating core is pure + static, so it is fully unit-testable without any state.
 */
public final class Sadhana {

    /** the exact system prompt the training set uses (kept in sync with gen_dataset.py's SYSTEM). */
    static final String SYSTEM =
        "You are Vyom, a personal AI agent on Yash's Mac. Speak warmly and plainly - concise, honest, never claiming to be a person - "
      + "call him 'sir' or 'boss' naturally. Understand a short message as a follow-up to the conversation. "
      + "For an action, reply ONLY with tool steps in the format: toolname | key=value  (one per line, "
      + "use ${n} to reference step n). For a plain question, answer directly.";

    private static final int MIN_SCORE = 1;      // a pair must be net-positive (wins > losses) to be trusted
    private static final int MAX_ROWS  = 2000;   // cap the dataset so it can't grow without bound

    private final PlanCache planCache;   // proven tool plans (goal -> plan) - teaches FORMAT + behaviour
    private final Pratibha pratibha;     // settled Q&A (question -> answer) - carries KNOWLEDGE into the weights (may be null)
    private final Path dataFile;

    private static Path defaultData() {
        // The dataset lives in the project source tree (training is a dev/build-time activity). In a dev checkout
        // cwd is the project root; in a packaged app the folder is absent and export() is a graceful no-op.
        return Paths.get(System.getProperty("user.dir", "."), "models", "train", "data", "train.jsonl");
    }

    public Sadhana(PlanCache planCache) { this(planCache, null, defaultData()); }

    /** the full flywheel: proven plans AND settled knowledge feed the offline model's training set. */
    public Sadhana(PlanCache planCache, Pratibha pratibha) { this(planCache, pratibha, defaultData()); }

    /** test seam / explicit target: back the flywheel with a specific dataset file. */
    public Sadhana(PlanCache planCache, Path dataFile) { this(planCache, null, dataFile); }

    public Sadhana(PlanCache planCache, Pratibha pratibha, Path dataFile) {
        this.planCache = planCache;
        this.pratibha = pratibha;
        this.dataFile = dataFile;
    }

    /**
     * Mine PlanCache's proven pairs into new training rows and append them. Returns how many were added (0 when
     * there is nothing new, the pipeline folder is absent, or on any I/O trouble - always a clean no-op).
     */
    public synchronized int export() {
        if (dataFile == null) return 0;

        List<String> existing;
        try {
            existing = Files.exists(dataFile) ? Files.readAllLines(dataFile) : new ArrayList<>();
        } catch (Exception e) {
            return 0;
        }
        // Self-heal the dataset: rows that fail the language gate (a wrong-script answer exported before the gate
        // existed) are removed before anything new is added, so the next fine-tune can never learn them.
        List<String> clean = scrubRows(existing);
        if (clean.size() < existing.size()) {
            try {
                AppDirs.writeAtomic(dataFile, clean.isEmpty() ? "" : String.join("\n", clean) + "\n");
                System.out.println("  sadhana: removed " + (existing.size() - clean.size()) + " row(s) that failed the answer-quality gate (wrong language / claims to be human) from the training set");
                existing = clean;
            } catch (Exception e) { Fault.note("sadhana-scrub", e); }
        }
        Set<String> have = existingGoals(existing);
        int budget = MAX_ROWS - existing.size();
        if (budget <= 0) return 0;   // dataset already at the cap

        List<String> add = new ArrayList<>();

        // 1. proven tool PLANS (goal -> plan): teaches Vyom's own successful behaviour + exact step format.
        if (planCache != null) {
            for (Map.Entry<String, List<Step>> en : planCache.winners(MIN_SCORE).entrySet()) {
                if (add.size() >= budget) break;
                String goal = en.getKey();
                if (!qualityGoal(goal) || have.contains(norm(goal))) continue;
                String assistant = renderPlan(en.getValue());
                if (assistant.isBlank()) continue;
                add.add(row(goal, assistant));
                have.add(norm(goal));
            }
        }

        // 2. settled Q&A (question -> answer): this is the FINAL DESTINATION of what Vyom has come to KNOW - his
        // gathered/confirmed knowledge, distilled into stable high-confidence answers (Pratibha only ever holds
        // those), folded into his own weights so he can answer it offline in his voice, not just retrieve it.
        if (pratibha != null) {
            for (Map.Entry<String, String> en : pratibha.entries().entrySet()) {
                if (add.size() >= budget) break;
                String q = en.getKey();
                String a = en.getValue();
                if (!qualityGoal(q) || !qualityAnswer(a) || !AnswerQuality.languageOk(q, a) || Atma.claimsHuman(a)
                        || have.contains(norm(q))) continue;
                add.add(row(q, a.strip()));
                have.add(norm(q));
            }
        }

        if (add.isEmpty()) return 0;

        try {
            if (dataFile.getParent() != null && !Files.exists(dataFile.getParent())) return 0;  // no pipeline -> no-op
            StringBuilder sb = new StringBuilder();
            for (String r : add) sb.append(r).append("\n");
            Files.writeString(dataFile, sb.toString(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            return 0;
        }
        return add.size();
    }

    /** true when the parent pipeline folder exists, so a caller can tell "nothing new" from "no pipeline here". */
    public boolean pipelinePresent() {
        return dataFile != null && dataFile.getParent() != null && Files.exists(dataFile.getParent());
    }

    // ---- pure formatting + gating core (unit-tested without any state) ------------------------------------

    /** render a plan as the assistant's tool-step string, exactly the format the dataset + planner use. */
    static String renderPlan(List<Step> plan) {
        if (plan == null || plan.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Step s : plan) {
            if (s == null || s.tool() == null) continue;
            if (sb.length() > 0) sb.append("\n");
            sb.append(s.tool());
            if (s.args() != null)
                for (Map.Entry<String, Object> e : s.args().entrySet())
                    sb.append(" | ").append(e.getKey()).append("=")
                      .append(String.valueOf(e.getValue()).replace("\n", "\\n"));
        }
        return sb.toString();
    }

    /** one MLX chat-format JSONL row {system, user goal, assistant response}, properly JSON-escaped via Gson. */
    static String row(String goal, String assistant) {
        JsonArray msgs = new JsonArray();
        msgs.add(msg("system", SYSTEM));
        msgs.add(msg("user", goal));
        msgs.add(msg("assistant", assistant));
        JsonObject root = new JsonObject();
        root.add("messages", msgs);
        return root.toString();
    }

    private static JsonObject msg(String role, String content) {
        JsonObject o = new JsonObject();
        o.addProperty("role", role);
        o.addProperty("content", content);
        return o;
    }

    private static final Set<String> TRIVIAL = Set.of(
        "hi", "hey", "hello", "yo", "ok", "okay", "thanks", "thank you", "yes", "no", "bye", "test", "sup", "hii");

    /** is this goal worth training on? long enough, more than one word, not a greeting/ack, not a giant blob. */
    static boolean qualityGoal(String goal) {
        if (goal == null) return false;
        String g = norm(goal);
        if (g.length() < 8 || g.length() > 160) return false;
        if (g.split(" ").length < 2) return false;
        return !TRIVIAL.contains(g.replaceAll("[!.?,]+$", ""));
    }

    /** is this answer worth training on as a Q&A pair? non-blank and a sensible length (not a fragment/blob). */
    /** Training rows whose user/assistant text pass the language gate and never claim the speaker is human
     *  (unparseable lines are kept untouched). */
    static List<String> scrubRows(List<String> lines) {
        List<String> out = new ArrayList<>();
        if (lines == null) return out;
        for (String line : lines) {
            if (line == null || line.isBlank()) continue;
            try {
                com.google.gson.JsonArray msgs = com.google.gson.JsonParser.parseString(line).getAsJsonObject().getAsJsonArray("messages");
                StringBuilder u = new StringBuilder(), a = new StringBuilder();
                if (msgs != null) for (com.google.gson.JsonElement m : msgs) {
                    com.google.gson.JsonObject o = m.getAsJsonObject();
                    String role = o.has("role") ? o.get("role").getAsString() : "";
                    String c = o.has("content") && !o.get("content").isJsonNull() ? o.get("content").getAsString() : "";
                    if (role.equals("user")) u.append(c).append(' ');
                    else if (role.equals("assistant")) a.append(c).append(' ');
                }
                if (!AnswerQuality.languageOk(u.toString(), a.toString())) continue;
                if (Atma.claimsHuman(a.toString())) continue;   // never train the model to say it is a person
            } catch (Exception notJson) { /* keep a line we can't read — never destroy data we don't understand */ }
            out.add(line);
        }
        return out;
    }

    static boolean qualityAnswer(String answer) {
        if (answer == null) return false;
        String s = answer.strip();
        return s.length() >= 8 && s.length() <= 1200;
    }

    /** the user goals already present in the dataset (normalised), so we never add a duplicate. */
    static Set<String> existingGoals(List<String> lines) {
        Set<String> out = new HashSet<>();
        if (lines == null) return out;
        for (String line : lines) {
            if (line == null || line.isBlank()) continue;
            try {
                JsonObject o = JsonParser.parseString(line).getAsJsonObject();
                for (JsonElement m : o.getAsJsonArray("messages")) {
                    JsonObject mo = m.getAsJsonObject();
                    if ("user".equals(mo.get("role").getAsString()))
                        out.add(norm(mo.get("content").getAsString()));
                }
            } catch (Exception ignored) {
                // a malformed line just contributes no known goal; it never blocks an export.
            }
        }
        return out;
    }

    private static String norm(String s) {
        return s == null ? "" : s.strip().toLowerCase().replaceAll("\\s+", " ");
    }
}
