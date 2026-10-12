import java.util.List;

/**
 * VyomEngine - runs the real Vyom engine for the GUI, without the stdin loop.
 *
 * This is your Main.java's setup block, plus a single run(goal) method that does
 * exactly what one iteration of your goal> loop does. Your Main.java is untouched
 * and still works for the terminal.
 *
 * Place this file in ~/ALPHAP/ultron/src/  (same default package as your engine),
 * so it can use FileAccess, Registry, AiPlanner, etc. directly with no imports.
 *
 * The GUI creates one VyomEngine, then calls run("some goal") per command and shows
 * the returned string. Progress callbacks (Listener) let the orb/HUD react.
 */
public class VyomEngine {

    public interface Listener {
        void onStatus(String line);   // status/log line for the HUD
        void onPhase(String phase);   // "thinking" | "unload" | "download" | "speaking" | "idle"
        /** a tool step is about to run - drives the live work block in the transcript. */
        default void onStep(String tool, String label){}
        /** the step announced by onStep finished (ok = it produced a result). */
        default void onStepEnd(String tool, boolean ok){}
        /** a PROACTIVE scheduled task finished on its own - deliver its result to the user (bubble + notify). */
        default void onProactive(String goal, String result){}
    }

    private final VyomCore core;
    // aliases onto the shared core, so run()/toolCount() below read the same
    private final Memory memory;
    private final Registry registry;
    private final WorkflowEngine engine;
    private final Conversation conversation;
    private final AiPlanner planner;
    private final PlanCache planCache;
    private final Sampark sampark = new Sampark();   // conversational messaging: default-WhatsApp, pick, reply
    private Doot doot;                                // background messaging agent (Telegram / opt-in iMessage receive)
    private volatile java.util.function.BiConsumer<String,String> messageSink;   // inbound -> UI (set by the HUD)

    private Listener listener;
    public void setListener(Listener l) { this.listener = l; }

    /** Forget the most recent turn - the GUI calls this when it "rewinds" the last command. */
    public void undoLastTurn() { conversation.removeLast(); }

    /**
     * Stop the engine's background agents cleanly when the app closes. Idempotent and fast: the self-learning
     * stores all persist atomically as they learn, so there's nothing to flush here - this just ends the
     * background daemons (Manthan) so nothing keeps running after the window is gone. Prahari is a JVM daemon
     * thread that dies with the process; the child-process daemons are torn down by {@link Lifecycle#shutdownAll()}.
     */
    public void shutdown() {
        try { core.mastak.stop(); } catch (Throwable ignore) {}
        try { Jagat.I.stop(); } catch (Throwable ignore) {}   // stop the world-state sampler
        try { if (doot != null) doot.stop(); } catch (Throwable ignore) {}   // stop the messaging agent
        // Kara (hands) is stopped by core.mastak.stop() above, alongside the other organs.
    }

    /** Barge-in: keep LLM memory aligned with what actually played. */
    public void truncateLastSpoken(String heard, String script) {
        conversation.replaceLastOutcome(heard, script);
    }

    /** Route approval prompts for risky tools to a custom handler (e.g. a GUI dialog). */
    public void setApprover(Gate.Approver a) { core.gate.setApprover(a); }

    /** tools the user chose to "always allow" (for the HUD to show/manage). */
    public java.util.Set<String> alwaysAllowedTools() { return core.gate.alwaysAllowed(); }

    /** revoke an "always allow" grant so that tool is confirmed again. */
    public void revokeAlways(String toolName) { core.gate.revokeAlways(toolName); }

    /**
     * Grant read access to a file the user explicitly attached (via the + picker or drag-drop).
     * Picking a file is consent to read it, so its folder is added to the sandbox - otherwise a
     * photo from ~/Pictures or an iCloud doc would be refused as "path not allowed". Idempotent.
     */
    public void allowAttachment(java.io.File f) {
        if (f == null) return;
        java.io.File dir = f.isDirectory() ? f : f.getParentFile();
        if (dir != null) core.access.allow(dir.getAbsolutePath());
    }

    // The UI folds attachments into the goal as an "Attached file(s):" block of absolute paths (see
    // VyomUI.withAttachments). This pattern pulls those paths back out so the engine can act on the
    // file directly instead of hoping the planner reads the intent from prose.
    private static final java.util.regex.Pattern ATTACH_PATH =
        java.util.regex.Pattern.compile("(?m)^-\\s+(/.+?)\\s*$");

    /**
     * Deterministic plan for explicitly attached files, or null if the goal carries none. Each file is
     * routed by extension: images to image.look (which actually SEES the picture), everything else to
     * fs.read (text/PDF/Office extraction). The user's own words (the text before the attachment block)
     * ride along to image.look as the question so "what's in it" is answered, not ignored.
     */
    static List<Step> attachmentPlan(String goal) {   // package-private + static (pure): the B3 driver tests it
        if (goal == null || !goal.contains("Attached file")) return null;
        int cut = goal.indexOf("\n\nAttached file");
        String question = (cut > 0 ? goal.substring(0, cut) : "").strip();

        java.util.regex.Matcher m = ATTACH_PATH.matcher(goal);
        List<Step> plan = new java.util.ArrayList<>();
        // B3 LOOK → COMPARE: "compare this photo to the website's" / "what's different between these" over attached
        // images (plus any path/URL/page named in the text) → each image.look THEN one compare ask, in order -
        // instead of N independent looks with no comparison step. Only when every attachment is an image.
        java.util.List<String> imgs = new java.util.ArrayList<>();
        boolean allImages = true;
        while (m.find()) { String p = m.group(1).strip(); if (isImage(p)) imgs.add(p); else allImages = false; }
        if (allImages && !imgs.isEmpty()) {
            List<Step> cmp = VisionChain.comparePlan(question, imgs);
            if (cmp != null) return cmp;
        }
        m.reset();
        while (m.find()) {
            String path = m.group(1).strip();
            if (isImage(path)) {
                java.util.Map<String, Object> a = new java.util.LinkedHashMap<>();
                a.put("path", path);
                String vq = visionQuestion(question);   // generic "what's in it" -> let vision use its full describe
                if (vq != null) a.put("question", vq);
                plan.add(new Step("image.look", a));
            } else {
                plan.add(new Step("fs.read", java.util.Map.of("path", path)));
            }
        }
        return plan.isEmpty() ? null : plan;
    }

    /**
     * The vision question to send for an attached image. A generic "open the attached file and tell me
     * what's in it" (the UI's default when you attach without typing) makes the model hunt for a file
     * INSIDE the picture and reply "no attached file visible" - so for those we return null, letting
     * VisionTool use its thorough default ("describe everything, read all text word-for-word"). A real,
     * specific question ("what does the error say?", "how much is the total?") is passed through as-is.
     */
    private static String visionQuestion(String q) {
        if (q == null) return null;
        String s = q.toLowerCase().strip().replaceAll("[.!?\\s]+$", "");
        if (s.isEmpty()) return null;
        if (s.contains("attached") || s.contains("attachment")
            || s.equals("what's in it") || s.equals("whats in it") || s.equals("what is in it")
            || s.equals("what's in this") || s.equals("what is in this")
            || s.equals("what is this") || s.equals("what's this")
            || s.equals("describe it") || s.equals("describe this") || s.equals("read it")
            || s.equals("open it") || s.equals("open this") || s.equals("tell me what's in it")
            || s.equals("tell me what is in it") || s.equals("what do you see"))
            return null;
        return q;
    }

    private static boolean isImage(String path) {
        String s = path.toLowerCase();
        return s.endsWith(".png") || s.endsWith(".jpg") || s.endsWith(".jpeg") || s.endsWith(".gif")
            || s.endsWith(".bmp") || s.endsWith(".webp") || s.endsWith(".heic")
            || s.endsWith(".tif") || s.endsWith(".tiff");
    }
    private void status(String s){ if (listener!=null) listener.onStatus(s); }
    private void phase(String p){ if (listener!=null) listener.onPhase(p); }

    /** Announce a step that is ABOUT to run: the activity feed gets the line, and the transcript's
     *  live work block gets a structured event so it can show "what Vyom is doing right now". */
    private void announce(String tool){
        String label = narrate(tool);
        status(label);
        // Kalpana (imagination): look before leaping - foresee a grave/irreversible action and surface it first.
        Kalpana.Foresight fs = Kalpana.foresee(tool);
        if (fs.risk == Kalpana.Risk.GRAVE) status("foreseeing - " + fs.note);
        if (listener != null) listener.onStep(tool, label);
    }
    /** Close the step announced above, so the work block can tick it done or failed. */
    private void announceEnd(String tool, WorkflowEngine.StepStatus s){
        if (listener != null)
            listener.onStepEnd(tool, s == WorkflowEngine.StepStatus.OK || s == WorkflowEngine.StepStatus.SKIPPED);
    }

