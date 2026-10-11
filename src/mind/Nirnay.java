/**
 * Nirnay (निर्णय - "determination") - the routing call, CHECKED BY A MODEL instead of trusted from a keyword table.
 *
 * Vyom's triage is a fast keyword pipeline: {@link Vivek} grades how hard a question is, {@link Grounding} decides
 * whether it needs live facts. It is free, instant, and right most of the time - but it fails in one specific,
 * expensive direction: FALSE-SIMPLE. A genuinely hard question phrased plainly ("is this the right way to structure
 * my app") hits no cue word, short-circuits to SIMPLE, and is then locked out of the multi-model debate, the depth
 * rubric AND the web grounding. Every quality system downstream inherits a judgement made by String.contains before
 * any model saw the words.
 *
 * Nirnay closes exactly that hole, and only that hole:
 *   - It runs ONLY in the dangerous quadrant - a message substantial enough to deserve a real read, on which the
 *     keywords returned the cheap verdict. Greetings, acknowledgements and one-word commands never pay for it.
 *   - It can only ever UPGRADE (SIMPLE -> MEDIUM/HARD, fresh NO -> YES). The worst case is slightly more thinking
 *     than strictly needed; it can NEVER make an answer shallower or less grounded than the keywords would have.
 *     That one-way property is what makes it safe to put in front of everything.
 *   - It is cached per question, and fail-safe: offline, erroring, cancelled or unparseable, the keyword verdict
 *     stands untouched. A classifier outage degrades Vyom to exactly today's behaviour, never worse.
 *
 * The gate, the prompt and the parser are pure + static, so the whole decision is unit-testable without a model.
 */
public final class Nirnay {

    /** the routing verdict for one request: how hard it is, and whether it needs live facts. */
    public record Read(Vivek.Level level, boolean fresh) {}

    /**
     * PHASE 3 (BRAIN-ROADMAP §D Phase 3) — the explicit, traceable escalation decision: whether the cheap
     * keyword gist ({@link Vivek#classify}) escalates to this model-checked re-triage, and WHY.
     *
     * <p>The trigger is <b>ambiguity</b>, never a keyword cue (P9 "fast gist then recurrent refinement — spend
     * depth only on ambiguous input"; Part 11 / P13 ACC "conflict → control"): the cheap pass is re-checked only
     * when it returned an easy / under-read verdict on a substantial, self-contained ask — the FALSE-SIMPLE
     * quadrant — where a wrong "easy" would actually cost something. A greeting, an acknowledgement, a settled
     * deep+grounded verdict, or a pasted payload never escalate.
     *
     * <ul>
     *   <li>{@code escalate} — does the re-check run? (identical, by construction, to {@link #worthAsking}.)</li>
     *   <li>{@code reason} — the ambiguity signal that fired, so the escalation is traceable in the LAP.</li>
     *   <li>{@code evc} — the Expected Value of Control of spending the re-check ({@link Dhyaan#expectedValueOfControl}):
     *       it rises with stakes and with the cheap pass's doubt. <b>Recorded, not yet gating</b> — the live
     *       decision is the ambiguity signal (parity with today); Phase 5 ({@code Bhaav}) will gate on this via
     *       {@link #escalationThreshold()}. This mirrors the Phase-2 EVC seam: the hook exists and is honest
     *       about doing nothing live yet.</li>
     * </ul>
     */
    public record Escalation(boolean escalate, String reason, double evc) {}

    /** fast, cheap cloud tier - this is a one-line classification, so latency matters more than depth. */
    private static final java.util.List<String> FAST_ORDER = java.util.List.of("groq", "mistral-small", "gemini");
    /** offline, the same read is done by the local workhorse rather than skipped. */
    private static final String FAST_LOCAL = "qwen2.5:7b";

    /** a request shorter than this many words is triage-trivial - never worth a classification round-trip. */
    static final int MIN_WORDS = 5;
    /** past this length it isn't a question being triaged, it's a payload (a pasted doc, a synthesis blob). */
    static final int MAX_CHARS = 400;

