import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

/**
 * Dwar (द्वार - "the gate") - Vyom's thalamic relay + gate. Nothing in the brain is on an open bus: the
 * thalamus gates almost all input to cortex and is <b>default-closed</b> (TRN feedforward inhibition);
 * conscious access requires crossing an ignition threshold. Dwar is that one place - context faculties
 * <i>publish</i> timestamped {@link Fresh} readings into channels, reasoning <i>reads</i> them through the
 * gate, and the answer path asks the gate what is <i>admitted</i> this turn.
 *
 * <p><b>Research anchors.</b> <b>P4</b> "gate everything; be default-closed" and <b>P2</b>'s single
 * freshness-enforcement point (docs/brain-research/00-synthesis.md); <b>Part 05</b> (thalamus: relay + gate,
 * the relay <i>holds no cache</i> - it forwards live, timestamped values and drops anything outside its
 * validity window; §11 SOFTWARE-REPLICATION NOTES are the direct blueprint for this class); <b>Part 23</b>
 * (global workspace / ignition - what enters the workspace goes <i>through</i> the gate). It replaces the
 * ungated hard reach-ins in {@code AskTool} - which, in brain terms, was a <b>TRN-less thalamus</b>: every
 * channel at full gain, all the time (Part 05 §11 "Mapping to Vyom").
 *
 * <p><b>Phase 1 scope (BRAIN-ROADMAP §D Phase 1) - wiring, not firing.</b> The gate changes <i>how</i>
 * context reaches a turn, not <i>what</i> fires: {@link #admit} is default-closed but tuned to admit exactly
 * what fired before (same preconditions, same order), so the assembled prompt is unchanged. Relevance and
 * priority are <i>recorded</i> for the faculty-trace (the instrument Phase 2 is judged by) but do NOT yet
 * suppress a loud-but-irrelevant contribution - that relevance-based suppression is Phase 2 (§D Phase 2).
 * Freshness, by contrast, IS enforced here now (Part 05: the relay drops a stale datum): {@link #read}
 * re-samples a stale channel that has a re-sampler, or withholds it at the gate.
 *
 * <p>Offline/degradation (§E.1): a throwing enrichment is caught and treated as silent, so a classifier or
 * probe outage degrades Vyom to "no context this turn", never worse. In-memory, cheap, best-effort.
 */
public final class Dwar {

    /** the one gate. Singleton like Chetana.I / Jagat.I so the answerer, planner and faculties share it. */
    public static final Dwar I = new Dwar();

    private Dwar() {}

    // ---- Phase 2 firing-discipline defaults (BRAIN-ROADMAP §D Phase 2). The gate admits only contributions
    //      whose priority (salience × relevance, Dhyaan) clears the threshold, and budgets the turn to the
    //      top-N — so a loud-but-irrelevant item is SUPPRESSED, not merely out-competed (Part 15/19 P5; the
    //      basal-ganglia select-one-inhibit-rest, Part 06). Deliberately low + cheap; the faculty-trace shows
    //      every suppressed item so these are tunable against the regression set, not guessed (§E.4). ----
    /** the salience-threshold a contribution's priority must clear to be admitted (default-closed below it).
     *
     *  <p><b>Phase 8 (BRAIN-ROADMAP §D Phase 8; env {@code VYOM_ADMIT_THRESHOLD}).</b> HELD at {@code 0.08}:
     *  the deterministic gate sweep (Phase8Telemetry) shows 0.08 cleanly separates the genuine DRIVERS — which
     *  clear it even on a low-salience turn (sankalp 0.70, hetu 0.80, atma 0.70, episodic 0.60, situational
     *  jagat 1.00) — from the low-relevance ambient FILLERS (sambandh 0.35, arc 0.30, prerna 0.25), so raising
     *  it would silence genuine context (over-gating, §E.4) and lowering it would admit filler noise. The
     *  false-silence fix is taken on the BUDGET instead. Env-configurable + reversible; shipped value 0.08. */
    public static final double ADMIT_THRESHOLD = Env.d("VYOM_ADMIT_THRESHOLD", 0.08);
    /** the per-turn top-N budget: at most this many ambient contributions reach the workspace (the brain
     *  admits few things, Part 23 ignition; Part 06 §11 "vigour / select per moment").
     *
     *  <p><b>Phase 8 (BRAIN-ROADMAP §D Phase 8; env {@code VYOM_ADMIT_BUDGET}).</b> Raised {@code 5 → 6}. On a
     *  genuinely salient turn MORE than five faculties can clear the threshold, and a flat top-5 then SUPPRESSED
     *  a sixth genuinely-relevant contribution purely by budget — false silence exactly where context matters
     *  most (§E.4 over-gating). The sweep shows the extra slot only ever releases an item on an already-salient
     *  turn; on a low-salience turn fewer than five clear the threshold, so the budget never bites and OLD==NEW.
     *  The OLD/shipped value was 5. */
    public static final int ADMIT_BUDGET = Env.i("VYOM_ADMIT_BUDGET", 6);

