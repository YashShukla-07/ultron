import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * PlannerPrompt — the LEAN planner prompt. The full prompt sent every tool's long description, every tool-specific
 * rule and a second copy of every tool hint: 13.6–15.2k tokens. Offline that is far past the 8,192-token window, so
 * Ollama kept only the LAST 4,098 tokens and the planner never saw its header, directives or tool catalog; online it
 * is past Groq's 8,000 tokens-per-minute cap, so the Groq seat answered 413 on every plan.
 *
 * The lean prompt keeps every tool VISIBLE and every general rule, and spends detail only where the goal points:
 *   STABLE (identical every turn — registered with {@link PromptCache}, so it is also the cached prefix):
 *     header + directives, ALL tools as one-liners, the general rules, the chaining examples;
 *   VOLATILE (this goal only):
 *     full description + WHEN hint for the tools most likely needed, the tool-specific rules that bear on the goal,
 *     the environment/memory/lessons/playbook/conversation context, then the goal.
 * Relevance is deterministic word overlap (no model call): a tool-specific rule whose text matches the goal pulls in
 * the tools it names, then tools score on name/description/hint overlap. ask, web.search and web.fetch are always
 * detailed. VYOM_PLANNER_LEAN=0 restores the full prompt exactly.
 */
public final class PlannerPrompt {

    private PlannerPrompt() {}

    static final boolean DEFAULT_ON = true;

    /** Is the lean planner prompt on? VYOM_PLANNER_LEAN in {0,false,no,off} restores the full prompt. */
    public static boolean lean() {
        try {
            String v = Env.get("VYOM_PLANNER_LEAN");
            if (v == null || v.isBlank()) return DEFAULT_ON;
            String s = v.trim().toLowerCase();
            if (s.equals("0") || s.equals("false") || s.equals("no") || s.equals("off")) return false;
            if (s.equals("1") || s.equals("true") || s.equals("yes") || s.equals("on")) return true;
            return DEFAULT_ON;
        } catch (Exception e) { return DEFAULT_ON; }
    }

    /** Tools that get full detail on every plan (the planner's everyday vocabulary). */
    static final List<String> ALWAYS_DETAILED = List.of("ask", "web.search", "web.fetch");
    /** At most this many goal-scored tools get full detail (plus ALWAYS_DETAILED and rule-named tools). */
    static final int MAX_SCORED = 6;
    /** A compact catalog line keeps the description's first clause, up to this many chars. */
    static final int COMPACT_DESC = 56;
    /** Lean context budgets (chars): recalled notes (memory/lessons/playbook/skills) and the conversation. Both are
     *  token-dense (Hinglish, markdown, long past answers), and either alone could push the prompt past the window. */
    static int recallChars() { return Math.max(0, Env.i("VYOM_PLANNER_RECALL_CHARS", 1200)); }
    static int convChars()   { return Math.max(0, Env.i("VYOM_PLANNER_CONV_CHARS", 2000)); }
    /** The agentic replan's step-trace budget (chars). The trace accumulates every tool result so far and is the
     *  one piece that grows without bound — renderTrace caps each STEP at 20k, but several big steps (a file find,
     *  a few web fetches) still stack to tens of thousands of chars, which is what pushed nextAction past Groq's
     *  8k-TPM cap (a 413 on the replan) even after the catalog was leaned. */
    static int traceChars()  { return Math.max(0, Env.i("VYOM_PLANNER_TRACE_CHARS", 8000)); }

    private static final Set<String> STOP = Set.of(
        "the", "and", "for", "you", "your", "with", "from", "that", "this", "what", "whats", "how", "can", "please",
        "about", "are", "was", "were", "its", "it's", "into", "onto", "out", "all", "any", "some", "just", "now", "get",
        "give", "tell", "want", "need", "like", "use", "using", "then", "them", "they", "him", "his", "her", "our",
        "one", "not", "but", "has", "have", "had", "will", "would", "should", "could", "there", "here", "when", "where",
        "which", "who", "why", "also", "only", "very", "much", "more", "most", "than", "too", "via", "per", "yes",
        "args", "arg", "optional", "goal", "tool", "tools", "step", "steps", "user");

