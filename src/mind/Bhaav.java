import java.util.function.LongSupplier;

/**
 * Bhaav (भाव - "state / disposition") - Vyom's neuromodulation layer. Beyond dopamine ({@link Prerna}), three
 * nuclei globally retune the whole brain by setting the <i>parameters</i> of computation - not its content
 * (docs/brain-research/02-neurotransmitters-neuromodulators.md §10 "separate content from parameters"):
 *
 * <ul>
 *   <li><b>NE</b> (locus coeruleus) = arousal / <b>unexpected uncertainty</b> → <i>re-sample the world</i>. Part 02
 *       §3 L86 NE "signals that the context has changed without warning and the current model is wrong"; §10 L184
 *       "NE means 'the world changed, so throw out the model'"; §11 L201 "NE is the brain's cache-invalidation
 *       signal … drop held beliefs and re-sample the world"; §11 L224 "NE: surprise → invalidate cached percepts".
 *       Its efferent is therefore {@link Dwar#invalidatePercepts} on an arousal RISE (Part 03 §11 L159 "On any
 *       arousal transition … run an orienting/re-sampling step: refresh percepts before speaking"). Rises on an
 *       error spike (a surprise IS unexpected uncertainty), urgency, a critically low battery (Part 03 §11 L165
 *       "Homeostatic threats (… battery critical …) need privileged, fast, non-negotiable access to arousal") and
 *       resource pressure. <b>Not</b> "faster, shallower, tighter focus" (BRAIN-AUDIT #4): that phrase is in no
 *       dossier (it came from roadmap §C.3); high-tonic NE is "distractible, scanning … exploration" (§3 L85), and
 *       PFC going shallow under a catecholamine flood is a FAILURE mode (§7 L154), with "Monotonic effects" listed as
 *       modelling mistake #5 (§11 L216) — so NE retunes no tier, no verification bar and no tone.</li>
 *   <li><b>5-HT</b> (raphe) = patience → <i>deeper deliberation</i> (Part 02 §3 L73 "Activating serotonin neurons
 *       <b>increases patience</b>"; §4 L113 "Time scale of prediction (discount factor)"; §10 L187 "serotonin asks
 *       'how long should I wait?'"). Its one rising source is a GENUINE reward context — Prerna momentum clearly
 *       above neutral, see {@link #rewardContext} (§3 L75 "tonic firing shifts over <b>minutes</b> between reward
 *       and punishment contexts"; §1 L34 both raphe streams "are excited by reward but respond <i>oppositely</i>
 *       to punishment"). Neutral momentum, a negative context, or the mere absence of urgency is NOT evidence
 *       (BRAIN-AUDIT #1). There is deliberately <b>no "warmer tone"</b> efferent: §11 L213 lists "Serotonin =
 *       happiness. It concerns patience, discounting, coping and prospective value" as modelling mistake #2.</li>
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

    /** NE — arousal / unexpected uncertainty, 0..1 (neutral 0.5). High → held percepts are re-sampled (Part 02 §11 L201). */
    public double ne()  { return enabled ? ne.level(clock.getAsLong())  : NEUTRAL; }
    /** 5-HT — patience, 0..1 (neutral 0.5). High → deeper deliberation (Part 02 §3 L73). */
    public double sht() { return enabled ? sht.level(clock.getAsLong()) : NEUTRAL; }
    /** ACh — attention / learning-rate, 0..1 (neutral 0.5). High → sample more, learn faster. */
    public double ach() { return enabled ? ach.level(clock.getAsLong()) : NEUTRAL; }

    /** true when NE is clearly high — a surprise / urgency / battery-critical arousal (the world may have changed). */
    public boolean aroused() { return ne() >= HIGH; }
    /** true when 5-HT is clearly high — a sustained genuine reward context: patience to deliberate deeper. */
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
     *   <li><b>5-HT ↑</b> on a genuine reward context ({@code momentum} = {@link #rewardContext}, 0 at/below the
     *       band) <i>when not urgent</i>; <b>5-HT ↓</b> under urgency / error — a FUNCTIONAL mapping (a deadline
     *       shortens how long it is worth waiting, Part 02 §10 L187), not a claim about raphe firing (§3 L72 it
     *       "resists simple theories"; §5 L127 phasic bursts even follow punishment).</li>
     * </ul>
     * Each modulator first decays to now (a prior burst is partly cleared), then is nudged by a bounded,
     * saturating {@link #STEP}. No-op when disabled. Never throws. Returns true exactly when this update carried NE
     * across into the aroused band (an arousal TRANSITION — the caller's cue to re-sample held percepts via
     * {@link Dwar#invalidatePercepts}, Part 03 §11 L159; Part 02 §11 L201).
     */
    public boolean set(Signal s) {
        if (!enabled || s == null) return false;
        long now = clock.getAsLong();
        ne.decayTo(now); sht.decayTo(now); ach.decayTo(now);
        boolean wasAroused = ne.level(now) >= HIGH;
        double neDrive  = max4(obs(s.urgency), obs(s.lowBattery), obs(s.errorSpike), obs(s.resource));
        if (neDrive  > 0) ne.pushUp(neDrive);
        double achDrive = Math.max(obs(s.novelty), obs(s.errorSpike));
        if (achDrive > 0) ach.pushUp(achDrive);
        double calm = obs(s.momentum) * (1.0 - obs(s.urgency));   // calm raises patience only when not urgent
        if (calm > 0) sht.pushUp(calm);
        double stress = Math.max(obs(s.urgency), obs(s.errorSpike));
        if (stress > 0) sht.pushDown(stress);
        return !wasAroused && ne.level(now) >= HIGH;   // the arousal TRANSITION (Part 03 §11 L159)
    }

    /**
     * A tone directive for the language layer ({@link Personality#voice}). <b>Neutral-gain parity (§E.4): returns ""
     * at the resting level</b>, so a neutral/disabled Bhaav adds nothing and the prompt is byte-identical to today.
     * <b>NE contributes NO tone</b> (BRAIN-AUDIT #4, see the body). <b>5-HT contributes NO tone</b> (BRAIN-AUDIT #1): "warmer when
     * calm" is Part 02 §11 L213 mistake #2 ("Serotonin = happiness"); 5-HT's supported efferent is patience →
     * deeper deliberation ({@code AskTool.modulateTier}). Earned warmth already exists on the reward path
     * ({@link Prerna#selfMood}, admitted through the Dwar gate). Does NOT arbitrate truth — it only colours
     * delivery (Part 17 / P12: Vaani renders, it does not decide facts). */
    public String toneDirective() {
        // BRAIN-AUDIT #4: the NE "crisp, to the point" branch is gone too — "tighter focus" is not in Part 02 (§3 L85
        // high-tonic NE is "distractible, scanning … exploration"), and modulators "tune parameters; their effects come
        // from changing gain, threshold, learning rate and temperature" (§11 L215 mistake #4), not from scripting the
        // voice. The USER's own urgency still reaches delivery through Manas.guidance (Personality.moodFor). So no
        // neuromodulator sets tone; this stays as the single, documented seam (always "" — prompt parity).
        return "";
    }

    /** a compact per-turn trace of the three levels (for LAP / in-app verification), e.g. {@code ne=0.72 sht=0.41 ach=0.80}. */
    public String trace() {
        return String.format(java.util.Locale.ROOT, "ne=%.2f sht=%.2f ach=%.2f", ne(), sht(), ach());
    }

    // ============================= 5-HT source: the reward context =============================

    /** Phase-5 fix (BRAIN-AUDIT #1; env {@code VYOM_SHT_REWARD_BAND}): the Prerna momentum a context must EXCEED to
     *  count as a genuine reward context for 5-HT. Shipped 0.5 = the same bar {@link Prerna#selfMood} already uses
     *  for "serving him genuinely well lately" — a software calibration, not a neuroscience number. Clamped to
     *  [0, 0.95]. (The OLD mapping {@code (m+1)/2} had no band and pumped 5-HT at neutral; it is not restorable.) */
    static final double SHT_REWARD_BAND = Env.d("VYOM_SHT_REWARD_BAND", 0.5);

    /**
     * Map Prerna momentum (−1..1, 0 = no history) to the 5-HT reward-context drive in [0,1] handed to
     * {@link Signal#turn} as {@code momentum}. ZERO inside the neutral band and for any negative context — tonic
     * 5-HT tracks the reward vs punishment context (Part 02 §3 L75), both raphe streams "are excited by reward"
     * but punishment drives them oppositely (§1 L34), so a single global bus has a supported direction only for
     * reward. Above the band it rises linearly to 1 at momentum 1. Neutral momentum is not calm, and neither is
     * the absence of urgency. Pure + static; NaN ⇒ 0. */
    public static double rewardContext(double momentum) {
        if (Double.isNaN(momentum)) return 0.0;
        double band = SHT_REWARD_BAND < 0 ? 0 : (SHT_REWARD_BAND > 0.95 ? 0.95 : SHT_REWARD_BAND);
        if (momentum <= band) return 0.0;
        return clamp01((momentum - band) / (1.0 - band));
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
        public final double momentum;   // reward context, Bhaav.rewardContext(Prerna momentum) → 5-HT↑ (when not urgent)
        public final double novelty;    // unseen context / uncertainty   → ACh↑
        public final double resource;   // Powertrain resource pressure   → NE↑

        public Signal(double urgency, double lowBattery, double errorSpike,
                      double momentum, double novelty, double resource) {
            this.urgency = urgency; this.lowBattery = lowBattery; this.errorSpike = errorSpike;
            this.momentum = momentum; this.novelty = novelty; this.resource = resource;
        }
        private static final double X = -1.0;   // "not observed"
        /** a turn-level signal from the answer path: how it feels (urgency), the reward context ({@code momentum}
         *  — pass {@link Bhaav#rewardContext}, NEVER a raw/rescaled momentum: 0 means "no evidence"), how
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