    /** The current wall-clock as an always-fresh {@link Fresh} datum, read through the gate so a faculty never
     *  keeps a private clock (BRAIN-ROADMAP §B.1 — time is read via Dwar; Part 05: the relay is where "now"
     *  is sourced). Source "clock", reliability 1.0. {@link Kaal} reads its capture clock through this. */
    public Fresh<Long> now() {
        long t = System.currentTimeMillis();
        return new Fresh<>(t, t, t, "clock", 1.0);
    }

    // ============================= the turn's deterministic facts =============================

    /**
     * TurnContext - the cheap, deterministic facts about THIS turn that a precondition reads (no model call,
     * no I/O). This is the modulator side of the thalamus (Part 05): goal/relevance signals that set gain,
     * never content. Immutable.
     */
    public static final class TurnContext {
        public final String question;
        public final boolean grounded;   // web-synthesis step: answer strictly from fetched data -> mind faculties off
        public final boolean casual;     // greeting/chit-chat reflex: ambient enrichment is skipped (§B.2 rule 3; P4)
        public final Vivek.Level level;  // triage tier
        public final Manas.Mood mood;    // how the turn feels (words + heard tone)
        public final double salience;    // how much this moment matters (Dhyaan), 0..1

        public TurnContext(String question, boolean grounded, boolean casual,
                           Vivek.Level level, Manas.Mood mood, double salience) {
            this.question = question == null ? "" : question;
            this.grounded = grounded;
            this.casual   = casual;
            this.level    = level;
            this.mood     = mood;
            this.salience = salience < 0 ? 0 : (salience > 1 ? 1 : salience);
        }
    }

    // ============================= the Firing Contract interface =============================

    /**
     * Enrichment - a context faculty's uniform shape so the answer path stops hand-rolling an {@code if} per
     * faculty (the old {@code AskTool} pattern). Research: the Firing Contract (BRAIN-ROADMAP §B.2). Each
     * faculty answers three cheap, deterministic questions: does it have anything to say this turn
     * ({@link #fires}), how much does that matter ({@link #relevance}, 0..1 - feeds Dhyaan's priority field),
     * and what is the aged line to inject ({@link #contribute}).
     *
     * <p>Phase 1: {@code fires} mirrors today's inline precondition exactly and {@code contribute} returns the
     * exact fragment (prefix + value + trailing separator) the old code prepended, so the prompt is identical;
     * {@code relevance} is observability-only (not used to suppress yet). Phase 2 makes the preconditions
     * uniform and lets relevance gate.
     */
    public interface Enrichment {
        String name();
        boolean fires(TurnContext t);
        double relevance(TurnContext t);
        Fresh<String> contribute(TurnContext t);
        /** BRAIN-AUDIT #8 — this contribution's <b>validity window</b> (ms): the gate WITHHOLDS an admitted datum
         *  older than this (Part 05 "the relay drops anything outside its validity window"; §B.1 "no faculty may
         *  assert a fact about the present without an age"). The default is timeless — a faculty whose content is
         *  not a time-bound percept (episodic memory, identity, a causal timeline) never ages out — so only a
         *  faculty that stamps a real {@code tSensed} AND opts into a horizon is age-enforced here. */
        default long horizonMs() { return Long.MAX_VALUE; }
    }

    /** build an {@link Enrichment} from its name + three functions (so callers stay terse and declarative). The
     *  contribution is timeless (no gate-level age enforcement); use the 5-arg overload to give it a horizon. */
    public static Enrichment enrichment(String name, Predicate<TurnContext> fires,
                                        ToDoubleFunction<TurnContext> relevance,
                                        Function<TurnContext, Fresh<String>> contribute) {
        return enrichment(name, fires, relevance, contribute, Long.MAX_VALUE);
    }

    /** build an {@link Enrichment} with a freshness {@code horizonMs} (BRAIN-AUDIT #8): the gate withholds its
     *  contribution once the datum is older than the window. The faculty must stamp a real {@code tSensed}
     *  ({@link Fresh#at}) for this to mean anything — a {@link Fresh#now} stamp is always age 0. */
    public static Enrichment enrichment(String name, Predicate<TurnContext> fires,
                                        ToDoubleFunction<TurnContext> relevance,
                                        Function<TurnContext, Fresh<String>> contribute,
                                        long horizonMs) {
        return new Enrichment() {
            public String name() { return name; }
            public boolean fires(TurnContext t) { return fires.test(t); }
            public double relevance(TurnContext t) { return relevance.applyAsDouble(t); }
            public Fresh<String> contribute(TurnContext t) { return contribute.apply(t); }
            public long horizonMs() { return horizonMs; }
        };
    }