    private static final int MAX_CACHE = 256;
    /** verdicts already determined this run - the keyword inputs are a pure function of the goal, so this is sound. */
    private static final java.util.LinkedHashMap<String, Read> CACHE =
        new java.util.LinkedHashMap<>(64, 0.75f, true) {
            @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Read> e) { return size() > MAX_CACHE; }
        };

    private Nirnay() {}

    /**
     * Second-opinion the keyword triage. Returns the keyword verdict unchanged unless a model is reachable AND the
     * request sits in the dangerous quadrant AND the model judges it harder / more time-sensitive than the keywords
     * did. Never throws, never downgrades.
     */
    public static Read check(String goal, Vivek.Level kwLevel, boolean kwFresh, AiRouter router) {
        Read base = new Read(kwLevel == null ? Vivek.Level.SIMPLE : kwLevel, kwFresh);
        if (router == null || !worthAsking(goal, base.level(), base.fresh())) return base;
        if (SpeakStream.cancelled()) return base;

        String key = cacheKey(goal);
        synchronized (CACHE) {
            Read hit = CACHE.get(key);
            if (hit != null) return best(hit, base);   // a cached read still only ever raises this base
        }
        try {
            String reply;
            if (router.online() && router.cloudEnabled() && !router.clouds().isEmpty())
                // RACE the fast tier (parallel, fastest valid reply wins) rather than trying groq→mistral→gemini
                // one-by-one: this check sits IN FRONT of the answer, so its latency is added straight to
                // time-to-first-token for every substantial question. Racing returns at the speed of the fastest
                // of the three tiny classifiers instead of the head-of-line one. The verdict semantics are
                // unchanged - it is still one classification line, still parsed as an UPGRADE-ONLY read, still cached.
                reply = router.askCloudsRace(prompt(goal), FAST_ORDER);
            else if (router.localEnabled()) {
                TurnLap.faculty("triage");   // A0.1
                reply = router.askModel(offlineTriageModel(base.level()), prompt(goal));
            }
            else
                return base;
            Read r = parse(reply, base.level(), base.fresh());
            synchronized (CACHE) { CACHE.put(key, r); }
            return r;
        } catch (Exception e) {
            Fault.note("nirnay", e);   // the triage check failed - say so; the keyword verdict still stands
            return base;
        }
    }

    /** The local model for the offline read: {@link #FAST_LOCAL} (today), or — under VYOM_LOCAL_DEBATE_ONE_HEAVY —
     *  a model that is already resident, so the triage never loads the 7B on a turn the 30B will answer
     *  ({@link OllamaModels#triageModelFor}). */
    static String offlineTriageModel(Vivek.Level kwLevel) {
        if (!OllamaModels.localDebateOneHeavy()) return FAST_LOCAL;
        return OllamaModels.triageModelFor(OllamaModels.residentNames(),
                kwLevel != null && kwLevel != Vivek.Level.SIMPLE, Bodh.LOCAL_CHAIR, FAST_LOCAL);
    }

    // ---- pure logic (unit-tested without a model) --------------------------------------------------------

    /**
     * The dangerous quadrant: is this request worth spending a classification call on? Only when it is substantial
     * enough that a wrong "easy" verdict would actually cost something, and there is still something to upgrade.
     * Pure + static. Now a thin wrapper over {@link #decide} so the escalate decision has ONE source of truth
     * (the stakes term doesn't affect {@code escalate}, so every existing caller/test is unchanged).
     */
    static boolean worthAsking(String goal, Vivek.Level kwLevel, boolean kwFresh) {
        return decide(goal, kwLevel, kwFresh, 0.0).escalate();
    }

    /**
     * PHASE 3 — the explicit, ambiguity-driven escalation decision (see {@link Escalation}). Pure + static, so
     * the whole fast→escalate contract is unit-testable without a model. {@code stakes} (0..1, Dhyaan's salience)
     * feeds only the recorded {@code evc} (the Phase-5 seam) — it does NOT change WHETHER the turn escalates, so
     * today's behaviour is preserved exactly and the EVC hook stays honestly unwired.
     *
     * <p>No-escalate reasons: {@code trivial} (empty / too short to be worth a round-trip), {@code payload}
     * (too long — a pasted doc, not a question being triaged), {@code settled} (already graded deep AND grounded,
     * so an upgrade-only re-check can add nothing). Escalate reasons (both AMBIGUITY, never a keyword):
     * {@code ambiguity:false-simple} (the cheap pass graded a substantial ask SIMPLE) and
     * {@code ambiguity:under-read} (graded some depth but freshness / exact depth is still open).
     */
    static Escalation decide(String goal, Vivek.Level kwLevel, boolean kwFresh, double stakes) {
        Vivek.Level lvl = (kwLevel == null) ? Vivek.Level.SIMPLE : kwLevel;
        if (goal == null) return new Escalation(false, "trivial", 0.0);
        String g = goal.strip();
        if (g.isEmpty()) return new Escalation(false, "trivial", 0.0);
        if (g.length() > MAX_CHARS) return new Escalation(false, "payload", 0.0);
        // already graded hard AND already grounded -> nothing left for an upgrade-only check to add.
        if (kwFresh && lvl != Vivek.Level.SIMPLE) return new Escalation(false, "settled", 0.0);
        if (g.split("\\s+").length < MIN_WORDS) return new Escalation(false, "trivial", 0.0);

        // BRAIN-AUDIT #10 — ESCALATE on MEASURED AMBIGUITY, not length. The old gate escalated EVERY substantial
        // 5-word..400-char ask, so a settled lookup ("what is the capital of France") paid a model re-check in front
        // of time-to-first-token (driver C). Now a cheap, deterministic ambiguity score (evaluative/choice/
        // deliberative/open-ended markers — the properties that make the cheap keyword gist unreliable: P9 "spend
        // depth only on ambiguous input"; Part 11 ACC "conflict → control") is compared against the Bhaav-tuned
        // escalationThreshold() — which this consumes, closing the "read only by tests" gap. Under ACh (expected
        // uncertainty — "my cues are noisy") the threshold falls, so re-checks happen more readily; at rest it is
        // 0.15 exactly (Phase-5 parity). A clearly-unambiguous substantial ask no longer escalates.
        boolean falseSimple = (lvl == Vivek.Level.SIMPLE);
        double amb = ambiguity(g, lvl);
        double thr = escalationThreshold();
        double cheapConfidence = falseSimple ? CHEAP_CONFIDENCE_LOW : CHEAP_CONFIDENCE_MED;
        double evc = Dhyaan.expectedValueOfControl(stakes, cheapConfidence);
        if (amb < thr) return new Escalation(false, falseSimple ? "clear:simple" : "clear:read", evc);
        String reason = falseSimple ? "ambiguity:false-simple" : "ambiguity:under-read";
        return new Escalation(true, reason, evc);
    }

    // ---- the ambiguity measure (BRAIN-AUDIT #10): a cheap, deterministic read of how UNRELIABLE the keyword gist
    //      is for this request — the signals that mark a question as open-ended rather than a settled lookup. Pure +
    //      static + offline (no model), so the escalate contract stays unit-testable. ----

    /** evaluative asks — a request for a JUDGEMENT ("is this right/safe/sound", "would it be smarter") has no single
     *  determinate answer, so the keyword gist that graded it SIMPLE is inherently suspect. */
    private static final java.util.List<String> EVAL_CUES = java.util.List.of(
        "right way", "the right", "is it right", "is this right", "safe", "sound", "smarter", "better",
        "best way", "should i", "should we", "would it be", "worth", "makes sense", "a good idea", "good idea",
        "ought", "wise", "advisable", "overkill", "idiomatic", "correct way");
    /** a choice between alternatives — several options to WEIGH, not one fact to look up. */
    private static final java.util.List<String> CHOICE_CUES = java.util.List.of(
        " or ", " vs ", " versus ", "between", "instead of", "rather than", "which one", "which is better",
        "trade-off", "tradeoff", "trade off");
    /** deliberation / design — open engineering work (an approach, a plan, a refactor) rather than a lookup. */
    private static final java.util.List<String> DELIB_CUES = java.util.List.of(
        "approach", "plan", "structure", "design", "architect", "strategy", "refactor", "rewrit", "decide",
        "handle", "handling", "split", "migrate", "scale", "optimis", "optimiz", "debug", "troubleshoot");
    /** open-ended interrogatives — a "why / how do / should" question needs reasoning; the CLOSED quantitative
     *  "how many / how much / how old / how long / how far" are deliberately excluded (those are lookups). */
    private static final java.util.List<String> OPEN_Q = java.util.List.of(
        "why", "how do", "how should", "how can", "how to", "should i", "should we", "what if", "what's the best");

    /**
     * How ambiguous this request is for the cheap keyword gist, 0..1 (BRAIN-AUDIT #10). Pure + static. A closed
     * lookup ("what is the capital of France", "who wrote hamlet") scores near zero; an evaluative, multi-option or
     * open-ended ask scores high. A small base reflects the gist's own doubt (a substantial ask graded SIMPLE is the
     * FALSE-SIMPLE quadrant), below the resting threshold on its own, so a clean lookup does NOT escalate.
     */
    static double ambiguity(String goal, Vivek.Level kwLevel) {
        if (goal == null) return 0.0;
        String s = goal.toLowerCase();
        double a = (kwLevel == Vivek.Level.SIMPLE) ? 0.10 : 0.08;   // base doubt (below the resting threshold alone)
        if (Words.hasAny(s, EVAL_CUES))   a += 0.50;   // a judgement, no single answer
        if (Words.hasAny(s, CHOICE_CUES)) a += 0.50;   // alternatives to weigh
        if (Words.hasAny(s, DELIB_CUES))  a += 0.40;   // open design / deliberation
        if (Words.hasAny(s, OPEN_Q))      a += 0.30;   // open-ended interrogative (closed "how many/much" excluded)
        int parts = (s.contains(",") ? 1 : 0) + (Words.has(s, "and") ? 1 : 0) + (s.split("\\?").length > 2 ? 1 : 0);
        if (parts >= 2) a += 0.20;                      // a multi-part ask
        return a > 1.0 ? 1.0 : a;
    }

    /** the cheap keyword pass's assumed confidence when it graded a substantial ask SIMPLE — very low (this is
     *  exactly the false-SIMPLE quadrant), so the EVC of a re-check is high. Pure constant. */
    static final double CHEAP_CONFIDENCE_LOW = 0.20;
    /** the cheap pass's assumed confidence when it already graded some depth but freshness/depth is still open. */
    static final double CHEAP_CONFIDENCE_MED = 0.50;

    /**
     * The Bhaav-tuned escalation threshold (Phase 3 seam, tuned in Phase 5). ACh signals EXPECTED uncertainty (Part 02
     * §4 L115 "Expected uncertainty"; §10 L184 ACh means "my cues are known to be noisy"), so under ACh the threshold
     * FALLS — the cheap keyword gist is a noisy cue and earns a model re-check more readily. <b>Neutral-gain parity
     * (§E.4):</b> at the resting ACh level (0.5) the gain is exactly 1.0, so this returns {@link #ESCALATION_THRESHOLD}
     * (0.15) unchanged. Bounded to a sane band.
     *
     * <p><b>NE no longer raises it (BRAIN-AUDIT #4).</b> The Phase-5 "NE → escalate more sparingly, conserve" rested on
     * "NE = faster, shallower, tighter focus", which Part 02 does not say (§3 L85 high-tonic NE = "distractible,
     * scanning … exploration"; §11 L201 NE = "drop held beliefs and re-sample the world").
     *
     * <p><b>Now genuinely consumed (BRAIN-AUDIT #10).</b> {@link #decide} compares this threshold against the measured
     * {@link #ambiguity} to decide WHETHER to escalate — so this is read on the live triage path (via
     * {@link #worthAsking} → {@link #check}), not only by tests as the audit found. ACh lowering it means a noisier
     * cue earns a model re-check more readily. */
    public static double escalationThreshold() {
        double t = ESCALATION_THRESHOLD * Bhaav.gain(Bhaav.I.ach(), -0.4);
        return t < 0.03 ? 0.03 : (t > 0.40 ? 0.40 : t);
    }
    /** neutral default — Phase 5 ({@code Bhaav}) tunes {@link #escalationThreshold()} around this from ACh;
     *  at rest (neutral gain) the threshold equals this exactly. */
    static final double ESCALATION_THRESHOLD = 0.15;

    /** One readable LAP token for the triage decision (BRAIN-ROADMAP §D Phase 3 in-app verification): the cheap
     *  gist, the final level after any re-triage, and the ambiguity/stakes reason + EVC. Pure + static. */
    public static String traceLine(Vivek.Level gist, Vivek.Level finalLevel, Escalation esc) {
        String g = (gist == null) ? "SIMPLE" : gist.name();
        String step = (finalLevel != null && finalLevel != gist) ? g + "→" + finalLevel.name() : g;
        String ev = String.format(java.util.Locale.ROOT, "%.2f", esc == null ? 0.0 : esc.evc());
        String why = (esc == null) ? "-" : esc.reason();
        boolean up = (esc != null && esc.escalate());
        return "[gist=" + step + " escalate=" + up + " why=" + why + " evc=" + ev + "]";
    }

    /** the classification prompt - one strict line back, so the parse can be exact. Pure + static. */
    static String prompt(String goal) {
        return "You are the router for an AI assistant. Classify the request below. Judge the REQUEST ITSELF - what "
             + "a genuinely good answer would take - not how casually it happens to be worded.\n\n"
             + "Request: \"" + goal.strip() + "\"\n\n"
             + "Reply with ONE line in exactly this format, and nothing else:\n"
             + "LEVEL=<SIMPLE|MEDIUM|HARD> FRESH=<YES|NO>\n\n"
             + "LEVEL - how much reasoning a good answer needs:\n"
             + "  SIMPLE = a greeting, one settled fact, or a single-step lookup.\n"
             + "  MEDIUM = needs real explanation, a comparison, or a few steps of reasoning.\n"
             + "  HARD   = open-ended analysis, design, debugging, trade-offs, or several parts that must all be "
             + "answered to satisfy it.\n"
             + "FRESH - could a CORRECT answer depend on information that changes over time (who currently holds a "
             + "post, prices, versions, standings, scores, news, anything 'latest' or 'right now')? Answer YES if a "
             + "remembered answer could now be out of date, otherwise NO.";
    }

    /**
     * Parse the classifier's line, applied as an UPGRADE ONLY over the keyword verdict: a model that says SIMPLE
     * can never pull a keyword-HARD back down, and FRESH=NO can never turn grounding off. Anything unparseable
     * leaves the keyword verdict exactly as it was. Pure + static.
     */
    static Read parse(String reply, Vivek.Level kwLevel, boolean kwFresh) {
        Vivek.Level level = kwLevel == null ? Vivek.Level.SIMPLE : kwLevel;
        boolean fresh = kwFresh;
        if (reply == null || reply.isBlank()) return new Read(level, fresh);
        String up = reply.toUpperCase();

        Vivek.Level said = switch (token(up, "LEVEL=")) {
            case "HARD" -> Vivek.Level.HARD;
            case "MEDIUM" -> Vivek.Level.MEDIUM;
            case "SIMPLE" -> Vivek.Level.SIMPLE;
            default -> null;
        };
        if (said != null && rank(said) > rank(level)) level = said;     // upgrade only
        if (!fresh && token(up, "FRESH=").equals("YES")) fresh = true;  // upgrade only
        return new Read(level, fresh);
    }

    /** the letters immediately after {@code key}, or "" when the key isn't present. Pure + static. */
    private static String token(String s, String key) {
        int i = s.indexOf(key);
        if (i < 0) return "";
        int j = i + key.length(), k = j;
        while (k < s.length() && Character.isLetter(s.charAt(k))) k++;
        return s.substring(j, k);
    }

    /** the stronger of two reads, field by field - used so a cached verdict can still only raise a fresh base. */
    private static Read best(Read a, Read b) {
        return new Read(rank(a.level()) >= rank(b.level()) ? a.level() : b.level(), a.fresh() || b.fresh());
    }

    static int rank(Vivek.Level l) {
        return switch (l) { case SIMPLE -> 0; case MEDIUM -> 1; case HARD -> 2; case GOD_TIER -> 3; };
    }

    /** cache key: the goal, case- and whitespace-normalised, so trivial re-phrasings share a verdict. */
    private static String cacheKey(String goal) {
        return goal.toLowerCase().strip().replaceAll("\\s+", " ");
    }
}
