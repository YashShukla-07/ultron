import java.util.function.LongSupplier;

/**
 * Bhaav (भाव - "state / disposition") - Vyom's neuromodulation layer. Beyond dopamine ({@link Prerna}), three
 * nuclei globally retune the whole brain by setting the <i>parameters</i> of computation - not its content
 * (docs/brain-research/02-neurotransmitters-neuromodulators.md §10 "separate content from parameters"):
 *
 * <ul>
 *   <li><b>NE</b> (locus coeruleus) = arousal / urgency → <i>faster, shallower, tighter focus</i>. Rises on a
 *       deadline, an error spike, a low battery, resource pressure (Part 02 §3 "adaptive gain", §10; §C.3).</li>
 *   <li><b>5-HT</b> (raphe) = patience / mood → <i>deeper deliberation, warmer tone</i>. Rises in a calm,
 *       high-momentum context; stress lowers it (Part 02 §3 "increases patience"; §C.3).</li>
 *   <li><b>ACh</b> (basal forebrain) = attention / learning-rate → <i>sample more, learn faster</i> under
 *       novelty / uncertainty / prediction error (Part 02 §3 "cue detection, surprise broadcast", §8 "sets the
 *       learning rate / memory mode"; §C.3).</li>
 * </ul>
 *
 * <p><b>The one rule that governs this whole phase (BRAIN-ROADMAP §E.4 "neuromodulation coupling").</b> Global
 * gain touches many faculties at once, so a bad signal could degrade everything together. The mitigation is
 * baked into the type: a <b>neutral-gain default</b> (every modulator reads {@link #NEUTRAL} = 0.5 until a
 * signal moves it, and a disabled Bhaav is pinned there), <b>bounded ranges</b> (a level can never leave
 * {@code [0,1]}; a single extreme signal is saturated, never slammed), and <b>per-consumer opt-in</b> (a
 * consumer reads a {@link #gain} centred on 1.0 at neutral, so when Bhaav is neutral or unavailable it gets
 * <i>exactly</i> its old constant back). Bhaav is therefore <b>additive, never a single point of failure</b>.
 *
 * <p><b>Two channels, separate decay (Part 02 §11 "store them as separate variables with separate decay
 * constants; signals are actively cleared - a surprise flag still set three turns later is a bug").</b> Each
 * modulator holds a deviation from neutral that <b>decays back toward neutral</b> with its own half-life -
 * NE fast (an arousal burst is phasic), ACh medium, 5-HT slow (mood drifts over minutes). A signal is not
 * latched: it is actively cleared, like monoamine reuptake. All reads are cheap + in-memory (an exponential
 * decay + a clamp), so the warm fast path is untouched (§E.1 latency guardrail).
 *
 * <p><b>Honesty about the science.</b> The dossier's key correction is that neuromodulators are <i>not</i> one
 * global mood scalar - release is target-specific and locally gated (Part 02 §3, §10.7 "broadcast, then local
 * gating"). Bhaav honours this not by faking per-target chemistry but by the consumer contract: the bus carries
 * the global level, and each consumer applies its <i>own</i> bounded transform ({@link #gain}) locally - the
 * software analogue of "broadcast, then re-gate at the target". The roadmap (§C.3) specifies the
 * ne()/sht()/ach() + set(Signal) interface, and that is what this implements.
 */
public final class Bhaav {

    /** the one neuromodulation bus (singleton like Chetana.I / Dwar.I so every faculty reads one state). */
    public static final Bhaav I = new Bhaav();

    /** the neutral midpoint. A never-touched or disabled Bhaav reads this for EVERY modulator, so neutral-gain
     *  == exactly today's behaviour (§E.4). {@link #gain} is 1.0 here, by construction. */
    public static final double NEUTRAL = 0.5;
    /** the bounded deviation from neutral; a level is {@code NEUTRAL ± MAX_DEV}, so it never leaves [0,1]. */
    static final double MAX_DEV = 0.5;
    /** how far one {@link #set} nudge may move a modulator - saturating, so a single extreme signal can tug but
     *  never slam the state (§E.4 "no single consumer can be driven to a broken state"). */
    static final double STEP = 0.34;