    // ============================= the gate's output =============================

    /** one faculty's outcome on a turn - the raw material of both the admitted context and the faculty-trace. */
    public static final class Contribution {
        public final String faculty;
        public final boolean fired;        // precondition met this turn?
        public final boolean admitted;     // did its content pass the gate into the turn?
        public final double relevance;     // 0..1, top-down (feeds Dhyaan's field)
        public final double priority;      // salience × relevance (Dhyaan.priority) - the one field
        public final Fresh<String> datum;  // the aged contribution (value = the exact fragment)
        public final String disposition;   // "admitted" | "suppressed" | "empty" | "silent"
        Contribution(String faculty, boolean fired, boolean admitted, double relevance, double priority,
                     Fresh<String> datum, String disposition) {
            this.faculty = faculty; this.fired = fired; this.admitted = admitted;
            this.relevance = relevance; this.priority = priority; this.datum = datum; this.disposition = disposition;
        }
    }

    /** the gate's verdict for a turn: the admitted context (prepend to the task), the per-faculty record, and
     *  a compact trace string for the LAP line. */
    public static final class Admit {
        public final String context;                 // admitted fragments, concatenated in order
        public final List<Contribution> contributions;
        public final String trace;                    // compact faculty-trace for LAP
        Admit(String context, List<Contribution> contributions, String trace) {
            this.context = context; this.contributions = contributions; this.trace = trace;
        }
    }

    /**
     * The gate. Collect every enrichment's outcome, admit (Phase 1) exactly those whose precondition fired and
     * produced content - default-closed: silence is the resting state - and return the admitted context in the
     * given order plus the faculty-trace. {@code budget} is the top-N cap the Firing Contract will enforce in
     * Phase 2; in Phase 1 it is a no-op (pass {@link Integer#MAX_VALUE}) so nothing is suppressed and behaviour
     * is unchanged. Each enrichment is evaluated behind a try/catch so a faulty one degrades to silent.
     */
    public Admit admit(TurnContext t, List<Enrichment> enrichments, int budget) {
        List<Contribution> cs = new ArrayList<>();
        StringBuilder ctx = new StringBuilder();
        StringBuilder tr = new StringBuilder("[");
        boolean first = true;
        for (Enrichment e : enrichments) {
            boolean fired = false;
            double rel = 0.0;
            Fresh<String> datum = null;
            try {
                fired = e.fires(t);
                if (fired) {
                    rel = clamp01(e.relevance(t));
                    datum = e.contribute(t);
                }
            } catch (Exception ex) { Fault.note("dwar:" + e.name(), ex); fired = false; datum = null; }

            boolean hasContent = datum != null && datum.present() && datum.value() != null && !datum.value().isBlank();
            // Phase 1 gate (default-closed, PARITY): admit iff the precondition fired AND produced content -
            // exactly the old `compute; if (!blank) inject`. Relevance/priority are recorded for the trace but
            // do NOT suppress yet (budget is a no-op this phase); Phase 2 sorts by priority and cuts to top-N.
            boolean admitted = fired && hasContent && cs.size() < Integer.MAX_VALUE;
            double prio = Dhyaan.priority(t.salience, rel);
            String disp = !fired ? "silent" : (hasContent ? "admitted" : "empty");
            Fresh<String> rec = datum != null ? datum : Fresh.<String>none(e.name());
            cs.add(new Contribution(e.name(), fired, admitted, rel, prio, rec, disp));

            if (admitted) ctx.append(datum.value());
            if (!first) tr.append(' ');
            tr.append(traceToken(e.name(), fired, admitted, rel, rec, disp));
            first = false;
        }
        tr.append(']');
        return new Admit(ctx.toString(), cs, tr.toString());
    }