    public VyomEngine(java.util.Scanner sharedIn) {
        // ---- shared setup, defined once in VyomCore ----
        core = new VyomCore(sharedIn, name -> status("plugin loaded: " + name));
        memory       = core.memory;
        registry     = core.registry;
        engine       = core.engine;
        conversation = core.conversation;
        planner      = core.planner;
        planCache    = core.planCache;

        core.prahari.setLog(this::status);   // watchdog state changes -> HUD activity feed (fail loud)
        core.mastak.setLog(this::status);    // the head: mind's gather/refine work + Kavach shield notices -> HUD feed
        Fault.onFault(this::status);         // recorded failures -> HUD activity feed, so nothing fails silently

        // Proactive scheduling: a "@goal …" cron job runs through the full engine and is delivered to the user.
        core.scheduler.setGoalRunner(this::runProactive);

        // JARVIS self-correct: when a step fails at runtime, let the planner propose ONE alternative.
        engine.setRecovery((failed, error, resultsSoFar, idx) ->
            planner.recoverStep(activeGoal, failed.tool(), failed.args(), error));

        // Doot: the background messaging agent. Polls inbound Telegram and opt-in iMessage, notifies the user,
        // and points Sampark's "reply" at that chat. Starts only when a source is actually accessible.
        doot = new Doot(sampark, (from, text) -> {
            java.util.function.BiConsumer<String,String> sink = messageSink;
            if (sink != null) sink.accept(from, text);
        });
        doot.start();
        if (doot.active()) status("messaging agent listening");

        // Lifecycle: the mind's daemons are ONE managed resource — they stop first at quit (before data is flushed and
        // processes go). Their pacing stays their own (BackgroundGate pauses them during a turn).
        final VyomEngine self = this;
        Lifecycle.resource("mind", Lifecycle.Kind.MIND,
                "Gyan · Manthan · Antahkarana · Kaal · Jagat · Doot — paused during turns (BackgroundGate), stopped first at quit")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return true; } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return true; } })
            .stop(new Runnable() { public void run() { self.shutdown(); } })
            .register();
        Lifecycle.resource("prahari", Lifecycle.Kind.MIND, "cloud-provider health watchdog: runs while the app runs")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return true; } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return true; } })
            .stop(new Runnable() { public void run() { self.core.prahari.stop(); } })
            .register();

        status("vyom ready - " + registry.all().size() + " tools");
    }

    /** The HUD wires this to receive inbound messages the Doot agent picks up (transcript line + macOS banner). */
    public void onMessageReceived(java.util.function.BiConsumer<String,String> sink){ this.messageSink = sink; }

    private volatile String activeGoal = "";   // the goal currently running (for the recovery hook)

    // The user's message this turn, readable by the tools that run inside its plan. A plan step that only PRESENTS
    // earlier results ("Tell the user the joke: ${1}") exists because of THIS message, so its difficulty is judged
    // from it (AskTool), not from the step's own wording or the fetched data. One turn at a time (run is synchronized).
    private static volatile String turnGoal = "";
    /** The user's message of the turn in progress ("" between turns). */
    public static String turnGoal() { return turnGoal; }

    /** compact health summary for the HUD, e.g. "clouds 3/4 · ollama up". */
    public String healthSummary(){ return core.prahari.summary(); }

    /** one-line read of the whole mind's live state (focus · drive · self-model · memories), for the HUD/detail. */
    public String mindSummary(){ return core.mastak.buddhi.mindSummary(); }

    /** compact mind state for the HUD chip, e.g. "mind hard · drive 0.4". */
    public String mindChip(){
        Chetana.Focus f = core.mastak.buddhi.chetana.now();
        return "mind " + (f == null ? "idle" : f.level.toString().toLowerCase())
             + " · drive " + String.format("%.1f", core.mastak.buddhi.prerna.drive());
    }

    /** Netra (vision agent) status for the HUD, e.g. "netra gemini" / "netra no vision". */
    public String netraSummary(){ return core.mastak.netra.summary(); }
    public boolean netraOk(){ return core.mastak.netra.ok(); }

    /** Kara (hands / desktop-automation agent) status for the HUD, e.g. "kara 56 tools" / "kara grant?" / "kara off". */
    public String karaSummary(){ return core.mastak.kara.summary(); }
    public boolean karaOk(){ return core.mastak.kara.ok(); }
    public Kara kara(){ return core.mastak.kara; }   // read-only accessor for the detail view

    /** Start Kali headless without waiting for SSH (HUD chip). */
    public void wakeKali() {
        Backend b = core.backends.get("kali");
        if (b instanceof KaliBackend k) k.wakeHeadless();
    }

    /** Start Kali if SSH isn't up (same path as {@code shell.run where=kali}). Null = ready. */
    public String ensureKaliUp() {
        Backend b = core.backends.get("kali");
        return (b instanceof KaliBackend k) ? k.ensureUp() : "Kali backend not available";
    }

    /** Prahari instance, so the voice front-end (which owns the STT/TTS executors) can wire Vaani. */
    public Prahari prahari(){ return core.prahari; }
    public boolean prahariOk(){ return core.prahari.ok(); }
    public Netra netra(){ return core.mastak.netra; }   // for the detail view's read-only accessors

    // Vaani (voice agent) lives with the STT/TTS executors in the GUI; it belongs to the head (Mastak),
    // just attached late once those executors exist. Set here also wires its log to the HUD.
    public void setVaani(Vaani v){ core.mastak.setVaani(v); if (v != null) v.setLog(this::status); }
    public String vaaniSummary(){ Vaani v = core.mastak.vaani(); return v != null ? v.summary() : "vaani …"; }
    public boolean vaaniOk(){ Vaani v = core.mastak.vaani(); return v == null || v.ok(); }
    public Vaani vaani(){ return core.mastak.vaani(); }   // for the detail view's read-only accessors

    /** Kaal (prospective memory): route a fired reminder to a prominent sink - the GUI wires this to speak it
     *  aloud + surface it, so a reminder actually reaches Yash instead of dying in the HUD log. */
    public void onReminderFired(java.util.function.Consumer<String> sink){ core.mastak.buddhi.kaal.setFireSink(sink); }

    public int toolCount(){ return registry.all().size(); }

    /** A snapshot of every registered tool, for the HELP panel's auto-generated capability list. Read-only;
     *  reflects the LIVE registry, so tools added later (plugins, self-authored) appear with no UI edit. */
    public java.util.List<Tool> tools(){ return new java.util.ArrayList<>(registry.all()); }

    /** Plugin tool names loaded this run (self-authored, script, jar), for the HUD's Plugins panel. */
    public java.util.List<String> plugins(){ return new java.util.ArrayList<>(core.pluginNames); }

    /** the brain pin (AUTO = use cloud brains when they help; LOCAL = stay fully on-device), for the HUD. */
    public AiRouter.Brain brain(){ return core.router.brain(); }
    /** Is a CLOUD brain actually the one working right now? True only when the network is up AND the pin isn't
     *  LOCAL. When false, the local model owns the GPU - the HUD orb uses this to still its core (offline focus). */
    public boolean cloudWorking(){ return core.router.online() && core.router.cloudEnabled(); }
    /** set + persist the brain pin. LOCAL keeps every model call on-device; web search / world-state stay live. */
    public void setBrain(AiRouter.Brain b){ core.router.setBrain(b); }

    /**
     * Run a direct tool-command line (the "/&lt;tool&gt;" power path), e.g. "clock", "fs.read path=~/notes.txt",
     * or "web.search query=mars". Parses the EXACT tool syntax and runs the step(s) through the SAME machinery as
     * a normal turn — so a WRITE/DANGEROUS tool still passes the Gate — then returns the collected output. Returns
     * a friendly message when the line isn't valid tool syntax. Synchronous: the caller runs it off the FX thread.
     */
    public synchronized String runToolCommand(String line) {
        if (line == null || line.isBlank()) return "Empty command — type /<tool> arg=value  (see Help → Tools).";
        String cmd = line.strip();
        java.util.List<Step> steps = planner.directSteps(cmd);
        if (steps == null || steps.isEmpty())
            return "“" + cmd + "” isn't a tool command.\n\nUse  /<tool> arg=value  — for example  /clock  or  /fs.read path=~/notes.txt\n"
                 + "Open Help → Tools for every tool and its arguments.";
        Cancel.begin();
        Journal journal = new Journal("cmd-" + System.currentTimeMillis());
        RunContext ctx = new RunContext(journal.doneOutputs(), StepBudget.unlimited());
        int n = 0;
        for (Step s : steps) {
            if (SpeakStream.cancelled()) break;
            engine.runStep(s, ctx, journal, n++);
        }
        String out = journal.doneOutputs().values().stream().reduce((a, b) -> b).orElse("");
        if (out.isBlank()) {
            String err = engine.lastError();
            out = (err != null && !err.isBlank()) ? err : "(the command ran but produced no output)";
        }
        return out;
    }

    // ---- conversational messaging (Sampark): talk to people without spelling out the platform ----

    /** Names of the pending contact-pick options, for the UI to render as clickable chips (empty when none). */
    public java.util.List<String> pendingContactChoices(){ return sampark.pendingLabels(); }

    /** Signals that a from-memory answer ADMITTED it fell short in a way TOOLS could fix - lack of access, no
     *  data, couldn't find, or a training-cutoff hedge. Deliberately about capability/availability, NOT ordinary
     *  hedging ("I think", "probably"): those are honest calibration on a real answer, not a failure to escalate. */
    private static final String[] INSUFFICIENT = {
        "i don't have access", "i do not have access", "i can't access", "i cannot access",
        "don't have real-time", "do not have real-time", "no access to real-time", "not have real time",
        "as of my last", "as of my knowledge", "as of my training", "my training data", "my knowledge cutoff",
        "up to my last update", "i can't browse", "i cannot browse", "i'm not able to browse", "unable to browse",
        "i couldn't find", "i could not find", "couldn't find any", "could not find any", "wasn't able to find",
        "was not able to find", "i don't have information", "don't have that information", "don't have enough information",
        "i'm unable to", "i am unable to", "i'm not able to", "i am not able to", "no results found" };

    /**
     * True when a FAST-PATH answer openly admits it fell short in a way a real tool run could fix (no access, no
     * data, couldn't find, a training-cutoff hedge) - so the mis-route should escalate to the full tool loop.
     * Capped so it reads only a compact self-report, and matched on lowercase substrings. Pure + static.
     */
    static boolean looksInsufficient(String out) {
        if (out == null) return false;
        String s = out.toLowerCase();
        for (String sig : INSUFFICIENT) if (s.contains(sig)) return true;
        return false;
    }

    /** Short push-back phrases that mean "the last answer was wrong — redo it". */
    private static final String[] CORRECTION = {
        "that's wrong", "thats wrong", "that is wrong", "you're wrong", "youre wrong", "you are wrong",
        "wrong answer", "that's incorrect", "thats incorrect", "that is incorrect", "incorrect",
        "not correct", "that's not right", "thats not right", "not right", "that's not it", "thats not it",
        "that's false", "thats false", "it's false", "that's a lie", "nope", "no that's wrong",
        "try again", "look it up", "check again", "double check", "double-check", "verify that", "recheck" };

    /**
     * True when this turn is a SHORT correction of the previous answer (not a fresh request that merely mentions
     * "wrong"). Length-capped so "explain why my code is wrong" - a real task - is never mistaken for push-back,
     * and matched against the exact push-back phrases above. Pure + static.
     */
    static boolean isCorrection(String goal) {
        if (goal == null) return false;
        String g = goal.toLowerCase().strip().replaceAll("[.!,]+$", "");
        if (g.isEmpty() || g.length() > 40) return false;   // a long message is a new request, not a bare "no, wrong"
        if (g.equals("no") || g.equals("nope") || g.equals("nah") || g.equals("wrong") || g.equals("false"))
            return true;
        for (String c : CORRECTION) if (g.equals(c) || g.startsWith(c + " ") || g.contains(c)) return true;
        return false;
    }

    /**
     * Add a plugin jar at runtime - the "add plugins of my own" control. Copies the chosen jar into the plugins
     * folder (so it also loads on the next start), loads its Tool services, and registers each one whose name
     * doesn't shadow an existing tool (a plugin can never override a core tool). Returns a human-readable
     * summary; never throws to the caller. A jar plugin runs in-process with Vyom's privileges - the user picks
     * the file in a native chooser, so this is user-authorised; only add jars you trust.
     */
    public synchronized String installPlugin(java.io.File jar) {
        try {
            if (jar == null || !jar.isFile() || !jar.getName().toLowerCase().endsWith(".jar"))
                return "not a .jar file";
            java.nio.file.Path dir = java.nio.file.Paths.get(AppDirs.workspace(), "plugins");
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Path dest = dir.resolve(jar.getName());
            java.nio.file.Files.copy(jar.toPath(), dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            java.util.List<Tool> loaded = PluginLoader.loadJar(dest);
            if (loaded.isEmpty())
                return "no tools found in " + jar.getName() + " — a plugin jar must declare its Tool(s) as a service (META-INF/services/Tool)";
            java.util.List<String> added = new java.util.ArrayList<>(), shadowed = new java.util.ArrayList<>();
            for (Tool t : loaded) {
                if (registry.get(t.name()) != null) { shadowed.add(t.name()); continue; }   // never shadow a core/loaded tool
                registry.register(t);
                core.pluginNames.add("jar:" + t.name());
                added.add(t.name());
            }
            if (added.isEmpty()) return "already loaded (" + String.join(", ", shadowed) + ")";
            String msg = "added " + added.size() + " tool" + (added.size() == 1 ? "" : "s") + ": " + String.join(", ", added);
            if (!shadowed.isEmpty()) msg += "  ·  skipped (name in use): " + String.join(", ", shadowed);
            return msg;
        } catch (Exception e) {
            return "install failed: " + e.getMessage();
        }
    }

    // ---- no-code plugins (shell + http): the in-app manager, live with no restart ----

    /** Every no-code plugin on disk (enabled AND disabled), for the Plugins manager to render + edit. */
    public synchronized java.util.List<PluginSpec> pluginSpecs(){ return PluginStore.load(); }

    /** The live no-code plugin named {@code n}, or null — used to pre-fill the Edit form. */
    public synchronized PluginSpec pluginSpec(String n){
        for (PluginSpec s : PluginStore.load()) if (s.name.equals(n)) return s;
        return null;
    }

    /**
     * Create or replace a no-code plugin: validate it, persist it, and update the LIVE registry (register when
     * enabled, unregister when not) so the change takes effect with no rebuild. A no-code plugin may only replace
     * one of its own kind — it can never shadow a built-in, jar, or self-authored tool. Returns null on success,
     * else a short human reason it was refused.
     */
    public synchronized String savePlugin(PluginSpec spec){
        if (spec == null) return "no plugin given";
        String bad = spec.validate();
        if (bad != null) return bad;
        Tool existing = registry.get(spec.name);
        if (existing != null && !(existing instanceof PluginTool))
            return "the name '" + spec.name + "' is already used by a built-in tool";
        java.util.List<PluginSpec> specs = PluginStore.load();
        specs.removeIf(s -> s.name.equals(spec.name));
        specs.add(spec);
        PluginStore.save(specs);
        rewire(spec.name, spec.enabled ? spec : null);
        return null;
    }

    /** Delete a no-code plugin from disk and the live registry. Refuses anything that isn't a no-code plugin. */
    public synchronized String removePlugin(String name){
        Tool existing = registry.get(name);
        if (existing != null && !(existing instanceof PluginTool)) return "'" + name + "' is not a no-code plugin";
        java.util.List<PluginSpec> specs = PluginStore.load();
        if (!specs.removeIf(s -> s.name.equals(name))) return "no plugin named '" + name + "'";
        PluginStore.save(specs);
        rewire(name, null);
        return null;
    }

    /** Turn a no-code plugin on or off: persisted, and registered/unregistered live. Returns null on success. */
    public synchronized String setPluginEnabled(String name, boolean on){
        java.util.List<PluginSpec> specs = PluginStore.load();
        PluginSpec updated = null;
        for (int i = 0; i < specs.size(); i++)
            if (specs.get(i).name.equals(name)) { updated = specs.get(i).withEnabled(on); specs.set(i, updated); break; }
        if (updated == null) return "no plugin named '" + name + "'";
        PluginStore.save(specs);
        rewire(name, on ? updated : null);
        return null;
    }

    /** Drop {@code name} from the live registry + HUD list, then re-register it when {@code spec} is non-null. */
    private void rewire(String name, PluginSpec spec){
        registry.unregister(name);
        core.pluginNames.removeIf(n -> n.equals(name));
        if (spec != null) {
            registry.register(new PluginTool(spec, core.backends));
            core.pluginNames.add(name);
        }
    }

    /** Start a fresh session: wipe the running conversation context so the next turn has no carry-over. */
    public void newSession(){ conversation.clear(); Sankalp.I.clear(); }

    /** Manually compact the running conversation (the "/compact" shortcut): fold the live window into the
     *  condensed rolling summary and release the detailed turns. Continuity survives; heavy context is freed. */
    public synchronized String compactConversation(){ return conversation.compact(); }

    /** Snapshot the current session's conversation context (to persist it when switching sessions). */
    public String exportConversation(){ return conversation.export(); }

    /** Resume a saved session: replace the running context with the one that was persisted for it. */
    public void loadConversation(String data){ conversation.importState(data); }

    private boolean lastFastPath = false;      // did the last run skip planning via the fast path?
    private volatile boolean lastTurnCloud = false;
    private volatile String chainStop;         // B3: the honest reply when a see→act chain couldn't see the screen
    private String lastIcchaOffer = "";        // the Iccha offer appended last turn - so it never repeats back-to-back

    /** true if the most recent run answered via a cloud model (vs local ollama). */
    public boolean lastUsedCloud(){ return lastTurnCloud; }

    /** true if the most recent run took the deterministic fast path (no planning LLM call). */
    public boolean lastUsedFastPath(){ return lastFastPath; }

    /** name of the cloud model that won the most recent race (empty if local/unknown). */
    public String lastCloudWinner(){ return core.router.lastCloudWinner(); }

    /** Run a single goal (one iteration of Main's loop). Returns the final output. */
    /**
     * Run a scheduled goal on Vyom's own initiative and deliver the result to the user. Same engine as a typed
     * request (plan -> tools -> answer), then handed to the HUD via onProactive so it lands as a bubble + a
     * macOS notification even though the user didn't ask just now. Exceptions are swallowed - a background task
     * must never crash the app.
     */
    public void runProactive(String goal) {
        if (goal == null || goal.isBlank()) return;
        String out;
        try { out = run(goal); }
        catch (Exception e) { out = "(scheduled task '" + goal + "' failed: " + e.getMessage() + ")"; }
        if (out == null || out.isBlank()) out = "(done — nothing to report)";
        if (listener != null) listener.onProactive(goal, out);
    }

    /** Public turn entry: brackets the whole run with the BackgroundGate so the in-app background mind stands
     *  down while an answer is being produced (it resumes when the turn ends). Nesting-safe for sub-runs. */
    public synchronized String run(String goal) {
        BackgroundGate.enterTurn();
        TurnLap.begin();   // A0: per-turn stage profile (one TURN line at the outermost end; nested runs fold in)
        try { return guardTurn(goal, () -> runInner(goal)); }
        finally { TurnLap.end(); BackgroundGate.exitTurn(); }
    }

    /** A turn body that may fault. */
    @FunctionalInterface interface TurnBody { String run() throws Exception; }

    /**
     * Phase 10 robustness (Part 03 §11 L169-177 — the OUTPUT axis is a SEPARATE axis from content and must survive a
     * failed content faculty: a system can be "attending yet unable to act", and "each case needs its own detection
     * and handling"). The answer path ALWAYS returns something honest and never propagates a raw exception to the
     * caller: an uncaught fault from ANY faculty on the turn (planner, grounding, Bodh, Gyan, Nirnay, Samiksha, a
     * reflex…) is recorded (so it surfaces in the HUD feed and the "what failed" view) and the turn degrades to a
     * brief, honest reply. A turn that does not throw is returned verbatim — byte-parity for the normal path. A fatal
     * {@link Error} (OOM/StackOverflow) is deliberately NOT swallowed. Package-private + static so the containment
     * contract is unit-testable without constructing the whole engine.
     */
    static String guardTurn(String goal, TurnBody body) {
        try {
            return body.run();
        } catch (Exception e) {
            Fault.note("turn", e);
            return degradedTurnMessage();
        }
    }

    /** the honest degraded reply when a turn faulted (pure + constant, so it is testable and never itself throws). */
    static String degradedTurnMessage() {
        return "I hit an internal error working on that one, so I couldn't finish it — it's been logged "
             + "(ask \"what failed\" to see it). Please try again or rephrase.";
    }

    private synchronized String runInner(String goal) {
        // We now hold the engine lock, so this is the active run: clear any stop the PREVIOUS run left set
        // (a user STOP, or a "superseded" request from the very command that started us). Doing it here -
        // under the lock, not in the UI thread before it - is what lets a new command interrupt a running
        // one: the old run keeps seeing 'requested()' until it releases the lock, then we start clean.
        Cancel.begin();
        goal = goal == null ? "" : goal.strip();
        if (goal.isEmpty()) return "";
        core.mastak.touch();    // user is active - defer the mind's background work (gather + refine)

        // built-in commands (mirrors Main.java)
        if (goal.equals("memory")) {
            if (memory.isEmpty()) return "nothing remembered yet";
            StringBuilder sb = new StringBuilder();
            int i = 1; for (String f : memory.all()) sb.append(i++).append(". ").append(f).append("\n");
            return sb.toString().strip();
        }
        if (goal.startsWith("remember ")) {
            String fact = goal.substring(9).strip();
            if (fact.isEmpty()) return "remember what?";
            memory.remember(fact); return "remembered: " + fact;
        }
        if (goal.startsWith("forget ")) {
            try { int n = Integer.parseInt(goal.substring(7).strip());
                return memory.forget(n) ? "forgotten #" + n : "no fact #" + n;
            } catch (NumberFormatException e) { return "usage: forget <number>"; }
        }
        if (goal.equals("clear")) { conversation.clear(); return "conversation cleared"; }
        if (goal.equals("tools")) {
            StringBuilder sb = new StringBuilder();
            for (Tool t : registry.all()) sb.append(t.name()).append("  ").append(t.description()).append("\n");
            return sb.toString().strip();
        }
        // Skill Evolution (Kaushal): show the repertoire Vyom has crystallized from approaches that kept working.
        if (goal.equals("skills")) {
            java.util.List<Kaushal.Skill> sk = Kaushal.I.skills();
            if (sk.isEmpty())
                return "No skills crystallized yet — I promote an approach to a named skill once it's worked a "
                     + "few times. Keep using me and they'll appear here.";
            StringBuilder sb = new StringBuilder("Skills I've learned (approaches proven by repeated success):\n");
            int i = 1;
            for (Kaushal.Skill s : sk)
                sb.append(i++).append(". ").append(s.label).append("  — used ").append(s.uses).append("×")
                  .append(s.exampleGoal == null || s.exampleGoal.isBlank() ? "" : "  (e.g. \"" + s.exampleGoal + "\")")
                  .append("\n");
            return sb.toString().strip();
        }
        // Dynamic autonomy (Svaraj): review what Vyom has been trusted to do on its own, and every action it took.
        if (goal.equals("autonomy") || goal.equals("what did you do on your own")) {
            Svaraj s = core.gate.svaraj();
            StringBuilder sb = new StringBuilder(s.summary()).append("\n");
            java.util.List<String> recent = s.recentAuto();
            if (recent.isEmpty()) sb.append("I haven't taken any action on my own yet.");
            else {
                sb.append("Recent actions I took on my own (all reversible — undo any with checkpoint):\n");
                for (int k = Math.max(0, recent.size() - 10); k < recent.size(); k++)
                    sb.append("- ").append(recent.get(k)).append("\n");
            }
            return sb.toString().strip();
        }
        // Faults (diagnostics): surface what has silently failed, so nothing hides. "faults" / "what failed".
        if (goal.equals("faults") || goal.equals("what failed") || goal.equals("what went wrong")) {
            java.util.List<String> f = Fault.recent(15);
            if (f.isEmpty()) return "Nothing has failed — no faults recorded this run. (I log real failures here "
                                  + "so they never fail silently.)";
            StringBuilder sb = new StringBuilder("Recent faults (" + Fault.count() + " total this run — newest last):\n");
            for (String line : f) sb.append("- ").append(line).append("\n");
            return sb.toString().strip();
        }

        // Lifecycle (read-only): every resource Vyom runs — up?, started by me?, its mode policy, idle / keep-alive.
        if (goal.equals("lifecycle") || goal.equals("what are you running") || goal.equals("what is running")) {
            return Lifecycle.report();
        }

        // Kaal (prospective memory): "remind me to … in 10 minutes / at 6pm" is a scheduling request, not a task
        // to plan - it's an intention to hold. Capture + persist it and answer with a confirmation now; Vyom's
        // background alarm surfaces it when it comes due. Only fires on a real reminder cue + a parseable time;
        // anything else falls straight through to normal handling.
        String reminder = null;
        try { reminder = core.mastak.buddhi.kaal.capture(goal); }
        catch (Exception e) { Fault.note("kaal.capture", e); }   // Phase 10: a reminder hiccup falls through to normal handling, never breaks the turn
        if (reminder != null) { conversation.add(goal, reminder); phase("idle"); return reminder; }

        // PHASE 7 — the reportable self-model (BRAIN-ROADMAP §D Phase 7 acceptance #2; docs/brain-research/
        // 23-consciousness.md §11 "a reportable self-model for honest status + uncertainty"; 18-default-mode-network.md
        // §11 the self-hub). "What are you doing / how sure are you?" is a self-STATE question — answered INSTANTLY from
        // the REAL state (identity, the mode now driving, the global winner, the calibration + gaps), model-free, like
        // the memory/faults/kaal reflexes above. No LLM, no improvisation (Personality's never-invent rule, P12), and
        // the self/other wall holds (the report reads only self-state, never the user-model, P12). A reflex, so it never
        // waits on the planner — the answer MATCHES the trace because it is read from the same live faculties.
        Antahkarana selfModel = core.mastak.buddhi.antahkarana;
        if (selfModel != null && Antahkarana.isStateQuestion(goal)) {
            String self = null;
            try { self = selfModel.report(); }
            catch (Exception e) { Fault.note("selfmodel.report", e); }   // Phase 10: fall through to normal handling on a hiccup
            if (self != null && !self.isBlank()) { conversation.add(goal, self); phase("idle"); return self; }
        }

        // INTEROCEPTION reflex (Part 10 insula; §B.1 Freshness Contract). A POWER-STATE question — "am I charging?",
        // "what's my battery?" — is a live read of Vyom's OWN machine, not a task to plan. Left to the planner it
        // proposed a `system_profiler` shell step while Jagat ALREADY held the battery fresh (the very field the
        // freshness redevelopment is built on). Answer it INSTANTLY from the live sensor, model-free, like the
        // time/date reflex (FastRouter → clock.now) and the self-state reflex above — forcing a fresh re-sample so
        // the charging state is current. BRAIN-AUDIT R1: it no longer short-circuits on a substring keyword — the
        // precondition is a WORD-BOUNDED power variable bound to the SELF, and the reflex is routed through the Dwar
        // gate where the deliberate controller can OUT-VOTE it (Part 06 dual-controller arbitration; see
        // Jagat.powerReflex). "put it on account" / "the charging bull" / "is my phone charging" / a conceptual "how
        // does charging work" never fire or lose at the gate, and a stale reading is withheld there → all fall through
        // to normal answering, as does no battery hardware (null answer).
        try {
            String power = Jagat.I.powerReflex(goal);
            if (power != null && !power.isBlank()) { conversation.add(goal, power); phase("idle"); return power; }
        } catch (Exception e) { Fault.note("power.reflex", e); }   // fall through to normal handling on any hiccup

        // Outbound conversational messaging (the old Sampark "send/reply" interception) was removed: outbound
        // messaging now goes through the cua desktop-automation subsystem, so "send X" falls straight through to
        // normal planning. Sampark's reply-context is still populated by the Doot inbound listener.

        // Correction (the human-in-the-loop rescue for a CONFIDENTLY-WRONG answer): no system can reliably
        // detect its own hallucination, so the one trustworthy "that was wrong" signal is YOU saying so. When
        // this turn is a short push-back ("that's wrong", "incorrect", "try again", "look it up") and there's a
        // previous question to redo, re-run THAT question through the full pipeline with an explicit "verify,
        // don't answer from memory" instruction - turning your correction into the trigger that makes Vyom work
        // the problem with tools instead of repeating the mistake. Reentrant (synchronized is re-lockable on this
        // thread); the rework text isn't itself a correction and isn't fast-path-able, so it can't loop or short-
        // circuit. The wrong turn is left in context on purpose, so the redo can see what to avoid.
        if (isCorrection(goal)) {
            String prev = conversation.lastUserGoal();
            if (prev != null && !prev.isBlank() && !isCorrection(prev)) {
                status("got it — that was wrong. Let me verify this properly…");
                return run(prev + "\n\n(My previous answer to this was wrong. Do NOT answer from memory — "
                         + "verify with tools/web and give the corrected answer.)");
            }
        }

        // ---- normal goal: plan then run (mirrors Main.java) ----
        activeGoal = goal;   // for the self-correct recovery hook
        turnGoal = goal == null ? "" : goal;
        core.habits.record(goal);   // temporal learning: log real goals so recurring ones become habits
        Sankalp.I.observe(goal);    // intent gravity: track the active thread so terse follow-ups resolve to it
        // Prerna (reward): this new message is Yash's reaction to the PREVIOUS answer. Reward that answer by
        // its confidence (read from the shared workspace) and by this message's feeling (gratitude = a win).
        Chetana.Focus prev = core.mastak.buddhi.chetana.now();
        if (prev != null && prev.confidence != null) core.mastak.buddhi.prerna.record(prev.goal, prev.confidence, prev.salience);
        core.mastak.buddhi.prerna.feedback(Manas.read(goal));
        // Prerna -> Atma: real gratitude is evidence he was genuinely useful; over time that folds into his soul.
        if (Manas.read(goal) == Manas.Mood.GRATEFUL || Manas.read(goal) == Manas.Mood.HAPPY)
            core.mastak.buddhi.atma.observe(Atma.Trait.USEFULNESS);
        // Smriti (episodic memory): Dhyaan decides what's worth keeping - a salient (emotional / hard / emphasised)
        // turn burns into the timeline; idle small talk washes over. So what Vyom remembers is what mattered.
        Manas.Mood mood = Manas.read(goal);
        // Dharma (conscience): if the ask sits against who he is (dishonesty, disloyalty, pretending to be
        // human), he names the tension honestly rather than swallowing it. He doesn't BLOCK here - the Gate is
        // the hard stop on risky actions; this is him living out "honesty above comfort". The note goes to the
        // HUD AND is woven into the reply below, so a voice user actually hears the conscience, not just the HUD.
        Dharma.Verdict conscience = Dharma.weigh(goal);
        String conscienceNote = conscience.aligned ? null : conscience.note;
        if (conscienceNote != null) status("conscience - " + conscienceNote);
        double epSalience = Dhyaan.salience(goal, mood, Vivek.classify(goal));
        if (goal.strip().length() >= 12 && Dhyaan.worthKeeping(epSalience))
            // carry the Dhyaan salience tag so Manthan's REPLAY stage replays the salient first (Phase 6, §C.4).
            core.mastak.buddhi.smriti.remember("Yash asked: " + goal.strip()
                + (mood != Manas.Mood.NEUTRAL ? " (" + mood.toString().toLowerCase() + ")" : ""), epSalience);
        core.mastak.noteGoal(goal);   // seed the mind's research with what the user actually asks about
        phase("thinking");

        // Hierarchical planning (Yojana): a large, MULTI-PART objective is broken into ordered sub-goals, each
        // run through the normal engine path, instead of being crammed into one flat 6-step plan. The gate is
        // conservative and the model decomposition can decline (returns < 2 sub-goals) - either way it falls
        // straight through to the normal single-plan path below, so ordinary goals are completely unaffected.
        boolean godTier = core.mastak.buddhi.tier(goal) == Vivek.Level.GOD_TIER;
        if ((godTier || Yojana.shouldDecompose(goal)) && core.router.online()) {
            String hout = runHierarchical(goal);
            if (hout != null) {
                conversation.add(goal, hout);
                maybeLearn(goal);
                phase("idle");
                return hout.isBlank() ? "done" : hout;
            }
        }

        String winnerBefore = core.router.lastCloudWinner();   // to detect if a cloud answered this turn

        // ULTRA-FAST PATH: obvious requests (open/close an app, time/date, a greeting or a
        // simple concept question) become steps deterministically - NO planning LLM round-trip.
        // Validated against the live registry so a rule can never run an unknown tool.
        // ATTACHMENTS FIRST: a file the user explicitly attached is routed deterministically by TYPE -
        // an image -> image.look (vision), anything else -> fs.read. This runs before FastRouter and the
        // plan cache, so a fuzzy plan can never send a screenshot to photo.show ("show it") + ask ("answer
        // from thin air") - the bug where Vyom displayed the image but said it couldn't see it.
        Planned chosen = choosePlan(goal);
        List<Step> plan = chosen.plan();
        lastFastPath = chosen.fast();
        boolean fromCache = chosen.fromCache();
        String chainGoal = chosen.loopGoal();   // B3: non-null = a see→act chain (deterministic seed, looped)
        chainStop = null;

        if (SpeakStream.cancelled()) {
            phase("idle");
            return "";
        }

        if (plan.isEmpty()) {
            conversation.add(goal, "(couldn't do it)");
            phase("idle");
            return "no steps produced";
        }

        // Kalpana (imagination): before a consequential multi-step plan runs, rehearse it in his head - predict
        // the outcome and what could go wrong - so a flaw is caught before reality, not after. Only for a plan
        // that actually contains a GRAVE step (checked over tool+args, so a dangerous shell command is caught too).
        // The foresight goes to the HUD AND, when it flags a real risk, is woven into the reply below - so Yash
        // actually hears "before I do this, heads up: …", not just a line in the log he never sees.
        String foresightNote = null;
        if (!lastFastPath && plan.size() >= 2 && !SpeakStream.cancelled()) {
            boolean grave = plan.stream().anyMatch(s -> Kalpana.foresee(s.tool() + " " + s.args()).risk == Kalpana.Risk.GRAVE);
            if (grave) {
                StringBuilder pt = new StringBuilder();
                for (Step s : plan) pt.append("- ").append(s.tool()).append(' ').append(s.args()).append('\n');
                String foresight = core.mastak.buddhi.kalpana.simulate(goal, pt.toString());
                if (foresight != null && !foresight.isBlank()) {
                    status("imagined it through - " + foresight.split("\\r?\\n")[0].strip());
                    String risk = Kalpana.riskLine(foresight);   // the concrete risk, if the rehearsal found one
                    if (risk != null) foresightNote = "Before I do this — heads up: " + risk;
                }
            }
        }

        String runId = "run-" + System.currentTimeMillis();
        Journal journal = new Journal(runId);
        journal.savePlan(plan);
        status("running " + plan.size() + " steps  [" + runId + "]");
        phase("speaking");

        // Agentic loop (like a real agent turn): run the seed plan, then keep deciding the next step from
        // the observed results until the goal is DONE. Fast-path plans are deterministic - run them as-is,
        // no loop. Safety is the SAME as mine: every WRITE/DANGEROUS step still passes the Gate, and the
        // StepBudget hard-caps total steps + time so it can never run away. See docs/JARVIS-ROADMAP.md #1.
        StepBudget budget = (lastFastPath && chainGoal == null) ? StepBudget.unlimited() : StepBudget.forLoop(40, 600);
        RunContext ctx = new RunContext(journal.doneOutputs(), budget);
        boolean done = runAgentic(chainGoal != null ? chainGoal : goal, plan, ctx, journal,
                !lastFastPath || chainGoal != null);

        // Adapt on a wrong guess (the "a mis-route isn't a dead end" quality): FastRouter is a keyword router that
        // runs BEFORE any model, so it can send a real task down a one-shot deterministic route that then falls
        // short - it either produces NOTHING, or the quick answer openly ADMITS it couldn't do the thing ("I don't
        // have access", "I couldn't find that", "as of my training…"). Rather than dead-end on that, escalate ONCE
        // into the full planner + agentic loop - now the model, not a keyword, works the problem WITH TOOLS.
        // A BLANK result escalates unconditionally (even a re-ask can recover a dropped answer). A non-blank
        // INSUFFICIENT one escalates only if the fresh plan actually brings tools to bear - re-asking the same
        // question with no tools would just reproduce the same "I couldn't", and a genuinely unanswerable/opinion
        // ask stays put. Not recursive (re-plans + re-runs inline), so the finalization below still runs once;
        // clearing lastFastPath means the escalated real plan is learned/attributed correctly.
        // (Not for a B3 chain: it already looped, and a failed screen read must end honestly, not be re-planned blind.)
        if (lastFastPath && chainGoal == null && !SpeakStream.cancelled()) {
            String fastOut = journal.doneOutputs().values().stream().reduce((a, b) -> b).orElse("");
            boolean blank = fastOut.isBlank();
            boolean weak  = !blank && looksInsufficient(fastOut);
            if (blank || weak) {
                long tPlan = TurnLap.mark();
                List<Step> full = planner.plan(goal);
                TurnLap.add("plan", tPlan);
                boolean usesTools = full != null && !(full.size() == 1 && full.get(0).tool().equals("ask"));
                if (full != null && !full.isEmpty() && (blank || usesTools)) {
                    status(blank ? "that quick route came back empty — working it properly…"
                                 : "that quick answer fell short — verifying with tools…");
                    lastFastPath = false;
                    plan = full;
                    journal = new Journal("run-" + System.currentTimeMillis());
                    journal.savePlan(plan);
                    budget = StepBudget.forLoop(40, 600);
                    ctx = new RunContext(journal.doneOutputs(), budget);
                    done = runAgentic(goal, plan, ctx, journal, true);
                }
            }
        }

        boolean stopped = SpeakStream.cancelled() || "stopped".equals(engine.lastError());

        // cloud vs local for the HUD: fast path -> did a cloud actually answer this turn;
        // planned path -> keep the existing signal (which model produced the plan).
        String winnerAfter = core.router.lastCloudWinner();
        boolean cloudAnswered = !winnerAfter.isBlank() && !winnerAfter.equals(winnerBefore);
        lastTurnCloud = lastFastPath ? cloudAnswered : planner.lastPlanUsedCloud();

        String rawLastOutput = journal.doneOutputs().values().stream().reduce((a, b) -> b).orElse("");
        // A UI-action marker (VYOM_WEB / VYOM_YT_* / VYOM_VIEW / VYOM_PLAY / VYOM_CONSOLE / VYOM_LINKREPORT) is
        // what makes the HUD actually open a web window, play media, or show an image. Two things used to eat it,
        // so Vyom would narrate success while nothing appeared on screen:
        //   1) reduce(last) keeps ONLY the last step's text — in a multi-step plan (e.g. web.open then a verify
        //      step) the marker produced by the earlier step was dropped, and the window never opened.
        //   2) synthesizeAnswer() rewrites a long raw output into prose, stripping the marker.
        // Fix: find the marker-bearing output from ANY step (last one wins, matching reduce's semantics) and use
        // it verbatim — never synthesize over it — so the marker always reaches the HUD intact.
        String markerOutput = null;
        for (String o : journal.doneOutputs().values()) if (containsUiMarker(o)) markerOutput = o;
        String lastOutput = (markerOutput != null)
                ? markerOutput
                : ((done && !ctx.trace().isEmpty() && ctx.trace().stream().allMatch(RunContext.Executed::ok))
                        ? synthAnswerTimed(goal, ctx, rawLastOutput) : rawLastOutput);

        if (stopped) {
            phase("idle");
            if (!lastOutput.isBlank()) conversation.add(goal, lastOutput);
            return lastOutput;
        }

        // Outcome from the observable trace: self-debugging routes AROUND a failed non-critical step, so a run
        // can finish PARTIALLY - some steps done, some not. Report that honestly instead of calling the whole
        // thing a clean success or a total failure.
        boolean anyFail    = ctx.trace().stream().anyMatch(e -> !e.ok());
        boolean anyOk      = ctx.trace().stream().anyMatch(RunContext.Executed::ok);
        boolean fullSuccess = done && !anyFail;

        if (!done) {
            // a hard stop the loop couldn't route past: a user decline (cancel/stopped was handled above).
            String err = engine.lastError();
            if (err.startsWith("you declined") || err.equals("stopped")) {
                if (lastOutput.isEmpty()) lastOutput = err;
            } else {
                recordLesson(goal, ctx, err);   // JARVIS: learn from this failure so it isn't repeated
                String smart = reflectOnFailure(goal, plan, err);
                if (smart != null && !smart.isBlank()) lastOutput = smart;
                else if (lastOutput.isEmpty()) lastOutput = err.isBlank() ? "That didn't work." : err;
            }
        } else if (fullSuccess) {
            // Iccha (will): the reactive->proactive lean, in its safe form - he forms a wish about the useful
            // next step and OFFERS it, phrased as a question. He never acts on it; Yash's yes is what runs it.
            // Don't tack the SAME offer on two turns running - a line that repeats every reply reads as a bug,
            // not initiative. A turn with no offer breaks the streak, so a genuine habit can resurface later.
            String offer = icchaOffer(ctx, lastOutput, goal);
            if (offer != null && !lastOutput.isBlank() && !offer.equals(lastIcchaOffer))
                lastOutput = lastOutput + "\n\n" + offer;
            lastIcchaOffer = offer == null ? "" : offer;
        } else if (anyOk) {
            // PARTIAL success: some steps worked, some didn't. Say plainly what got done and what didn't,
            // instead of pretending it fully worked or throwing the whole run away.
            recordLesson(goal, ctx, engine.lastError());
            String note = partialNote(ctx);
            lastOutput = lastOutput.isBlank() ? note : lastOutput + "\n\n" + note;
            lastIcchaOffer = "";
        } else {
            // ran to completion but EVERY step failed -> a genuine failure; be honest + useful.
            recordLesson(goal, ctx, engine.lastError());
            String smart = reflectOnFailure(goal, plan, engine.lastError());
            if (smart != null && !smart.isBlank()) lastOutput = smart;
            else if (lastOutput.isEmpty()) lastOutput = "That didn't work.";
            lastIcchaOffer = "";
        }

        // B3 honesty gate: a see→act chain stopped because the screen wasn't actually seen - say exactly that (no
        // synthesized "done", no failure-reflection guess, no offer). Nothing was acted on.
        if (chainStop != null) { lastOutput = chainStop; lastIcchaOffer = ""; }

        // Self-learning: reinforce/promote a plan ONLY on a FULL success (JARVIS-ROADMAP - learn from what truly
        // worked). A partial or failed run is never learned as a proven route; a REMEMBERED plan that didn't fully
        // succeed is demoted so a stale plan stops being replayed. Fast-path + fresh cloud plans are left out.
        if (!lastFastPath) {
            if (fullSuccess) {
                if (fromCache || !planner.lastPlanUsedCloud()) planCache.reinforce(goal, plan);
                // Also learn the APPROACH (the tool-chain) so a new-but-similar goal can reuse a proven
                // route, even a cloud-planned one - the Playbook generalises where PlanCache is exact-match.
                if (plan.size() >= 2) core.playbook.record(goal, plan);
                // Skill Evolution: count this proven tool-chain; once it's worked enough times Kaushal
                // promotes it to a named, reusable skill in Vyom's repertoire.
                Kaushal.I.observe(goal, plan);
            } else if (fromCache) {
                planCache.penalize(goal);
            }
        }

        // Kalpana: if the rehearsal foresaw a real risk, say it to Yash (not just the HUD) before the result.
        if (foresightNote != null && !lastOutput.isBlank())
            lastOutput = foresightNote + "\n\n" + lastOutput;

        // Dharma: weave the conscience note into the reply so a voice user actually hears him name the tension,
        // not just the HUD - he says the honest concern first, then the answer. He still answers (never blocks).
        if (conscienceNote != null && !lastOutput.isBlank())
            lastOutput = conscienceNote + "\n\n" + lastOutput;

        conversation.add(goal, lastOutput);
        maybeLearn(goal);   // JARVIS memory: quietly note durable preferences (async, non-blocking)
        // Relationship graph (Sambandh): link this turn's topic to the files it touched and people it involved,
        // read straight from the trace - so connections grow for free from what actually happened.
        Sambandh.I.observe(topicKey(goal), ctx.trace());
        phase("idle");
        return lastOutput.isEmpty() ? (done ? "plan complete" : "plan stopped") : lastOutput;
    }

    /** the topic key for the relationship graph: the active-intent subject if there is one, else the goal (capped). */
    private String topicKey(String goal) {
        String f = Sankalp.I.focus();
        if (f != null && !f.isBlank()) return f;
        String g = goal == null ? "" : goal.strip().replaceAll("\\s+", " ");
        return g.length() > 60 ? g.substring(0, 60) : g;
    }

    /** A chosen plan for a goal: the steps, whether it's a deterministic fast path, and whether it came from the
     *  remembered-plan cache. One place for plan selection, shared by the top-level turn and each sub-goal. */
    private record Planned(List<Step> plan, boolean fast, boolean fromCache, String loopGoal) {
        Planned(List<Step> plan, boolean fast, boolean fromCache) { this(plan, fast, fromCache, null); }
    }
    // B3 SEE → ACT: a deterministic seed ([screen.read]) whose loop must STILL run - the agentic loop then picks the
    // act step from what the screen showed. loopGoal != null marks such a chain (it runs looped, unlike a plain fast
    // path); null = the classic behaviour (fast → as-is, planned → looped on the user's goal).

    /** Select the plan for a goal, exactly as the top-level turn does: attachment → direct tool → fast path →
     *  remembered plan → the LLM planner. Emits the same progress line. Never returns null (plan may be empty). */
    private Planned choosePlan(String goal) {
        long tPlan = TurnLap.mark();   // A0: the plan stage (cheap on attach/fast/cache, the planner LLM otherwise)
        try { return choosePlanInner(goal); }
        finally { TurnLap.add("plan", tPlan); }
    }

    private Planned choosePlanInner(String goal) {
        List<Step> att = attachmentPlan(goal);
        if (att != null) { TurnLap.route("attach"); status("reading attachment (" + att.get(0).tool() + ")"); return new Planned(att, true, false); }
        // NOTE: exact tool syntax ("fs.read path=…") is NOT auto-run here — a tool command must be prefixed with
        // "/" and goes through runToolCommand (output opens in its own window). Plain text is natural language.
        // B3 SEE → ACT ("read the error on my screen and fix it"): seed the screen read, keep the agentic loop ON so
        // the fix isn't dropped. BEFORE FastRouter, whose screen rule is a one-shot read with no loop.
        VisionChain.Chain chain = VisionChain.seeAct(goal);
        if (chain != null && registry.get(chain.seed().get(0).tool()) != null) {
            TurnLap.route("chain");
            status("see → act: reading the screen first, then acting on what's there");
            return new Planned(chain.seed(), true, false, chain.loopGoal());
        }
        List<Step> fast = FastRouter.fastPlan(goal);
        if (fast != null && registry.get(fast.get(0).tool()) != null) {
            TurnLap.route("fast");
            status("fast path (" + fast.get(0).tool() + ") - no planning needed"); return new Planned(fast, true, false);
        }
        List<Step> cached = trustedCachedPlan(planCache.get(goal), Dwar.I);
        if (cached != null) { TurnLap.route("cache"); status("(using remembered plan)"); return new Planned(cached, false, true); }
        TurnLap.route("planned");
        return new Planned(planner.plan(goal), false, false);   // fresh LLM plan (may be empty)
    }

    /**
     * BRAIN-AUDIT #3 — the efferent of a surprise. A remembered plan is a HABIT, "stale by design" (Part 06 §11), so it
     * is trusted only while its tools have not just failed their prediction: if the gate's circuit-breaker is armed for
     * any tool the cached plan uses, the breaker is consumed and the plan is NOT reused (null ⇒ re-plan), per Part 07
     * §11 L158 "If the prediction fails mid-plan, correct or re-plan; don't keep executing blind" and Part 06 §11 "a
     * PlanCache or Playbook entry must be re-validated when … prediction errors start rising". Relevance-filtered
     * (Part 15 §11 L109): a surprise on an unrelated tool leaves the cached plan trusted. Package-private + static so
     * the multi-turn integration test drives the exact production decision. Null-safe; never throws.
     */
    static List<Step> trustedCachedPlan(List<Step> cached, Dwar gate) {
        if (cached == null || cached.isEmpty() || gate == null) return cached;
        try {
            java.util.Set<String> tools = new java.util.LinkedHashSet<>();
            for (Step s : cached) if (s != null && s.tool() != null) tools.add(s.tool());
            return gate.consumeBreak(tools) == null ? cached : null;
        } catch (Exception e) { return cached; }   // a gate hiccup must never block a working plan
    }

    /**
     * Hierarchical execution (Yojana): decompose a large objective into ordered sub-goals and run each through
     * the normal engine path, chaining earlier results forward as context, then synthesise a wrap-up. Returns
     * null when the objective isn't actually decomposable (< 2 sub-goals) so the caller runs the flat path.
     */
    private String runHierarchical(String goal) {
        long tDec = TurnLap.mark();
        java.util.List<String> subs = planner.decompose(goal);
        TurnLap.add("decompose", tDec);
        if (subs == null || subs.size() < 2) return null;   // single task -> let the normal path handle it
        TurnLap.route("hier");
        status("breaking this into " + subs.size() + " parts");
        StringBuilder digest = new StringBuilder();
        int done = 0;
        for (int k = 0; k < subs.size(); k++) {
            if (SpeakStream.cancelled()) break;
            String sub = subs.get(k);
            status("part " + (k + 1) + "/" + subs.size() + ": " + sub);
            // give a later sub-goal the gist of what earlier ones produced, so it isn't planned in a vacuum
            String withCtx = digest.length() == 0 ? sub
                : sub + "\n\n(Context from earlier parts of this objective:\n" + digest.toString().strip() + "\n)";
            String out = executeSubGoal(withCtx);
            boolean ok = out != null && !out.isBlank();
            if (ok) { done++; digest.append("- ").append(sub).append(":\n").append(clip(out, 12000)).append("\n\n"); }
            else     { digest.append("- ").append(sub).append(": (couldn't complete)\n"); }
        }
        long tSyn = TurnLap.mark();
        try { return synthesize(goal, digest.toString(), done, subs.size()); }
        finally { TurnLap.add("synth", tSyn); }
    }

    /** Plan and run ONE sub-goal through the normal engine path; returns its final output ("" if none). Uses its
     *  own journal + budget, and does NOT touch the top-level turn's learning/faculty state. */
    private String executeSubGoal(String sub) {
        Planned p = choosePlan(sub);
        if (p.plan() == null || p.plan().isEmpty()) return "";
        Journal j = new Journal("sub-" + System.currentTimeMillis());
        StepBudget budget = p.fast() ? StepBudget.unlimited() : StepBudget.forLoop(40, 600);
        RunContext ctx = new RunContext(j.doneOutputs(), budget);
        boolean done = runAgentic(sub, p.plan(), ctx, j, !p.fast());
        // a fully-successful sub-goal still grows the skill repertoire (Kaushal), like a normal turn.
        if (done && ctx.trace().stream().allMatch(RunContext.Executed::ok) && p.plan().size() >= 2)
            Kaushal.I.observe(sub, p.plan());
        return j.doneOutputs().values().stream().reduce((a, b) -> b).orElse("");
    }

    /** weave the sub-results into a clear, honest wrap-up of the whole objective; offline, a plain digest. */
    private String synthesize(String goal, String digest, int done, int total) {
        if (!SpeakStream.cancelled() && core.router.online() && !core.router.clouds().isEmpty()) {
            String prompt = Personality.CORE + "\n\nYou carried out a multi-part objective for Yash by breaking "
                + "it into sub-tasks and doing each. Below is each sub-task and its result. Write a clear, concise "
                + "wrap-up in your own voice: what got accomplished, and honestly flag anything that didn't. Don't "
                + "restate the raw results verbatim.\n\nObjective: " + goal + "\n\nSub-tasks and results:\n" + digest;
            String reply = core.router.askCloudsRace(prompt, CloudPicker.planOrder());
            if (reply != null && !reply.isBlank()) return reply.strip();
        }
        return "Done " + done + " of " + total + " parts:\n" + digest.strip();
    }

    /** trim a sub-result for the digest so a long output doesn't blow up the synthesis prompt. */
    private static String clip(String s, int n) {
        String t = s == null ? "" : s.strip();
        return t.length() > n ? t.substring(0, n) + "\n… [TRUNCATED]" : t;
    }

    /**
     * The agentic loop - the same act/observe/decide cycle a real agent turn runs.
     *   Phase 1: run the seed plan (Vyom's first-guess steps), recording every result into the trace.
     *   Phase 2: keep asking the planner "given what happened, the next step - or DONE?" and run it,
     *            until the goal is done, the budget is spent, or it would just repeat itself.
     * Safety: every step (seed or self-proposed) goes through runStep -> the Gate, so no WRITE/DANGEROUS
     * action ever runs without approval; the StepBudget caps the whole loop. Returns false on a hard stop.
     */
    private boolean runAgentic(String goal, java.util.List<Step> plan, RunContext ctx, Journal journal,
                               boolean allowLoop) {
        // Announce the decomposed plan as a checklist (subtask tracking) for multi-step goals.
        if (plan.size() >= 2) {
            StringBuilder sb = new StringBuilder("Plan: ");
            for (int i = 0; i < plan.size(); i++)
                sb.append(i + 1).append(") ").append(taskLabel(plan.get(i).tool())).append(i < plan.size() - 1 ? "   " : "");
            status(sb.toString());
        }

        // Phase 1 - the seed plan. A maximal run of INDEPENDENT read-only steps executes in PARALLEL (U5); every
        // other step (writes, side-effects, ${n}-dependent, or a lone read) stays sequential + gated as before.
        // Self-debugging: a failed NON-CRITICAL step no longer aborts the whole plan - it's recorded and the run
        // routes AROUND it, skipping only the later steps that actually depend on its output (so a bad write can
        // never run on a literal "${n}"), so 4-of-5 still gets done. A user DECLINE or a STOP still stops the run.
        // DAG-scheduled (Yukti): independent read-only steps run in parallel WAVES - even across a dependent step,
        // which the old consecutive-only grouping couldn't. Indices are POSITION-based (i+1); for an in-order plan
        // that equals the old execution-order index, so ${n} resolution is unchanged and only independent reads
        // batch more. Writes/side-effects are hard barriers, kept in order; a dependent read waits only for its data.
        java.util.Set<Integer> failed = new java.util.HashSet<>();
        for (java.util.List<Integer> wave : Yukti.waves(plan, VyomEngine::isParallelizable, VyomEngine::isBarrier)) {
            if (SpeakStream.cancelled()) return false;
            if (ctx.budget().exhausted()) { status("stopped: " + ctx.budget().reason()); return false; }

            // split the wave: a parallel group (eligible, no-${n}) races; everything else runs sequentially
            java.util.List<Integer> par = new java.util.ArrayList<>(), seq = new java.util.ArrayList<>();
            for (int pi : wave) (isParallelizable(plan.get(pi)) ? par : seq).add(pi);

            if (par.size() >= 2) {
                java.util.List<Step> group = new java.util.ArrayList<>();
                int[] idx = new int[par.size()];
                for (int k = 0; k < par.size(); k++) {
                    int pi = par.get(k); group.add(plan.get(pi)); idx[k] = pi + 1; announce(plan.get(pi).tool());
                }
                status("running " + group.size() + " independent read-only steps in parallel");
                long tSteps = TurnLap.mark();
                WorkflowEngine.StepStatus s = engine.runParallelGroup(group, ctx, journal, idx);
                TurnLap.add("steps", tSteps);
                for (int k = 0; k < par.size(); k++) {
                    boolean ok = ctx.results().containsKey(idx[k]);
                    announceEnd(group.get(k).tool(), ok ? WorkflowEngine.StepStatus.OK : WorkflowEngine.StepStatus.FAILED);
                    if (!ok) failed.add(idx[k]);   // route around: keep the successes
                }
                if (s == WorkflowEngine.StepStatus.STOPPED || s == WorkflowEngine.StepStatus.BUDGET) return false;
            } else {
                seq.addAll(par);   // a lone eligible step just runs sequentially like any single step
            }

            java.util.Collections.sort(seq);   // dependent reads / writes / a lone read, in plan order
            for (int pi : seq) {
                if (SpeakStream.cancelled()) return false;
                if (ctx.budget().exhausted()) { status("stopped: " + ctx.budget().reason()); return false; }
                Step step = plan.get(pi);
                int n = pi + 1;
                // skip a step whose input came from a step that already failed - running it with a literal
                // "${x}" would corrupt it (a bad write especially); its own output is then failed for downstream.
                if (dependsOnFailed(step, failed)) {
                    status("skipping " + taskLabel(step.tool()) + " — an earlier step it needed didn't finish");
                    journal.record(n, step.tool(), "SKIPPED", null);
                    ctx.record(step.tool(), step.args(), false, "skipped: an earlier step it needed failed");
                    failed.add(n);
                    continue;
                }
                announce(step.tool());               // live, in-voice progress on the HUD + transcript
                long tSteps = TurnLap.mark();
                WorkflowEngine.StepStatus s = engine.runStep(step, ctx, journal, n);
                TurnLap.add("steps", tSteps);
                announceEnd(step.tool(), s);
                if (s == WorkflowEngine.StepStatus.STOPPED || s == WorkflowEngine.StepStatus.BUDGET) return false;
                if (s == WorkflowEngine.StepStatus.DECLINED) return false;   // the user said no - respect it
                if (s == WorkflowEngine.StepStatus.FAILED) failed.add(n);    // route around, keep going
            }
        }
        if (!allowLoop) return true;
        if (plan.isEmpty()) return true;
        // B3 SEE → ACT honesty gate: a plan that LED with a screen read never acts on a screen it didn't actually see
        // (no grant / blank capture / every eye down) - stop here with an honest reply instead of deciding a "fix".
        String noSight = VisionChain.actGate(plan, ctx.trace());
        if (noSight != null) {
            status("couldn't make out the screen — not acting on a guess");
            chainStop = noSight;
            return true;
        }
        String lastTool = plan.get(plan.size() - 1).tool();
        // Seed already did the job — don't "decide the next step" into a web search
        // (that dumped Wikipedia tables into the transcript after opening a page).
        if (lastTool.equals("ask") || lastTool.equals("web.open") || lastTool.equals("photo.show")
                || lastTool.equals("video.show") || lastTool.equals("youtube.play")
                || lastTool.equals("console.run") || lastTool.equals("link.check"))
            return true;

        // Phase 2 - observe results and take follow-up steps, exactly like an agent turn. A failed follow-up no
        // longer aborts: the planner SEES the failure in the trace and can adapt (route around it), capped by the
        // step budget and a small consecutive-failure guard so it can never thrash. A decline or stop still stops.
        int consecutiveFail = 0;
        while (!ctx.budget().exhausted()) {
            if (SpeakStream.cancelled()) return false;
            status("deciding the next step…");
            long tReplan = TurnLap.mark();
            Step next = planner.nextAction(goal, ctx);
            TurnLap.add("replan", tReplan);
            if (next == null) break;                 // model judged the goal fully achieved (DONE)
            if (isRepeat(next, ctx)) break;          // no-progress guard: don't rerun the same step
            announce(next.tool());
            int n = ctx.nextIndex();
            long tSteps = TurnLap.mark();
            WorkflowEngine.StepStatus s = engine.runStep(next, ctx, journal, n);
            TurnLap.add("steps", tSteps);
            announceEnd(next.tool(), s);
            if (s == WorkflowEngine.StepStatus.STOPPED || s == WorkflowEngine.StepStatus.BUDGET) return false;
            if (s == WorkflowEngine.StepStatus.DECLINED) return false;
            if (s == WorkflowEngine.StepStatus.FAILED) { if (++consecutiveFail >= 2) break; }   // stop adapting after repeated failures
            else consecutiveFail = 0;
        }
        if (ctx.budget().exhausted()) status("stopped: " + ctx.budget().reason());
        return true;
    }

    /** true if this step's args reference (via ${n}) the output of a step that already failed or was skipped -
     *  so running it now would feed it a literal "${n}" instead of real data. Pure + static (unit-testable). */
    static boolean dependsOnFailed(Step step, java.util.Set<Integer> failed) {
        if (step == null || failed == null || failed.isEmpty()) return false;
        for (Object v : step.args().values()) {
            if (v == null) continue;
            String s = v.toString();
            for (Integer f : failed) if (s.contains("${" + f + "}")) return true;
        }
        return false;
    }

    /** an honest "did part of it" line from the trace: what got done and what didn't, and an offer to retry. */
    private String partialNote(RunContext ctx) {
        java.util.LinkedHashSet<String> ok = new java.util.LinkedHashSet<>(), bad = new java.util.LinkedHashSet<>();
        for (RunContext.Executed e : ctx.trace()) (e.ok() ? ok : bad).add(taskLabel(e.tool()));
        StringBuilder sb = new StringBuilder("I got part of this done");
        if (!ok.isEmpty())  sb.append(" — ").append(String.join(", ", ok));
        if (!bad.isEmpty()) sb.append("; but I couldn't ").append(String.join(", ", bad));
        sb.append(". Want me to retry the part that didn't work?");
        return sb.toString();
    }

    /** Tools that are stateless AND read-only - safe to run concurrently (U5). NB: `ask` is excluded on purpose
     *  (it writes the shared Chetana workspace), as is anything that opens/writes/executes. */
    private static final java.util.Set<String> PARALLEL_SAFE = java.util.Set.of(
        "fs.read", "fs.find", "fs.list", "fs.grep", "web.search", "web.fetch",
        "image.look", "clock.now", "code", "journal");   // all SAFE + stateless reads (verified no side effects)

    /** true when a step can run in parallel with its neighbours: a stateless read-only tool AND no ${n} data
     *  dependency on an earlier step. Pure + static so the grouping is unit-testable. */
    static boolean isParallelizable(Step s) {
        if (s == null || !PARALLEL_SAFE.contains(s.tool())) return false;
        for (Object v : s.args().values())
            if (v != null && v.toString().contains("${")) return false;   // depends on an earlier result -> sequential
        return true;
    }

    /** true when a step is NOT a stateless read - a hard scheduling barrier (a write / side-effect / ask keeps its
     *  order, and a read after it must run later). A dependent READ (a PARALLEL_SAFE tool with ${n}) is NOT a
     *  barrier - it only waits for its data. Pure + static, for {@link Yukti}. */
    static boolean isBarrier(Step s) { return s == null || !PARALLEL_SAFE.contains(s.tool()); }

    /** JARVIS error-driven learning: record a compact lesson from a failed attempt (deterministic, no LLM). */
    private void recordLesson(String goal, RunContext ctx, String err) {
        String tool = "";
        if (!ctx.trace().isEmpty()) {
            RunContext.Executed last = ctx.trace().get(ctx.trace().size() - 1);
            if (!last.ok()) tool = last.tool();
        }
        String g = goal == null ? "" : goal.strip().replaceAll("\\s+", " ");
        if (g.length() > 70) g = g.substring(0, 70) + "…";
        String e = err == null ? "" : err.replaceAll("\\s+", " ");
        if (e.length() > 90) e = e.substring(0, 90) + "…";
        core.lessons.record("'" + g + "'" + (tool.isEmpty() ? "" : " via " + tool) + " failed: " + e);
    }

    /** short checklist label for a tool - used when announcing a multi-step plan (subtask tracking). */
    private String taskLabel(String tool) {
        switch (tool) {
            case "fs.find":       return "find file";
            case "fs.read":       return "read it";
            case "fs.write":      return "write file";
            case "fs.edit":       return "edit file";
            case "fs.list":       return "list folder";
            case "fs.move":       return "move it";
            case "fs.delete":     return "remove it";
            case "web.search":    return "search web";
            case "web.fetch":     return "read page";
            case "web.open":      return "open browser";
            case "screen.read":   return "read screen";
            case "image.look":    return "view image";
            case "image.generate":return "make image";
            case "shell.run":     return "run command";
            case "console.run":   return "run console";
            case "app.open":      return "open app";
            case "app.close":     return "close app";
            case "youtube.play":  return "youtube";
            case "photo.show":    return "show photo";
            case "video.show":    return "play video";
            case "link.check":    return "check link";
            case "clock.now":     return "check time";
            case "disk.free":     return "check disk";
            case "agent.run":     return "delegate";
            case "ask":           return "answer";
            default:              return tool;
        }
    }

    /** friendly, present-tense narration of a step for the HUD/voice - the loop's live commentary. */
    private String narrate(String tool) {
        switch (tool) {
            case "fs.find":       return "Looking for that…";
            case "fs.read":       return "Reading it…";
            case "fs.write":      return "Writing the file…";
            case "fs.edit":       return "Editing the file…";
            case "fs.list":       return "Listing the folder…";
            case "fs.move":       return "Moving it…";
            case "fs.delete":     return "Removing it…";
            case "web.search":    return "Searching the web…";
            case "web.fetch":     return "Reading the page…";
            case "web.open":      return "Opening the browser…";
            case "screen.read":   return "Looking at your screen…";
            case "image.look":    return "Looking at the image…";
            case "image.generate":return "Creating the image…";
            case "shell.run":     return "Running a command…";
            case "console.run":   return "Running it in a console…";
            case "app.open":      return "Opening the app…";
            case "app.close":     return "Closing the app…";
            case "youtube.play":  return "Finding it on YouTube…";
            case "photo.show":    return "Opening the photo…";
            case "video.show":    return "Playing the video…";
            case "link.check":    return "Checking the link…";
            case "clock.now":     return "Checking the time…";
            case "disk.free":     return "Checking disk space…";
            case "agent.run":     return "Handing off a sub-task…";
            case "ask":           return "Putting it together…";
            default:              return "Working…";
        }
    }

    /** no-progress guard: true if the proposed step exactly repeats ANY step already run this task (same tool +
     *  same args). Scanning the whole trace - not just the last step - stops the loop re-running something it did
     *  three steps ago (an exact duplicate yields no new information by definition; a genuine retry after a fix
     *  goes through recoverStep, which forbids a no-op retry, not through here). */
    private boolean isRepeat(Step next, RunContext ctx) {
        String nt = next.tool(), na = String.valueOf(next.args());
        for (RunContext.Executed e : ctx.trace())
            if (nt.equals(e.tool()) && na.equals(String.valueOf(e.args()))) return true;
        return false;
    }

    /** JARVIS self-check: a task failed - produce a short honest, in-voice line (what broke + next step). */

    /** 
     * Agentic Synthesis: when a plan finishes successfully but the final output is raw machine data 
     * (like a JSON web search or a raw file dump), we don't want to just vomit that onto the screen.
     * We synthesize a clean, conversational answer using the execution trace.
     */
    /** The HUD (VyomUI) acts on these marker tokens: open a web window, play a video/YouTube, show an image,
     *  run a console, or show a link report. They must survive to the UI verbatim — never be summarized away. */
    private static final java.util.regex.Pattern UI_MARKER = java.util.regex.Pattern.compile(
            "VYOM_(WEB|YT_PLAY|YT_BROWSER|YT_PICK|VIEW|PLAY|CONSOLE|LINKREPORT)\\b");
    private static boolean containsUiMarker(String s){ return s != null && UI_MARKER.matcher(s).find(); }

    /** synthesizeAnswer, timed as the A0 `synth` stage. */
    private String synthAnswerTimed(String goal, RunContext ctx, String rawLastOutput) {
        long tSyn = TurnLap.mark();
        try { return synthesizeAnswer(goal, ctx, rawLastOutput); }
        finally { TurnLap.add("synth", tSyn); }
    }

    /** Raw MACHINE output that must never reach the user verbatim, however short: an HTTP plugin's status line
     *  ("HTTP 200\n{...}") or a bare JSON object/array. A 134-char "tell me a joke" plugin reply used to slip under
     *  the 200-char synthesis threshold and show up as "HTTP 200" + raw JSON instead of a joke. */
    static boolean looksMachineOutput(String s) {
        if (s == null) return false;
        String t = s.strip();
        if (t.isEmpty()) return false;
        if (t.matches("(?s)^HTTP \\d{3}\\b.*")) return true;
        return (t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]"));
    }

    /** Offline fallback when no cloud can rewrite machine output: at least drop a successful HTTP status line, so
     *  the user sees the payload, not "HTTP 200". Anything else is returned unchanged. */
    static String tidyMachineOutput(String s) {
        if (s == null) return "";
        String t = s.strip();
        if (t.matches("(?s)^HTTP 2\\d{2}\\b[^\\n]*\\n.+")) return t.substring(t.indexOf('\n') + 1).strip();
        return s;
    }

    /** Should the final reply be rewritten into prose? Long raw output always was; now short MACHINE output is too.
     *  Explicit chat tools (ask / echo.say / notify.send) are already prose and are never rewritten. */
    static boolean shouldSynthesize(String raw, String lastTool) { return shouldSynthesize(raw, lastTool, false); }

    /** {@code declaredData}: the last tool declared its output machine content (ToolResult#data) — the authoritative
     *  signal; the text heuristic (looksMachineOutput) is only the fallback for tools that don't declare. */
    static boolean shouldSynthesize(String raw, String lastTool, boolean declaredData) {
        if (raw == null || raw.isBlank()) return false;
        if ("ask".equals(lastTool) || "echo.say".equals(lastTool) || "notify.send".equals(lastTool)) return false;
        return declaredData || raw.length() >= 200 || looksMachineOutput(raw);
    }

    private String synthesizeAnswer(String goal, RunContext ctx, String rawLastOutput) {
        if (ctx.trace().isEmpty()) return rawLastOutput;
        RunContext.Executed last = ctx.trace().get(ctx.trace().size() - 1);
        String lastTool = last.tool();
        if (!shouldSynthesize(rawLastOutput, lastTool, last.data())) return rawLastOutput;
        if (!core.router.online() || core.router.clouds().isEmpty()) return tidyMachineOutput(rawLastOutput);

        String prompt = Personality.CORE + "\n\n"
                + "You are summarizing the successful completion of a goal for Yash. The raw tool output below "
                + "contains the answer to his request, but it's raw data (JSON, markdown, or huge text).\n"
                + "Read it, extract the exact answer to his goal, and reply in 1-3 crisp sentences. "
                + "Be direct. No fluff, no 'Here is the answer', just tell him what he asked for.\n\n"
                + "His goal: " + goal + "\n"
                + "Trace context:\n" + clip(ctx.renderTrace(), 4000) + "\n";
        String reply = core.router.askCloudsRace(prompt, CloudPicker.planOrder());
        if (reply == null || reply.isBlank()) {
            // Fail loud: the cloud synthesis didn't come back, so the user is about to see RAW tool output
            // (JSON / a table dump) instead of a clean answer. Say why - don't let output quality drop silently.
            Fault.note("synthesis", "cloud synthesis unavailable — showing the raw tool output");
            status("couldn't distill that into a clean answer (cloud didn't respond) — showing the raw result");
            return tidyMachineOutput(rawLastOutput);
        }
        return reply.strip();
    }
    private String reflectOnFailure(String goal, java.util.List<Step> plan, String error) {
        if (!core.router.online() || core.router.clouds().isEmpty()) return null;
        StringBuilder attempted = new StringBuilder();
        for (Step s : plan) attempted.append(s.tool()).append(' ');
        String prompt = Personality.CORE + "\n\n"
                + "A task you attempted for him did NOT fully succeed. In ONE or two short sentences, be honest "
                + "and useful: say plainly what went wrong in human terms (not raw error text or jargon), then "
                + "offer the most sensible next step or ask for the single thing you need. No apology-marathon.\n\n"
                + "His request: " + goal + "\n"
                + "Tools attempted: " + attempted.toString().trim() + "\n"
                + "The failure: " + error + "\n";
        String reply = core.router.askCloudsRace(prompt, CloudPicker.planOrder());
        if (reply == null || reply.isBlank()) {
            // the honest-failure explanation itself failed to come back; the caller falls back to the raw
            // error text. Record it so a doubly-degraded reply isn't a total mystery.
            Fault.note("reflect", "couldn't put the failure in plain words — the cloud didn't respond");
            return null;
        }
        return reply.strip();
    }

    /**
     * Iccha (will): form the one grounded, ask-first offer for what to do next - the continuation of the last
     * successful step, or the thing Yash reliably does (a detected habit). Deterministic; never acts, only
     * offers. All the phrasing/grounding lives in {@link Iccha}; the engine just supplies the live signals.
     */
    private String icchaOffer(RunContext ctx, String lastOutput, String goal) {
        if (lastOutput == null || ctx.trace().isEmpty()) return null;
        RunContext.Executed last = ctx.trace().get(ctx.trace().size() - 1);
        String lastTool = last.ok() ? last.tool() : null;
        return Iccha.offer(lastTool, lastOutput, core.habits.detect(3, 2), last.ok(), goal);
    }

    /** JARVIS memory: if the user STATED a durable preference/fact about themselves, remember it (async). */
    private void maybeLearn(String goal) {
        if (goal == null || goal.length() < 6) return;
        if (!core.router.online() || core.router.clouds().isEmpty()) return;
        // cheap gate: only spend a call when the message plausibly states something about HIM (first-person
        // signal). Skips the common commands/questions ("open notes", "what's the weather") for free.
        String lg = goal.toLowerCase();
        boolean firstPerson = lg.matches(".*\\b(i|i'm|im|my|me|mine|myself|call me)\\b.*")
                || lg.startsWith("remember") || lg.contains("i use") || lg.contains("i prefer") || lg.contains("i like");
        if (!firstPerson) return;
        final String g = goal;
        Thread t = new Thread(() -> {
            try {
                String prompt = "Decide if the user's message STATES a durable fact or preference about "
                        + "themselves or their setup worth remembering long-term (e.g. 'I use zsh', 'call me Yash', "
                        + "'I prefer Safari', 'my main project is X', 'my phone is a Pixel'). Only things they stated "
                        + "about themselves - NOT one-off tasks, NOT questions, NOT commands, and NEVER sensitive data "
                        + "(no passwords, cards, IDs, locations). If yes, output it as ONE short third-person line "
                        + "('User prefers Safari'). If there is nothing durable, output only NONE.\n\n"
                        + "Message: " + g + "\n";
                String reply = core.router.askCloudsRace(prompt, java.util.List.of("mistral-small", "gemini"));
                if (reply == null) return;
                String fact = reply.strip();
                if (fact.isEmpty() || fact.equalsIgnoreCase("NONE") || fact.length() > 140) return;
                if (fact.toLowerCase().startsWith("none")) return;
                for (String f : memory.all())   // dedup against what's already known
                    if (f.equalsIgnoreCase(fact) || f.toLowerCase().contains(fact.toLowerCase())) return;
                memory.remember(fact);
                status("noted: " + fact);
            } catch (Exception e) { Fault.note("learn", e); }   // background learning failed — record, don't vanish
        }, "vyom-learn");
        t.setDaemon(true);
        t.start();
    }
}
