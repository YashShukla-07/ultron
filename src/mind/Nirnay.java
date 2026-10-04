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
            else if (router.localEnabled())
                reply = router.askModel(FAST_LOCAL, prompt(goal));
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

        // ESCALATE on ambiguity (P9 / Part 11 ACC conflict→control). The EVC is the value of the re-check:
        // stakes × the cheap pass's DOUBT (1 − cheapConfidence). Recorded for the trace + the Phase-5 seam.
        boolean falseSimple = (lvl == Vivek.Level.SIMPLE);
        String reason = falseSimple ? "ambiguity:false-simple" : "ambiguity:under-read";
        double cheapConfidence = falseSimple ? CHEAP_CONFIDENCE_LOW : CHEAP_CONFIDENCE_MED;
        double evc = Dhyaan.expectedValueOfControl(stakes, cheapConfidence);
        return new Escalation(true, reason, evc);
    }

    /** the cheap keyword pass's assumed confidence when it graded a substantial ask SIMPLE — very low (this is
     *  exactly the false-SIMPLE quadrant), so the EVC of a re-check is high. Pure constant. */
    static final double CHEAP_CONFIDENCE_LOW = 0.20;
    /** the cheap pass's assumed confidence when it already graded some depth but freshness/depth is still open. */
    static final double CHEAP_CONFIDENCE_MED = 0.50;

    /**
     * PHASE 3 EVC SEAM (BRAIN-ROADMAP §D Phase 3 deliverable 3; §B.2 EVC) — the single, well-named hook Phase 5
     * ({@code Bhaav} neuromodulation) will drive to move the escalation threshold: under arousal / novelty
     * (NE / ACh ↑) Vyom should escalate more freely; when calm and confident, more sparingly.
     *
     * <p><b>PHASE 5 (BRAIN-ROADMAP §D Phase 5) — the seam is now driven by {@link Bhaav}.</b> Per §C.3, NE =
     * arousal → <i>faster, shallower, tighter focus</i>, so under NE (low battery / error spike / deadline) the
     * threshold RISES — Vyom escalates more sparingly and conserves; ACh = attention under novelty/uncertainty,
     * so under ACh the threshold FALLS — Vyom investigates an ambiguous turn more readily. <b>Neutral-gain parity
     * (§E.4):</b> at the resting NE/ACh level (0.5) both gains are exactly 1.0, so this returns
     * {@link #ESCALATION_THRESHOLD} (0.15) unchanged — identical to Phase 3, and the Phase-3 seam test still holds.
     * The <i>live escalate decision</i> in {@link #decide} remains the ambiguity signal (upgrade-only, no quality
     * regression — Phase 5 does not DROP a needed escalation); this threshold is the EVC gate for the <i>optional</i>
     * spend and is surfaced in the trace. Bounded to a sane band so an extreme Bhaav can tune but never break it.
     *
     * <p>Flagged nuance (resolved): the Phase-3 log's forward-looking aside said "under NE/ACh ↑ escalate more
     * freely". The authoritative mapping is §C.3 + Part 02 (NE = faster/shallower/tighter), which this follows —
     * NE raises the bar (conserve under urgency), ACh lowers it (investigate novelty). The dossier governs. */
    public static double escalationThreshold() {
        double t = ESCALATION_THRESHOLD * Bhaav.gain(Bhaav.I.ne(), 0.5) * Bhaav.gain(Bhaav.I.ach(), -0.4);
        return t < 0.03 ? 0.03 : (t > 0.40 ? 0.40 : t);
    }
    /** neutral default — Phase 5 ({@code Bhaav}) tunes {@link #escalationThreshold()} around this from NE/ACh;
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