    /**
     * The Phase-2 gate: <b>firing discipline — relevance-gated enrichment</b> (BRAIN-ROADMAP §D Phase 2).
     * Unlike the Phase-1 {@link #admit(TurnContext, List, int)} (which admitted everything that fired and had
     * content), this gate makes {@link Dhyaan}'s one priority field <i>active</i>: it collects each fired
     * faculty's {@code salience × relevance} (P5; Part 15 — one priority map, relevance gates salience), then
     *
     * <ol>
     *   <li><b>applies a salience threshold</b> — a fired contribution whose priority {@code < threshold} is
     *       <b>suppressed</b> (default-closed below the line), not admitted; and</li>
     *   <li><b>budgets the turn</b> — it ranks the survivors by priority and releases only the top-{@code budget},
     *       suppressing the rest (basal-ganglia select-one-inhibit-rest, Part 06 §10/§11; the workspace admits
     *       few things, Part 23). A loud-but-irrelevant item is thus {@code suppressed} in the trace, not merely
     *       out-competed — the notification/keyword-hijack fix (Part 19 P5).</li>
     * </ol>
     *
     * <p><b>Spend where it pays (lazy relay).</b> {@link Enrichment#contribute} is called <i>only</i> for a
     * contribution that clears the threshold and the budget — the gate decides admission from the cheap
     * {@code fires()}/{@code relevance()} signals first, so an expensive {@code contribute()} (e.g. Jagat's
     * {@code pmset}) is never run for an item that will be suppressed. A contribution that clears the gate but
     * then produces no content is recorded fired-but-empty ({@code (E)}) and frees its budget slot for the
     * next-ranked candidate. Admitted fragments are concatenated in the enrichments' <b>original order</b> (so
     * adjacency/separators match), while <i>selection</i> uses priority order. A throwing enrichment degrades
     * to silent (§E.1).
     *
     * <p><b>Guarding against over-gating (§E.4).</b> False silence is the failure mode, so every suppressed
     * item appears in the trace as {@code name(S,rel)} — the threshold/budget are tunable against evidence, not
     * guessed, and a genuinely-relevant item that was wrongly dropped is visible, never invisible.
     */
    public Admit admit(TurnContext t, List<Enrichment> enrichments, int budget, double threshold) {
        int n = enrichments.size();
        boolean[] fired = new boolean[n];
        double[]  rel   = new double[n];
        double[]  prio  = new double[n];
        // pass 1 — cheap: fire + relevance only (NO contribute yet; the gate decides before relaying).
        for (int i = 0; i < n; i++) {
            Enrichment e = enrichments.get(i);
            try {
                fired[i] = e.fires(t);
                if (fired[i]) { rel[i] = clamp01(e.relevance(t)); prio[i] = Dhyaan.priority(t.salience, rel[i]); }
            } catch (Exception ex) { Fault.note("dwar:" + e.name(), ex); fired[i] = false; }
        }
        // pass 2 — select: walk the fired set in priority order (Dhyaan.rank). Admit while the budget holds and
        // the priority clears the threshold; call contribute lazily for an admitted slot; empty content frees
        // the slot. Everything else that fired is SUPPRESSED (below threshold, or beyond budget).
        String[] disp = new String[n];            // "admitted" | "empty" | "suppressed" | "silent"
        Fresh<String>[] data = freshArray(n);
        int admittedCount = 0;
        for (int idx : Dhyaan.rank(prio)) {
            if (!fired[idx]) { disp[idx] = "silent"; continue; }
            if (prio[idx] < threshold)        { disp[idx] = "suppressed"; continue; }   // below the salience line
            if (admittedCount >= budget)      { disp[idx] = "suppressed"; continue; }   // over the top-N budget
            Fresh<String> d = null;
            try { d = enrichments.get(idx).contribute(t); }
            catch (Exception ex) { Fault.note("dwar:" + enrichments.get(idx).name(), ex); }
            boolean hasContent = d != null && d.present() && d.value() != null && !d.value().isBlank();
            // BRAIN-AUDIT #8 — freshness enforced in ONE place: a contribution older than its faculty's validity
            // window is WITHHELD here, at the gate, not re-asserted as current (Part 05 "the relay drops anything
            // outside its validity window"; §B.1). Timeless faculties (horizon MAX) always pass; only a datum that
            // carries a real tSensed AND opts into a horizon can age out. The slot is freed for the next candidate.
            if (hasContent && d.stale(enrichments.get(idx).horizonMs())) {
                data[idx] = d; disp[idx] = "stale";
            } else if (hasContent) { data[idx] = d; disp[idx] = "admitted"; admittedCount++; }
            else                   { disp[idx] = "empty"; }
        }
        // assemble in ORIGINAL order (parity of adjacency/separators) + build the per-faculty record and trace.
        List<Contribution> cs = new ArrayList<>();
        StringBuilder ctx = new StringBuilder();
        StringBuilder tr = new StringBuilder("[");
        for (int i = 0; i < n; i++) {
            Enrichment e = enrichments.get(i);
            boolean admitted = "admitted".equals(disp[i]);
            Fresh<String> rec = data[i] != null ? data[i] : Fresh.<String>none(e.name());
            cs.add(new Contribution(e.name(), fired[i], admitted, rel[i], prio[i], rec, disp[i]));
            if (admitted) ctx.append(data[i].value());
            if (i > 0) tr.append(' ');
            tr.append(traceToken(e.name(), fired[i], disp[i], rel[i], rec));
        }
        tr.append(']');
        return new Admit(ctx.toString(), cs, tr.toString());
    }

