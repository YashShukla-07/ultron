import java.util.function.Consumer;

/**
 * Buddhi (बुद्धि - "intellect / the thinking mind") - the single subsystem that houses ALL of Vyom's
 * cognition. Everything that discerns, reasons, gathers, and refines lives inside here, as one mind:
 *
 *   - Vivek    (विवेक · discernment)   - triages a request into its cognition tier (static; reached via {@link #tier})
 *   - Bodh / Uuch Bodh / Param Bodh    - the three cognition tiers (the live debate), in {@link #bodh}
 *   - Gyan     (ज्ञान · knowledge)      - the background web gatherer that collects raw facts
 *   - Manthan  (मंथन · churning)        - the background refiner that turns raw facts into connected knowledge
 *   - Knowledge                        - the per-field world-knowledge base the mind reasons from
 *
 * The GUARDIANS live OUTSIDE Buddhi and are wired separately in {@link VyomCore}: Prahari (health), Netra
 * (vision), Kavach (security), Vaani (voice). They sense, protect, and speak - they do not think - so they
 * are deliberately not part of the mind.
 *
 * Buddhi owns construction and the daemon lifecycle of its organs: one {@link #start()} spins up the
 * background gatherer + refiner, {@link #stop()} tears them down, {@link #touch} marks the user active, and
 * {@link #setLog} routes the mind's background notices to one sink. VyomCore builds one Buddhi and reads the
 * organs (or calls the lifecycle helpers) off it.
 */
public class Buddhi {

    public final Chetana chetana = Chetana.I;   // चेतना - the global workspace: the shared "now" every faculty reads/writes
    public final Knowledge knowledge;   // world-knowledge base (per field)
    public final Bodh bodh;             // the three cognition tiers: bodh / uuchBodh / paramBodh
    public final Samiksha samiksha;     // समीक्षा - cross-examination: a DIFFERENT model judges a confident answer
    public final Atma atma;             // आत्मा - the soul/identity: who Vyom is, his values, his self-narrative
    public final Ahamkara ahamkara;     // अहंकार - metacognition/ego: grades confidence, files gaps to learn
    public final Pratibha pratibha;     // प्रतिभा - intuition/System-1 reflex: instant recall of settled answers
    public final Prerna prerna;         // प्रेरणा - reward/drive: outcomes reinforce, and his hunger to improve
    public final Smriti smriti;         // स्मृति - episodic memory: a time-indexed autobiography of what happened
    public final Kalpana kalpana;       // कल्पना - imagination: foresee an action's outcome/risk before doing it
    public final Kaal kaal;             // काल - prospective memory: holds a future intention and fires it when due
    public final Antara antara;         // अन्तर - theory of mind: a model of what YASH knows, so depth tracks him
    public final Gyan gyan;             // background gatherer (fills Knowledge; prioritises Ahamkara's gaps, driven by Prerna)
    public final Manthan manthan;       // background refiner (churns Knowledge, consolidates Memory)
    public final Antahkarana antahkarana;  // अन्तःकरण - the continuous inner life: mulls what mattered between turns

    // Dharma (धर्म - conscience) and Iccha (इच्छा - will) are pure + static faculties (no state to own): the
    // answer/action path calls Dharma.weigh to check an action against his values, and Iccha.offer to form an
    // ask-first "want me to?" suggestion. They live beside the mind rather than inside it.

    /**
     * Build the mind. Bodh and Gyan only USE the registry (web.search) at runtime, so an as-yet-empty
     * registry reference is fine here - the tools it will hold are looked up when a debate or a gather runs.
     */
    public Buddhi(AiRouter router, Registry registry, Memory memory, Habits habits, Playbook playbook) {
        this.knowledge = new Knowledge();
        this.bodh      = new Bodh(router, knowledge, registry);
        this.samiksha  = new Samiksha(router);   // a second opinion - a different cloud family online, a second local model offline
        this.atma      = new Atma();
        this.ahamkara  = new Ahamkara();
        this.pratibha  = new Pratibha();
        this.prerna    = new Prerna();
        this.smriti    = new Smriti();
        this.kalpana   = new Kalpana(router);
        this.kaal      = new Kaal();
        this.antara    = new Antara();
        this.manthan   = new Manthan(memory, habits, router, playbook, bodh, knowledge, atma);   // Manthan matures Atma over time
        this.gyan      = new Gyan(registry, router, knowledge, ahamkara, prerna);   // gaps + Prerna's drive steer how hard Gyan grinds
        this.antahkarana = new Antahkarana(ahamkara, prerna, gyan, kalpana);   // inner life: points Gyan + rehearses hard problems
    }

    /** Vivek: the cognition tier a request will ACTUALLY run at (SIMPLE→Bodh, MEDIUM→Uuch Bodh, HARD→Param
     *  Bodh), honoring the user's effort setting so the HUD shows the real tier, not just the automatic one. */
    public Vivek.Level tier(String goal) { return Vivek.effective(goal); }

    /** Manas: read how the user feels, so the reply's tone can adapt (neutral/frustrated/urgent/…). */
    public Manas.Mood feel(String message) { return Manas.read(message); }

    /** start the mind's background daemons (gatherer + refiner + prospective-memory alarm + inner life). Idempotent. */
    public void start() { manthan.start(); gyan.start(); kaal.start(); antahkarana.start(); }

    /** stop the background daemons cleanly (on app close). Idempotent + swallow-safe. */
    public void stop() {
        try { manthan.stop(); } catch (Throwable ignore) {}
        try { gyan.stop(); }   catch (Throwable ignore) {}
        try { kaal.stop(); }   catch (Throwable ignore) {}
        try { antahkarana.stop(); } catch (Throwable ignore) {}
        try { chetana.clear(); } catch (Throwable ignore) {}   // let the working awareness go when the mind rests
    }

    /** route the mind's background notices (consolidation, gathering, wins, fired reminders, mulling) to one sink. */
    public void setLog(Consumer<String> log) {
        manthan.setLog(log); gyan.setLog(log); prerna.setLog(log); kaal.setLog(log); antahkarana.setLog(log);
    }

    /** one-line read of the whole mind's live state, for the HUD / status. */
    public String mindSummary() {
        int mulling = chetana.streamSize();
        return chetana.summary()
             + (mulling > 1 ? " (mulling " + mulling + ")" : "")   // depth of the stream of consciousness
             + "  ·  " + prerna.summary() + "  ·  " + ahamkara.selfSummary()
             + (smriti.size() > 0 ? "  ·  " + smriti.size() + " memories" : "")
             + (kaal.pending() > 0 ? "  ·  " + kaal.pending() + " reminder" + (kaal.pending() == 1 ? "" : "s") : "");
    }

    /** the user is active on this turn: defer the mind's background work (gather, refine, and inner mulling). */
    public void touch() {
        manthan.touch();
        gyan.touch();
        antahkarana.touch();
    }

    /** seed Gyan's research with a real user goal, and deepen Antara's model of what Yash knows. */
    public void noteGoal(String goal) {
        if (goal != null) { gyan.noteGoal(goal); antara.note(goal); }
    }
}