    // per-modulator decay half-lives (ms) — SEPARATE decay constants (Part 02 §11). NE phasic/fast; ACh medium;
    // 5-HT tonic/slow (mood drifts over minutes). A deviation decays to half over one half-life, toward neutral.
    static final long NE_HALFLIFE_MS  = 20_000;
    static final long ACH_HALFLIFE_MS = 45_000;
    static final long SHT_HALFLIFE_MS = 180_000;

    // ---- the drive thresholds consumers use to read a modulator as "clearly high/low" (with a neutral deadband
    //      so ordinary fluctuation never flips routing — ties to §E.4 hysteresis). Pure constants. ----
    /** a modulator at/above this is "clearly engaged" (e.g. NE aroused, 5-HT calm, ACh alert). */
    public static final double HIGH = 0.66;
    /** a modulator at/below this is "clearly low". */
    public static final double LOW  = 0.34;

    private final Mod ne  = new Mod(NE_HALFLIFE_MS);
    private final Mod sht = new Mod(SHT_HALFLIFE_MS);
    private final Mod ach = new Mod(ACH_HALFLIFE_MS);
    private volatile boolean enabled = true;
    private final LongSupplier clock;   // test seam so decay is deterministic without sleeping

    private Bhaav() { this(System::currentTimeMillis); }
    /** test seam: an injectable clock so the decay math is unit-testable without real time passing. */
    Bhaav(LongSupplier clock) { this.clock = clock; }

    /** turn neuromodulation off → every modulator reads {@link #NEUTRAL} and {@link #set} is a no-op, so Vyom
     *  degrades to exactly today's behaviour (§E.1 "Bhaav returns neutral gain"). */
    public void setEnabled(boolean on) { this.enabled = on; }
    public boolean enabled() { return enabled; }

    // ============================= the roadmap §C.3 interface =============================

    /** NE — arousal / urgency, 0..1 (neutral 0.5). High → faster, shallower, tighter focus. */
    public double ne()  { return enabled ? ne.level(clock.getAsLong())  : NEUTRAL; }
    /** 5-HT — patience / calm, 0..1 (neutral 0.5). High → deeper deliberation, warmer tone. */
    public double sht() { return enabled ? sht.level(clock.getAsLong()) : NEUTRAL; }
    /** ACh — attention / learning-rate, 0..1 (neutral 0.5). High → sample more, learn faster. */
    public double ach() { return enabled ? ach.level(clock.getAsLong()) : NEUTRAL; }

    /** true when NE is clearly high — urgency/low-battery/error arousal: conserve, go shallow + tight. */
    public boolean aroused() { return ne() >= HIGH; }
    /** true when 5-HT is clearly high — calm, high-momentum: room to deliberate deeper + speak warmer. */
    public boolean calm()    { return sht() >= HIGH; }
    /** true when ACh is clearly high — novelty/uncertainty/surprise: sample more, learn faster. */
    public boolean alert()   { return ach() >= HIGH; }