    @SuppressWarnings("unchecked")
    private static Fresh<String>[] freshArray(int n) { return (Fresh<String>[]) new Fresh<?>[n]; }

    /** one faculty's compact trace token (Phase 1): {@code name(A,0.80,120ms,pmset)} admitted · {@code name(E)}
     *  fired-but-empty · {@code name(-)} silent. */
    private static String traceToken(String name, boolean fired, boolean admitted, double rel,
                                     Fresh<String> datum, String disp) {
        if (!fired) return name + "(-)";
        if (!admitted) return name + "(E)";
        return name + "(A," + String.format(java.util.Locale.ROOT, "%.2f", rel) + ","
                + datum.ageMs() + "ms," + datum.source() + ")";
    }

    /** one faculty's compact trace token (Phase 2) by disposition — adds {@code name(S,0.30)} <b>suppressed</b>
     *  (fired, but its priority didn't clear the threshold/budget) so false silence is visible (§E.4). The
     *  faculty-trace (BRAIN-ROADMAP §B.2): {fired?, relevance, datum age, source, admitted/suppressed}. */
    private static String traceToken(String name, boolean fired, String disp, double rel, Fresh<String> datum) {
        if (!fired) return name + "(-)";
        switch (disp) {
            case "admitted":   return name + "(A," + fmt(rel) + "," + datum.ageMs() + "ms," + datum.source() + ")";
            case "suppressed": return name + "(S," + fmt(rel) + ")";
            case "stale":      return name + "(stale," + datum.ageMs() + "ms)";   // withheld past its validity window (#8)
            default:           return name + "(E)";   // fired but produced no content
        }
    }

    private static String fmt(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }

    // ============================= channels: freshness enforced in ONE place =============================

    /** a published channel: its latest aged datum + an optional re-sampler to refresh it on demand. */
    private static final class Channel {
        volatile Fresh<?> datum;
        final Supplier<Fresh<?>> resampler;   // may be null (then a stale datum is withheld, not refreshed)
        volatile String disposition = "fresh";
        volatile boolean invalidated = false; // NE cache-invalidation (BRAIN-AUDIT #4): next read must re-sample
        Channel(Fresh<?> datum, Supplier<Fresh<?>> resampler) { this.datum = datum; this.resampler = resampler; }
    }

    private final Map<String, Channel> channels = new ConcurrentHashMap<>();

    /** publish an aged reading to a channel (no re-sampler: a stale read is withheld at the gate). */
    public <T> void publish(String channel, Fresh<T> datum) { publish(channel, datum, null); }

    /** publish an aged reading to a channel WITH a re-sampler the gate may call to refresh a stale datum
     *  on demand (the refresh-on-demand legal move of the Freshness Contract). */
    @SuppressWarnings("unchecked")
    public <T> void publish(String channel, Fresh<T> datum, Supplier<Fresh<T>> resampler) {
        channels.put(channel, new Channel(datum, (Supplier<Fresh<?>>) (Supplier<?>) resampler));
    }

    /**
     * Read a channel through the gate, enforcing the Freshness Contract in ONE place (P2; Part 05 "the relay
     * holds no cache"): a <b>fresh</b> datum (within {@code horizonMs}) passes; a <b>stale</b> datum is
     * <b>re-sampled</b> if the channel has a re-sampler (and the fresh value is stored); a stale datum with
     * <b>no</b> re-sampler is <b>withheld at the gate</b> (returns {@link Fresh#none}) - default-closed. A
     * re-sampler that fails yields the stale datum back (so a field with a richer label/omit policy, e.g.
     * Jagat's battery, can still decide) rather than a hard drop.
     */
    @SuppressWarnings("unchecked")
    public <T> Fresh<T> read(String channel, long horizonMs) {
        Channel c = channels.get(channel);
        if (c == null) return Fresh.none(channel);
        Fresh<?> d = c.datum;
        if (d == null || !d.present()) { c.disposition = "absent"; return Fresh.none(channel); }
        boolean ne = c.invalidated;           // an NE surge invalidated the held percept: treat it as stale
        if (!ne && !d.stale(horizonMs)) { c.disposition = "fresh"; return (Fresh<T>) d; }
        if (c.resampler != null) {
            Fresh<?> r = safeResample(c);
            if (r != null && r.present()) {
                c.datum = r; c.invalidated = false;
                c.disposition = ne ? "resampled(NE)" : "resampled"; return (Fresh<T>) r;
            }
            c.disposition = ne ? "stale(NE,resample-failed)" : "stale(resample-failed)"; return (Fresh<T>) d;
        }
        c.disposition = ne ? "withheld@gate(NE)" : "withheld@gate";
        return Fresh.none(channel);
    }

