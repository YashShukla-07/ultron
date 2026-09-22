import java.util.function.Consumer;

/**
 * Mastak (मस्तक - "the head") - the single subsystem that gathers everything Vyom carries in his head: the
 * mind and the senses that feed it. Anatomy drives the layout, exactly as the user framed it:
 *
 *   - Kavach  (कवच · armour / the skull)  - the shell that guards and encloses the mind. It is the security
 *                                           shield ({@link Kavach#I}); here it is the cranium around Buddhi.
 *   - Buddhi  (बुद्धि · the mind)          - resides INSIDE Kavach - all cognition (Vivek, the Bodh tiers,
 *                                           Gyan, Manthan, Knowledge). See {@link Buddhi}.
 *   - Netra   (नेत्र · the eyes)           - vision; how the head sees.
 *   - Vaani   (वाणी · speech)              - voice; how the head speaks. Attached late (see {@link #setVaani}),
 *                                           because it lives with the STT/TTS executors up in the GUI layer.
 *
 * Prahari (the health sentinel) is deliberately NOT here: it is the body-wide watchman, not an organ of the
 * head, so it stays wired separately in {@link VyomCore}. Mastak is a grouping facade - VyomCore builds Buddhi
 * and Netra (their construction is entangled with the router, registry and vision pipeline that live there),
 * then hands them to Mastak, which from then on is the one handle for "the head": read the organ off it, or
 * call the lifecycle helpers ({@link #start()}, {@link #stop()}, {@link #setLog}, {@link #touch}, {@link #noteGoal})
 * which fan out to the mind and the shell.
 */
public class Mastak {

    public final Kavach kavach = Kavach.I;   // कवच - the skull/shield enclosing the mind (security singleton)
    public final Buddhi buddhi;              // बुद्धि - the mind, seated inside the skull
    public final Netra  netra;               // नेत्र - the eyes (vision)
    public final Kara   kara;                 // कर - the hands (desktop automation); leans on Netra to SEE
    private Vaani vaani;                      // वाणी - the voice; attached later from the GUI voice layer

    public Mastak(Buddhi buddhi, Netra netra) {
        this.buddhi = buddhi;
        this.netra  = netra;
        this.kara   = new Kara(netra);   // the hands coordinate with the eyes: cua captures, Netra interprets
    }

    /** Attach the voice organ once the GUI has built its STT/TTS executors. Null-safe. */
    public void setVaani(Vaani v) { this.vaani = v; }

    /** The voice organ, or null before the GUI wires it (read-only accessor for the HUD/detail view). */
    public Vaani vaani() { return vaani; }

    /** start the head's own background work - the mind's daemons (Gyan gathering + Manthan refining). */
    public void start() { buddhi.start(); }

    /** stop the head's background daemons cleanly (on app close). Idempotent + swallow-safe. */
    public void stop() { buddhi.stop(); try { kara.stop(); } catch (Throwable ignore) {} }

    /** the user is active on this turn: defer the mind's background work. */
    public void touch() { buddhi.touch(); }

    /** seed the mind's research with a real user goal. */
    public void noteGoal(String goal) { buddhi.noteGoal(goal); }

    /**
     * Route the head's background notices to one log sink (e.g. the HUD activity feed): the mind's gather/refine
     * work (Buddhi) and the shield's blocked-request notices (Kavach). Vaani logs itself when it is attached.
     */
    public void setLog(Consumer<String> log) {
        buddhi.setLog(log);
        kavach.setLog(log);
    }
}