    /**
     * Fold a batch of source observations into the three modulators. Each field of {@link Signal} is an
     * observation strength in [0,1], or NEGATIVE to mean "this source has nothing to say this update" (so a
     * source opts in only to the drives it owns). Mapping (Part 02 §3 / §C.3 afferents):
     * <ul>
     *   <li><b>NE ↑</b> on urgency / low battery / error spike / resource pressure (the arousal drives).</li>
     *   <li><b>ACh ↑</b> on novelty / uncertainty and on a prediction-error spike (surprise broadcast).</li>
     *   <li><b>5-HT ↑</b> on calm momentum <i>when not urgent</i>; <b>5-HT ↓</b> under urgency / error (stress
     *       lowers patience). Serotonin "resists simple theories" (Part 02 §3) — this is the patience reading.</li>
     * </ul>
     * Each modulator first decays to now (a prior burst is partly cleared), then is nudged by a bounded,
     * saturating {@link #STEP}. No-op when disabled. Never throws.
     */
    public void set(Signal s) {
        if (!enabled || s == null) return;
        long now = clock.getAsLong();
        ne.decayTo(now); sht.decayTo(now); ach.decayTo(now);
        double neDrive  = max4(obs(s.urgency), obs(s.lowBattery), obs(s.errorSpike), obs(s.resource));
        if (neDrive  > 0) ne.pushUp(neDrive);
        double achDrive = Math.max(obs(s.novelty), obs(s.errorSpike));
        if (achDrive > 0) ach.pushUp(achDrive);
        double calm = obs(s.momentum) * (1.0 - obs(s.urgency));   // calm raises patience only when not urgent
        if (calm > 0) sht.pushUp(calm);
        double stress = Math.max(obs(s.urgency), obs(s.errorSpike));
        if (stress > 0) sht.pushDown(stress);
    }

    /**
     * A tone directive for the language layer ({@link Personality#voice}), realising 5-HT = warmer / NE = tighter
     * (§C.3; Part 02 §3). <b>Neutral-gain parity (§E.4): returns "" at the resting level</b>, so a neutral/disabled
     * Bhaav adds nothing and the prompt is byte-identical to today. Calm, high-momentum 5-HT → a warmer, unhurried
     * voice; clear NE arousal → crisp and to the point. Mutually exclusive (one global disposition at a time);
     * arousal wins a tie because urgency should not be smothered in warmth. Does NOT arbitrate truth — it only
     * colours delivery (Part 17 / P12: Vaani renders, it does not decide facts). */
    public String toneDirective() {
        if (!enabled) return "";
        if (aroused() && ne() >= sht())
            return "Energy is high right now — keep the voice crisp and to the point: lead with the essential, trim the rest.";
        if (calm())
            return "There's room to breathe here — let the voice be a little warmer and more unhurried, without padding.";
        return "";
    }

    /** a compact per-turn trace of the three levels (for LAP / in-app verification), e.g. {@code ne=0.72 sht=0.41 ach=0.80}. */
    public String trace() {
        return String.format(java.util.Locale.ROOT, "ne=%.2f sht=%.2f ach=%.2f", ne(), sht(), ach());
    }

    // ============================= the consumer contract: neutral-parity gain =============================

    /**
     * A bounded multiplier a consumer applies to its own constant, <b>centred on 1.0 at the neutral level</b>:
     * {@code gain(0.5, span) == 1.0} exactly (so a neutral/disabled Bhaav returns the consumer's old constant
     * unchanged — the parity guarantee of §E.4), rising to {@code 1 + span} at level 1 and {@code 1 − span} at
     * level 0. A negative {@code span} inverts the sense (a consumer that should shrink as the level rises).
     * Pure + static. This is the "re-gate at the target" step (Part 02 §10.7): the bus carries the level,
     * the consumer owns the transform. */
    public static double gain(double level, double span) {
        double l = clamp01(level);
        return 1.0 + (l - NEUTRAL) * 2.0 * span;
    }

    /** Interpolate a value across a modulator so the <b>neutral</b> level maps to {@code mid} exactly (parity),
     *  level 1 to {@code hi}, level 0 to {@code lo}. Pure + static. */
    public static double lerp(double level, double lo, double mid, double hi) {
        double l = clamp01(level);
        return l >= NEUTRAL ? mid + (l - NEUTRAL) / (1.0 - NEUTRAL) * (hi - mid)
                            : lo  + l / NEUTRAL * (mid - lo);
    }

    // ============================= the signal carrier =============================