    /**
     * BRAIN-AUDIT #4 — NE's research-prescribed efferent: <b>cache invalidation</b>. Part 02 §11 L201 "NE is the
     * brain's cache-invalidation signal. 'Unexpected uncertainty' and 'network reset' mean that when observations break
     * expectations, the system should <b>drop held beliefs and re-sample the world</b>. This is the missing half of a
     * Freshness Contract: aging data is one trigger for a refresh, and <i>surprise</i> should be another"; §11 L224
     * "NE: surprise → invalidate cached percepts … This directly addresses the stale-Jagat problem"; Part 03 §11 L159
     * "On any arousal transition … run an orienting/re-sampling step: refresh percepts before speaking". Marks every
     * published percept so its NEXT read through the gate re-samples it (or, with no re-sampler, withholds it) even
     * inside its horizon. Lazy — no I/O here; a channel nobody reads is never re-sampled — so the warm path pays
     * nothing. A later {@link #publish} replaces the channel (fresh by construction). Never throws.
     */
    public void invalidatePercepts() {
        int n = 0;
        for (Channel c : channels.values()) if (c.datum != null && c.datum.present()) { c.invalidated = true; n++; }
        invalidations++;
        if (n > 0) System.out.println("NE re-sample: " + n + " held percept(s) invalidated — next read refreshes them");
    }

    private volatile long invalidations = 0;
    /** how many NE cache-invalidations have fired this run (observability + tests). */
    public long invalidationCount() { return invalidations; }

    /** Force a fresh re-sample of a channel now (the refresh-on-demand move, used when a question makes a field
     *  acutely relevant - e.g. a power question forces a fresh battery). Returns the fresh datum, or the
     *  existing one if the channel has no re-sampler or the re-sample yields nothing. */
    @SuppressWarnings("unchecked")
    public <T> Fresh<T> forceResample(String channel) {
        Channel c = channels.get(channel);
        if (c == null) return Fresh.none(channel);
        if (c.resampler != null) {
            Fresh<?> r = safeResample(c);
            if (r != null && r.present()) { c.datum = r; c.disposition = "resampled"; return (Fresh<T>) r; }
        }
        return (Fresh<T>) (c.datum == null ? Fresh.none(channel) : c.datum);
    }

    /** the last disposition the gate applied to a channel ("fresh" / "resampled" / "withheld@gate" / ...),
     *  for the trace and in-app verification. "absent" when the channel was never published / is empty. */
    public String disposition(String channel) {
        Channel c = channels.get(channel);
        return c == null ? "absent" : c.disposition;
    }

    private static Fresh<?> safeResample(Channel c) {
        try { return c.resampler.get(); } catch (Exception e) { Fault.note("dwar:resample", e); return null; }
    }

    /** test seam: clear all channels so the freshness mechanism can be unit-tested in isolation. */
    void clearChannels() { channels.clear(); }