    /** The content words of a text: lowercased, split on non-alphanumerics, stopwords and 1-2 letter words dropped,
     *  plural/-ing/-ed folded so "messages"/"messaging" meet "message". Pure. */
    static Set<String> words(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null) return out;
        for (String w : text.toLowerCase().split("[^a-z0-9]+")) {
            if (w.length() < 3 || STOP.contains(w)) continue;
            out.add(stem(w));
        }
        return out;
    }

    private static String stem(String w) {
        if (w.length() > 5 && w.endsWith("ing")) return w.substring(0, w.length() - 3);
        if (w.length() > 4 && w.endsWith("ed")) return w.substring(0, w.length() - 2);
        if (w.length() > 4 && (w.endsWith("sses") || w.endsWith("xes") || w.endsWith("zes") || w.endsWith("ches") || w.endsWith("shes")))
            return w.substring(0, w.length() - 2);
        if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) return w.substring(0, w.length() - 1);
        return w;
    }

    /** Do two content words meet? Equal, or one is a prefix of the other and the shorter has ≥5 letters
     *  ("remind" ↔ "reminders", "transcribe" ↔ "transcription"), so short words never over-match. */
    static boolean meets(String a, String b) {
        if (a.equals(b)) return true;
        String s = a.length() <= b.length() ? a : b, l = s == a ? b : a;
        return s.length() >= 5 && l.startsWith(s);
    }

    private static boolean hit(String w, Set<String> text) {
        if (text.contains(w)) return true;
        for (String t : text) if (meets(w, t)) return true;
        return false;
    }

    private static int overlap(Set<String> a, Set<String> b) {
        int n = 0;
        for (String w : a) if (hit(w, b)) n++;
        return n;
    }

    // ---- catalog lines ----

    static String args(Tool t) {
        List<String> names = t.argNames() == null ? List.of() : t.argNames();
        return names.isEmpty() ? "no arguments" : String.join(", ", names);
    }

    /** The tool's planner hint, single line, never throwing (mirrors AiPlanner.safeHint). */
    static String hint(Tool t) {
        try {
            String h = t.planHint();
            return h == null ? "" : h.replace('\n', ' ').replace('\r', ' ').strip();
        } catch (Throwable ignored) { return ""; }
    }

    /** The full catalog line — identical to the legacy catalog's line for this tool. */
    static String fullLine(Tool t) {
        String desc = t.description() == null ? "" : t.description();
        String h = hint(t);
        return "- " + t.name() + " (" + args(t) + "): " + desc + (h.isEmpty() ? "" : "  [WHEN: " + h + "]") + "\n";
    }

    /** A one-line catalog entry: name, args, and the description's first clause. */
    static String compactLine(Tool t) {
        return "- " + t.name() + " (" + args(t) + "): " + firstClause(t.description()) + "\n";
    }

    static String firstClause(String desc) {
        if (desc == null) return "";
        String d = desc.replace('\n', ' ').strip();
        int cut = d.length();
        for (String sep : new String[]{". ", " - ", " — ", "; ", " (", ": "}) {
            int i = d.indexOf(sep);
            if (i > 12 && i < cut) cut = i;
        }
        d = d.substring(0, cut).strip();
        if (d.endsWith(".")) d = d.substring(0, d.length() - 1);
        if (d.length() > COMPACT_DESC) {
            int sp = d.lastIndexOf(' ', COMPACT_DESC);
            d = d.substring(0, sp > 20 ? sp : COMPACT_DESC) + "…";
        }
        return d;
    }

    // ---- rules ----

    /** Is this rule entry tool-specific ("To X, use Y" / the birthdays rule / the schedule example that follows its
     *  rule)? Everything else is general planning discipline and is always kept. */
    static boolean isToolRule(String rule) {
        if (rule == null) return false;
        return rule.startsWith("- To ") || rule.startsWith("- For BIRTHDAYS")
            || rule.startsWith("- UNDERSTANDING CODE")   // the code tool's op/path/symbol discipline — travels to the tail beside `code`
            || rule.startsWith("Example - goal:") || rule.startsWith("schedule | ");
    }

    /** Group the rule entries: a line that isn't a bullet ("Example - goal: …", "schedule | …") belongs to the bullet
     *  before it, so a tool rule and its worked example travel together. */
    static List<String> group(List<String> rules) {
        List<String> out = new ArrayList<>();
        for (String r : rules) {
            if (!out.isEmpty() && !r.startsWith("- ") && !r.startsWith("Rules:")) out.set(out.size() - 1, out.get(out.size() - 1) + r);
            else out.add(r);
        }
        return out;
    }

    /** Registered tool names that a text mentions (as whole tokens, so "ask" in "task" doesn't count). */
    static Set<String> toolsNamed(String text, List<Tool> tools) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null) return out;
        for (Tool t : tools) {
            if (t == null || t.name() == null) continue;
            String n = java.util.regex.Pattern.quote(t.name());
            if (java.util.regex.Pattern.compile("(?<![A-Za-z0-9.])" + n + "(?![A-Za-z0-9])").matcher(text).find()) out.add(t.name());
        }
        return out;
    }

    /** The first {@code max} chars of {@code s}, cut back to a line break (highest-ranked notes come first). */
    static String headWithin(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        int cut = s.lastIndexOf('\n', max);
        return cut > 0 ? s.substring(0, cut + 1) + "\n" : "";
    }

    /**
     * The conversation context within {@code max} chars, keeping what a plan needs most: the condensed older summary
     * goes first, then the oldest turns, so the "Recent conversation" header and the LATEST turns survive. Pure.
     */
    static String conversationWithin(String conv, int max) {
        if (conv == null) return "";
        if (conv.length() <= max) return conv;
        int r = conv.indexOf("Recent conversation");
        String recent = r >= 0 ? conv.substring(r) : conv;
        if (recent.length() <= max) return recent;
        int nl = recent.indexOf('\n');
        String header = r >= 0 && nl > 0 ? recent.substring(0, nl + 1) : "";
        String turns = header.isEmpty() ? recent : recent.substring(nl + 1);
        int budget = max - header.length();
        if (budget <= 0) return "";
        // drop whole turns from the front until the rest fits
        int start = 0;
        while (turns.length() - start > budget) {
            int next = turns.indexOf("\nUser: ", start + 1);
            if (next < 0) { start = Math.max(0, turns.length() - budget); break; }
            start = next + 1;
        }
        return header + turns.substring(start);
    }

    /**
     * The agentic-replan step trace within {@code max} chars, keeping the MOST RECENT steps — the ones the next
     * action actually depends on — and eliding whole earlier steps from the front. The leading header line is kept
     * and the tail is trimmed to a clean line boundary. Pure; returns the trace unchanged when it already fits.
     */
    static String traceWithin(String trace, int max) {
        if (trace == null) return "";
        if (trace.length() <= max) return trace;
        int nl = trace.indexOf('\n', trace.startsWith("\n") ? 1 : 0);
        String header = nl >= 0 ? trace.substring(0, nl + 1) : "";
        String body   = nl >= 0 ? trace.substring(nl + 1) : trace;
        String marker = "[… earlier steps elided to fit]\n";
        int budget = max - header.length() - marker.length();
        if (budget <= 0) return headWithin(trace, max);
        if (body.length() <= budget) return header + body;
        String tail = body.substring(body.length() - budget);
        int cut = tail.indexOf('\n');                    // start the kept tail on a clean line
        if (cut >= 0 && cut < tail.length() - 1) tail = tail.substring(cut + 1);
        return header + marker + tail;
    }

    /** The lean per-goal context: the environment (date) whole, recalled notes and the conversation each bounded. */
    static String context(String env, String recall, String conv) {
        return (env == null ? "" : env) + headWithin(recall, recallChars()) + conversationWithin(conv, convChars());
    }

    /** The lean prompt's pieces for one goal. */
    static final class Selection {
        final Set<String> detailed;          // tool names that get the full line
        final List<String> toolRules;        // tool-specific rule entries kept for this goal
        Selection(Set<String> detailed, List<String> toolRules) { this.detailed = detailed; this.toolRules = toolRules; }
    }

    /** At most this many tool-specific rules are kept for one goal. */
    static final int MAX_RULES = 4;
    /** A rule (or tool) needs this much rarity-weighted overlap with the goal to count as matching. */
    static final double MATCH_MIN = 2.5;
    /** A tool rule matched by ONE word only counts when that word is very rare (in ≤2 documents, e.g. "whatsapp",
     *  "clipboard", "transcribe") — a single common-ish word ("time", "call") is not evidence the rule applies. */
    static final double SINGLE_WORD_MIN = 4.0;
    /** A goal word "names" a tool when it meets a part of the tool's name and is at least this rare. */
    static final double NAME_MIN = 2.0;

    /** Rarity weight per word over all tool texts + tool rules (IDF): "open"/"file"/"app" appear everywhere and
     *  weigh little; "whatsapp"/"birthday"/"transcribe" are rare and decide. Pure. */
    static java.util.Map<String, Double> idf(List<Tool> tools, List<String> rules) {
        List<Set<String>> docs = new ArrayList<>();
        for (Tool t : tools) if (t != null && t.name() != null) docs.add(toolWords(t));
        for (String r : rules) docs.add(words(r));
        java.util.Map<String, Integer> df = new java.util.HashMap<>();
        for (Set<String> d : docs) for (String w : d) df.merge(w, 1, Integer::sum);
        java.util.Map<String, Double> out = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, Integer> e : df.entrySet())
            out.put(e.getKey(), Math.log((docs.size() + 1.0) / (e.getValue() + 0.5)));
        return out;
    }

    private static Set<String> toolWords(Tool t) {
        Set<String> w = words(t.name().replace('.', ' '));
        w.addAll(words(hint(t)));
        w.addAll(words(t.description()));
        return w;
    }

    private static double weighted(Set<String> goal, Set<String> text, java.util.Map<String, Double> idf) {
        double s = 0;
        for (String w : goal) {
            if (text.contains(w)) { s += idf.getOrDefault(w, 0.0); continue; }
            for (String t : text) if (meets(w, t)) { s += idf.getOrDefault(t, 0.0); break; }
        }
        return s;
    }

    /**
     * Choose what this goal gets in full, by rarity-weighted word overlap ({@link #idf}). Tools score 3× on their
     * name, 2× on their hint, 1× on their description; the top {@link #MAX_SCORED} reaching {@link #MATCH_MIN} are
     * detailed, plus any tool the goal names by a rare-enough word ({@link #NAME_MIN}), plus ALWAYS_DETAILED. Up to
     * {@link #MAX_RULES} tool-specific rules are kept, in priority order: (A) a rule for a tool the goal named;
     * (B) rules whose text matches the goal (≥2 shared words reaching MATCH_MIN, or one very rare word reaching
     * {@link #SINGLE_WORD_MIN}), best first; (C) a rule naming ≥2 of the chosen specific tools. Kept rules pull in
     * the tools they name. Pure.
     */
    static Selection select(String goal, List<Tool> tools, List<String> groupedToolRules) {
        Set<String> g = words(goal);
        java.util.Map<String, Double> idf = idf(tools, groupedToolRules);
        Set<String> detailed = new LinkedHashSet<>();
        // Tools the goal names BY NAME with a word rare enough to mean it ("remind" -> reminders, "clipboard"-ish names),
        // not a common word like "open" that every app tool shares.
        Set<String> named = new LinkedHashSet<>();
        List<Object[]> scored = new ArrayList<>();
        for (Tool t : tools) {
            if (t == null || t.name() == null) continue;
            double byName = weighted(g, words(t.name().replace('.', ' ')), idf);
            if (byName >= NAME_MIN) named.add(t.name());
            double sc = 3 * byName + 2 * weighted(g, words(hint(t)), idf) + weighted(g, words(t.description()), idf);
            if (sc >= MATCH_MIN) scored.add(new Object[]{t.name(), sc});
        }
        // Rules, in priority order: (A) how to use a tool the goal named; (B) rules whose text matches the goal, best
        // first; (C) rules naming >=2 of the chosen specific tools. At most MAX_RULES; each pulls in the tools it names.
        Set<String> kept = new LinkedHashSet<>();
        for (String r : groupedToolRules) {
            if (kept.size() >= MAX_RULES) break;
            for (String n : toolsNamed(r, tools)) if (named.contains(n)) { kept.add(r); break; }
        }
        List<Object[]> ruleScores = new ArrayList<>();
        for (String r : groupedToolRules) {
            Set<String> rw = words(r);
            double sc = weighted(g, rw, idf);
            int hits = overlap(g, rw);
            if ((hits >= 2 && sc >= MATCH_MIN) || sc >= SINGLE_WORD_MIN) ruleScores.add(new Object[]{r, sc});
        }
        ruleScores.sort((x, y) -> Double.compare((Double) y[1], (Double) x[1]));
        for (Object[] rs : ruleScores) if (kept.size() < MAX_RULES) kept.add((String) rs[0]);
        for (String r : kept) detailed.addAll(toolsNamed(r, tools));
        scored.sort((x, y) -> Double.compare((Double) y[1], (Double) x[1]));
        for (int i = 0; i < Math.min(MAX_SCORED, scored.size()); i++) detailed.add((String) scored.get(i)[0]);
        detailed.addAll(named);
        for (String a : ALWAYS_DETAILED) for (Tool t : tools) if (t != null && a.equals(t.name())) detailed.add(a);
        for (String r : groupedToolRules) {
            if (kept.size() >= MAX_RULES || kept.contains(r)) continue;
            int n2 = 0;
            for (String n : toolsNamed(r, tools)) if (detailed.contains(n) && !ALWAYS_DETAILED.contains(n)) n2++;
            if (n2 >= 2) kept.add(r);
        }
        // (D) A DEDICATED how-to rule — one that names exactly ONE detailed tool — is that tool's argument/path
        // discipline (e.g. the code tool's "op=map (optional path=subdir) / op=find | symbol=X"). When that tool is
        // being detailed, keep its rule so the discipline travels into the per-goal tail BESIDE the tool, where the
        // model plans — not stranded in the far-off general block. This closes f962827's 1/30 code-case miss (LEAN
        // added a stray path= to `code | op=find`): the find/path discipline is now always in the tail on a code step.
        for (String r : groupedToolRules) {
            if (kept.size() >= MAX_RULES || kept.contains(r)) continue;
            int n1 = 0;
            for (String n : toolsNamed(r, tools)) if (detailed.contains(n) && !ALWAYS_DETAILED.contains(n)) n1++;
            if (n1 == 1) kept.add(r);
        }
        List<String> ordered = new ArrayList<>();
        for (String r : groupedToolRules) if (kept.contains(r)) ordered.add(r);   // original rule order
        return new Selection(detailed, ordered);
    }

    /**
     * A LEAN tool catalog for the planner's SMALLER prompts — the mid-task re-plan sites (recoverStep,
     * critiquePlan, nextAction) that used to paste the FULL ~14k-token catalog of every tool's long description.
     * Online that pushed each one past Groq's 8,000 tokens-per-minute cap (a 413 on every re-plan); offline it blew
     * the 8,192-token window. Same shape as {@link #build}'s catalog: every tool as a one-line entry (so the model
     * still SEES all of them), then the FULL lines only for the tools this goal is most likely to need. Pure.
     */
    public static String leanCatalog(List<Tool> tools, String goal) {
        StringBuilder sb = new StringBuilder();
        for (Tool t : tools) if (t != null && t.name() != null && !t.name().isBlank()) sb.append(compactLine(t));
        Selection sel = select(goal, tools, List.of());
        sb.append("\nDetails for the tools most likely needed:\n");
        for (Tool t : tools) if (t != null && sel.detailed.contains(t.name())) sb.append(fullLine(t));
        return sb.toString();
    }

    /**
     * Assemble the lean prompt. {@code header} is the planner's fixed opening (persona + directives),
     * {@code folders} the file-tool folder note, {@code rules} the planner's ordered rule entries, {@code context}
     * the per-goal environment/memory/lessons/playbook/conversation blocks.
     */
    static String build(String header, List<Tool> tools, String folders, List<String> rules, String examples,
                        String context, String errorNote, String goal) {
        List<String> grouped = group(rules);
        List<String> general = new ArrayList<>(), toolRules = new ArrayList<>();
        for (String r : grouped) (isToolRule(r) ? toolRules : general).add(r);

        StringBuilder stable = new StringBuilder(header);
        stable.append("## AVAILABLE TOOLS (every tool, one line each — the ones most likely needed are detailed further down)\n");
        for (Tool t : tools) if (t != null && t.name() != null && !t.name().isBlank()) stable.append(compactLine(t));
        stable.append("\n").append(folders);
        // In this layout the conversation context comes AFTER the rules, so the one rule that points "above" at it
        // points below instead.
        for (String r : general) stable.append(r.replace("from the conversation context above", "from the conversation context below"));
        stable.append("\n").append(examples);
        String head = PromptCache.register(stable.toString());

        Selection sel = select(goal, tools, toolRules);
        StringBuilder vol = new StringBuilder("## DETAILS FOR THE TOOLS MOST LIKELY NEEDED\n");
        for (Tool t : tools) if (t != null && sel.detailed.contains(t.name())) vol.append(fullLine(t));
        vol.append("\n");
        if (!sel.toolRules.isEmpty()) {
            vol.append("Rules for those tools:\n");
            for (String r : sel.toolRules) vol.append(r);
            vol.append("\n");
        }
        vol.append(context).append(errorNote).append("\nGoal: ").append(goal).append("\n");
        return head + vol;
    }
}
