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
    /** the salience-threshold a contribution's priority must clear to be admitted (default-closed below it). */
    public static final double ADMIT_THRESHOLD = 0.08;
    /** the per-turn top-N budget: at most this many ambient contributions reach the workspace (the brain
     *  admits few things, Part 23 ignition; Part 06 §11 "vigour / select per moment"). */
    public static final int ADMIT_BUDGET = 5;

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
        public final boolean casual;     // greeting/chit-chat reflex: ambient enrichment is skipped (Part 05 reflex)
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
    }

    /** build an {@link Enrichment} from its name + three functions (so callers stay terse and declarative). */
    public static Enrichment enrichment(String name, Predicate<TurnContext> fires,
                                        ToDoubleFunction<TurnContext> relevance,
                                        Function<TurnContext, Fresh<String>> contribute) {
        return new Enrichment() {
            public String name() { return name; }
            public boolean fires(TurnContext t) { return fires.test(t); }
            public double relevance(TurnContext t) { return relevance.applyAsDouble(t); }
            public Fresh<String> contribute(TurnContext t) { return contribute.apply(t); }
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
            if (hasContent) { data[idx] = d; disp[idx] = "admitted"; admittedCount++; }
            else            { disp[idx] = "empty"; }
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
        if (!d.stale(horizonMs)) { c.disposition = "fresh"; return (Fresh<T>) d; }
        if (c.resampler != null) {
            Fresh<?> r = safeResample(c);
            if (r != null && r.present()) { c.datum = r; c.disposition = "resampled"; return (Fresh<T>) r; }
            c.disposition = "stale(resample-failed)"; return (Fresh<T>) d;
        }
        c.disposition = "withheld@gate";
        return Fresh.none(channel);
    }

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
}