    private static double clamp01(double v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    // ===================== Phase 7: the mode arbiter (the steering wheel) — Part 18/19 / P10 =====================
    //
    // Dhyaan owns the DECISION (salience → mode, pure + static — hysteresis, thrash/stuck detectors); Dwar.I is where
    // that switch LIVES as state. The gate and the arbiter belong together: in the brain the thalamus/salience system
    // gates what reaches cortex AND drives the mode switch (19-brain-networks-switching.md §11 "one component owns
    // which mode drives, fed by salience, emitting a transient switch"). One stateful place, so the self-report, the
    // background mind and the LAP line all read the SAME mode — no second source of truth. Transient switching: the
    // arbiter fires at CHANGE POINTS (a turn starts, idle onset, a salient event), not every tick (§E.4). The resting
    // state is INTERNAL — the default mode is ON when external demands fall away (Part 18).

    private volatile Dhyaan.Mode mode = Dhyaan.Mode.INTERNAL;        // the one current mode (anticorrelated: one only)
    private volatile long modeSince = System.currentTimeMillis();     // when the current mode began (dwell clock)
    private final long[] switchLog = new long[16];                    // ring of recent switch timestamps (thrash)
    private volatile int switchIdx = 0;
    private volatile long switchCount = 0;

    /** the arbiter's clock — wall-clock live, overridable in tests so dwell/thrash transitions are deterministic
     *  (no sleeps), the same verify-first seam style the rest of the mind uses. */
    private volatile java.util.function.LongSupplier clock = System::currentTimeMillis;
    private long nowMs() { return clock.getAsLong(); }

    /** test seam: drive the arbiter from a controllable clock so mode transitions are deterministic. */
    void setClock(java.util.function.LongSupplier c) { if (c != null) this.clock = c; }

    /** the over-switching window + cap, and the stuck-mode ceiling — the three numbers the instrumented detectors
     *  judge against (Part 19 §11). Chosen so a normal cadence (a turn, an idle period, a reorient) never trips them;
     *  only a genuinely oscillating or frozen switch does. */
    public static final long THRASH_WINDOW_MS = 10_000;
    public static final int  THRASH_MAX       = 5;        // > this many switches inside the window = thrash
    public static final long STUCK_MS         = 15 * 60_000;   // a mode driving > 15 min without a switch = stuck

    /**
     * ARBITRATE (Part 19 §10 "a dedicated, transient switch that reassigns control on salient change"). Fed the two
     * cheap signals — is the user active, did a salient external event just arrive — it asks Dhyaan for the next mode
     * (hysteresis applied there), and if it changed, records the switch (dwell reset + thrash ring) and logs the
     * transition with its health so a stuck/thrashing switch is visible in app.log. Returns the mode now driving.
     * Synchronized + in-memory + cheap; called only at change points, never per token. Never throws.
     */
    public synchronized Dhyaan.Mode arbitrate(boolean userActive, boolean salientInterrupt) {
        long now = nowMs();
        Dhyaan.Mode next = Dhyaan.nextMode(mode, userActive, salientInterrupt, now - modeSince);
        if (next != mode) {
            Dhyaan.Mode from = mode;
            mode = next;
            modeSince = now;
            switchLog[switchIdx] = now;
            switchIdx = (switchIdx + 1) % switchLog.length;
            switchCount++;
            String health = modeHealth();
            System.out.println("MODE " + from.name().toLowerCase() + "→" + next.name().toLowerCase()
                    + " (active=" + userActive + " salient=" + salientInterrupt
                    + (health.equals("ok") ? "" : " HEALTH=" + health) + ")");
        } else if (userActive || salientInterrupt) {
            // BRAIN-AUDIT #11 — same mode, but genuine ACTIVITY this moment: refresh the dwell so "stuck" measures a
            // mode held WITHOUT activity, not merely a long-but-busy session. A 20-minute ACTIVE conversation (a turn
            // every minute, each re-engaging TASK) is not stuck; a mode frozen with no turns/events is. Part 19 §11
            // "stuck task = can't disengage" — the failure is the ABSENCE of change, not the duration of use.
            modeSince = now;
        }
        return mode;
    }

    /** the mode now driving (the single source of truth read by the self-report, the background mind and LAP). */
    public Dhyaan.Mode mode() { return mode; }

    /** how long the current mode has driven, in millis (dwell) — the input to the stuck detector. */
    public long dwellMs() { return nowMs() - modeSince; }

    /** total mode switches this run (observability). */
    public long switchCount() { return switchCount; }

    /** over-switching (anxiety-like thrash, Part 19 §11), made observable: too many switches in the window. */
    public boolean modeThrashing() { return Dhyaan.thrashing(switchLog, nowMs(), THRASH_WINDOW_MS, THRASH_MAX); }

    /** stuck-mode (Part 19 §11 "stuck task = can't disengage"), made observable: an ACTIVE mode frozen past the
     *  ceiling. BRAIN-AUDIT #11 — the resting default (INTERNAL) is excluded: being in the DMN when external demands
     *  have fallen away is the baseline, not a pathology (Part 18), so a long idle no longer false-alarms as stuck.
     *  INTERNAL's real failure (rumination — looping the same thought) is prevented structurally by Antahkarana's
     *  mull-dedup, not detectable by dwell alone. Combined with the activity-refreshed dwell (see arbitrate) and the
     *  idle→INTERNAL auto-disengage, a stuck ACTIVE mode now means a genuinely frozen one. */
    public boolean modeStuck() { return mode != Dhyaan.Mode.INTERNAL && Dhyaan.stuck(dwellMs(), STUCK_MS); }

    /** the switch's health in one word: {@code thrash} (over-switching) · {@code stuck:<mode>} (frozen) · {@code ok}.
     *  Thrash is checked first (it is the acute failure). This is what makes Part 19's failure modes monitorable. */
    public String modeHealth() {
        if (modeThrashing()) return "thrash";
        if (modeStuck())     return "stuck:" + mode.name().toLowerCase();
        return "ok";
    }

    /** a compact mode read-out for the LAP line: {@code task@1200ms} · and {@code !thrash}/{@code !stuck:...} appended
     *  when the switch is unhealthy, so a stuck or thrashing mode is detectable in LAP (acceptance #3). */
    public String modeTrace() {
        String h = modeHealth();
        return mode.name().toLowerCase() + "@" + dwellMs() + "ms" + (h.equals("ok") ? "" : "!" + h);
    }

    /** test seam: reset the arbiter to its resting default (INTERNAL, no switch history) so the mode switch can be
     *  unit-tested in isolation, exactly as {@link #clearChannels} isolates the freshness mechanism. */
    void resetMode() {
        mode = Dhyaan.Mode.INTERNAL;
        modeSince = nowMs();
        java.util.Arrays.fill(switchLog, 0L);
        switchIdx = 0;
        switchCount = 0;
        armed.clear();
        breaks = 0;
    }

    // ===================== BRAIN-AUDIT #3: the nested circuit-breaker (surprise → reorient, with an efferent) =====
    // A Sanchalan surprise used to be published to a channel nobody read, so "surprise → reorient" changed nothing.
    // The research places that reorient INSIDE task execution, not as a mode switch: Part 19 §11 L107 "Within
    // task-execution, keep the DAN/VAN split from D.15: sustain the goal, but allow a relevance-filtered
    // circuit-breaker to reorient without a full mode switch"; §4 L51 "Relevant surprise during a task | VAN
    // circuit-breaker reorients within external mode"; Part 15 §11 L109 a circuit-breaker "breaks the current focus
    // only for salient-AND-relevant/unexpected events". Its EFFERENT is the cerebellar rule Part 07 §11 L158 "If the
    // prediction fails mid-plan, correct or re-plan; don't keep executing blind" with the basal-ganglia rule Part 06
    // §11 "a PlanCache or Playbook entry must be re-validated when … prediction errors start rising" — so a surprise
    // ARMS the breaker for the tool that surprised, and the next plan selection that would replay a remembered plan
    // using that tool CONSUMES it and re-plans instead. Consumed ONCE and EXPIRING (Part 02 §11 L200 "Signals are
    // actively cleared … A 'surprise' flag that is still set three turns later is a bug, not memory"). The idle-time
    // case — a salient external event while nothing holds the task — is the REORIENT *mode* (see Kaal.fireDue).

    /** how long an armed breaker stays live before it is cleared unconsumed (env {@code VYOM_BREAK_HORIZON_MS}). */
    public static final long BREAK_HORIZON_MS = Env.l("VYOM_BREAK_HORIZON_MS", 120_000L);

    private final Map<String, Long> armed = new ConcurrentHashMap<>();   // surprised tool → when (arbiter clock)
    private volatile long breaks = 0;

    /** A surprising prediction error on {@code tool} arms the circuit-breaker for it (called by Sanchalan.correct).
     *  Re-arming refreshes the time. Cheap, in-memory; never throws. */
    public void armBreak(String tool) {
        if (tool == null || tool.isBlank()) return;
        armed.put(tool, nowMs());
    }

    /**
     * The relevance-filtered circuit-breaker: if any tool in {@code planTools} carries a LIVE armed surprise, consume
     * it (cleared — it fires once) and return that tool, so the caller re-plans instead of replaying a habit that just
     * failed its prediction. Returns null when nothing relevant is armed (the cached plan may be trusted). Expired
     * entries are dropped on every call, so a surprise never lingers. Never throws.
     */
    public String consumeBreak(java.util.Collection<String> planTools) {
        long now = nowMs();
        armed.entrySet().removeIf(e -> now - e.getValue() > BREAK_HORIZON_MS);   // actively cleared on expiry
        if (planTools == null) return null;
        for (String t : planTools) {
            if (t != null && armed.remove(t) != null) {
                breaks++;
                System.out.println("REORIENT circuit-break: a recent prediction failed on " + t
                        + " — re-validating the remembered plan (re-plan, don't execute blind)");
                return t;
            }
        }
        return null;
    }

    /** is a live (unexpired, unconsumed) surprise armed for {@code tool}? Observability + tests; never mutates. */
    public boolean breakArmed(String tool) {
        Long t = tool == null ? null : armed.get(tool);
        return t != null && nowMs() - t <= BREAK_HORIZON_MS;
    }

    /** how many times the circuit-breaker has fired this run (observability). */
    public long breakCount() { return breaks; }
}