    /**
     * Signal - a batch of source observations handed to {@link #set}. Every field is an observation strength in
     * [0,1], or NEGATIVE = "not observed this update". Built with the static factories so a source states only
     * the drives it owns and leaves the rest absent.
     */
    public static final class Signal {
        public final double urgency;    // deadline / Manas URGENT       → NE↑, 5-HT↓
        public final double lowBattery; // Prahari/Jagat battery pressure → NE↑
        public final double errorSpike; // Sanchalan |rpe| surprise       → NE↑ AND ACh↑, 5-HT↓
        public final double momentum;   // Prerna momentum (mapped 0..1)  → 5-HT↑ (when not urgent)
        public final double novelty;    // unseen context / uncertainty   → ACh↑
        public final double resource;   // Powertrain resource pressure   → NE↑

        public Signal(double urgency, double lowBattery, double errorSpike,
                      double momentum, double novelty, double resource) {
            this.urgency = urgency; this.lowBattery = lowBattery; this.errorSpike = errorSpike;
            this.momentum = momentum; this.novelty = novelty; this.resource = resource;
        }
        private static final double X = -1.0;   // "not observed"
        /** a turn-level signal from the answer path: how it feels (urgency), how it's landed (momentum), how
         *  novel/uncertain it is (novelty). Battery/error/resource are absent (other sources own them). */
        public static Signal turn(double urgency, double momentum, double novelty) {
            return new Signal(urgency, X, X, momentum, novelty, X);
        }
        /** a prediction-error spike from Sanchalan (drives NE + ACh up, 5-HT down). */
        public static Signal error(double magnitude) { return new Signal(X, X, magnitude, X, X, X); }
        /** a battery-pressure reading (0 = full, 1 = critically low) from Jagat/Prahari. */
        public static Signal battery(double pressure) { return new Signal(X, pressure, X, X, X, X); }
        /** resource pressure (0 = plenty, 1 = scarce) from the Powertrain. */
        public static Signal resource(double pressure) { return new Signal(X, X, X, X, X, pressure); }
    }

    // ============================= internals =============================

    /** one modulator: a deviation from neutral that decays, with its own half-life, back toward neutral. */
    private static final class Mod {
        private final long halflife;
        private volatile double dev = 0.0;      // 0 → level == NEUTRAL
        private volatile long t;                // last-touched wall clock (for decay)
        Mod(long halflife) { this.halflife = halflife; this.t = 0; }

        synchronized void decayTo(long now) {
            if (t == 0) { t = now; return; }
            long dt = now - t;
            if (dt <= 0) { return; }
            dev *= Math.pow(0.5, dt / (double) halflife);   // exponential decay toward 0 (neutral)
            t = now;
        }
        synchronized void pushUp(double drive)   { dev = clampDev(dev + STEP * clamp01(drive) * (MAX_DEV - dev) / MAX_DEV); }
        synchronized void pushDown(double drive) { dev = clampDev(dev - STEP * clamp01(drive) * (MAX_DEV + dev) / MAX_DEV); }

        double level(long now) {
            // read is decay-aware without mutating on every read path unless time moved (cheap + in-memory).
            double d = dev;
            long tt = t;
            if (tt != 0) {
                long dt = now - tt;
                if (dt > 0) d *= Math.pow(0.5, dt / (double) halflife);
            }
            return clamp01(NEUTRAL + d);
        }
    }

    private static double obs(double v) { return (v >= 0 && v <= 1) ? v : 0.0; }
    private static double max4(double a, double b, double c, double d) { return Math.max(Math.max(a, b), Math.max(c, d)); }
    private static double clamp01(double v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
    private static double clampDev(double v) { return v < -MAX_DEV ? -MAX_DEV : (v > MAX_DEV ? MAX_DEV : v); }

    /** test seam: reset every modulator to neutral (clears any prior signal). */
    void reset() { ne.dev = 0; sht.dev = 0; ach.dev = 0; ne.t = 0; sht.t = 0; ach.t = 0; }
}
