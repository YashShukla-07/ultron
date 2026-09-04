import java.util.Scanner;
import java.util.function.Consumer;

/**
 * VyomCore - the shared engine wiring for both front ends (Main's terminal REPL
 * and VyomEngine's GUI). The backends, tools, router, planner, conversation,
 * memory, plan cache, and workflow engine are all defined here ONCE, so adding a
 * tool or backend is a single edit instead of two that can silently drift.
 *
 * Callers construct one VyomCore and read the objects they need off it. Fields
 * the front ends actually use are public; the glue-only ones (FileAccess, the
 * AiRouter) stay local to the constructor since only the tools/planner touch them.
 */
public class VyomCore {

    public final Memory memory;
    public final Lessons lessons;   // error-driven learning: failures Vyom should avoid repeating
    public final Playbook playbook; // success-driven learning: approaches that worked, reused on similar goals
    public final Habits habits;     // temporal learning: recurring goals -> habits folded into memory
    public final Registry registry;
    public final WorkflowEngine engine;
    public final Conversation conversation;
    public final AiPlanner planner;
    public final PlanCache planCache;
    public final Backends backends;
    public final AiRouter router;
    public final Prahari prahari;   // background health watchdog; advises the router
    public final Netra netra;       // vision agent; owns the vision model pool + fallback + status
    public final Manthan manthan;   // background self-consolidation: churns long-term memory while idle
    public final Council council;   // multi-model deliberation chamber for hard questions
    public final Gate gate;

    /**
     * @param in           shared Scanner used by the approval Gate
     * @param pluginNotice called once per loaded plugin; callers route it to
     *                     stdout (terminal) or the HUD (GUI) as they see fit
     */
    public VyomCore(Scanner in, Consumer<String> pluginNotice) {
        FileAccess access = new FileAccess();       // internal: only tools use it
        memory   = new Memory();
        lessons  = new Lessons();
        playbook = new Playbook();
        habits   = new Habits();
        backends = new Backends();
        backends.add(new LocalBackend());
        backends.add(new DockerBackend("docker"));
        backends.add(new KaliBackend());
        backends.add(new PhoneBackend());

        // router built first so tools that answer with an LLM (AskTool) can use the
        // fast cloud race instead of only local ollama
        // only models that actually work: Groq's IDs are stale and OpenRouter dropped free access,
        // so the pool is Mistral (fast + reliable) + Gemini.
        router = new AiRouter()
                // Frontier driver (only active if ANTHROPIC_API_KEY is set - else skipped, zero change):
                // makes Claude the brain of the planning/agentic loop so Vyom reasons at frontier level.
                .addCloud(CloudModel.claudeOpus())
                .addCloud(CloudModel.claudeSonnet())
                .addCloud(CloudModel.mistralSmall())
                .addCloud(CloudModel.mistral())
                .addCloud(CloudModel.gemini())
                .addCloud(CloudModel.geminiPro())
                // Groq (GROQ_API_KEY): sub-second inference - the fastest strong cloud, ideal race + planner.
                // gpt-oss-120b (flagship), gpt-oss-20b (faster), qwen3.8-27b (clean general).
                .addCloud(CloudModel.groq())
                .addCloud(CloudModel.groqInstant())
                .addCloud(CloudModel.groqGemma())
                // OpenRouter (OPENROUTER_API_KEY): free frontier/reasoning models for depth.
                // nemotron super/ultra + minimax (reliable); gemma/glm kept as deeper fallbacks (shared pool).
                .addCloud(CloudModel.orDeepseek())
                .addCloud(CloudModel.orQwen())
                .addCloud(CloudModel.openrouterSuper())
                .addCloud(CloudModel.openrouterUltra())
                .addCloud(CloudModel.openrouterGemma());

        // Prahari: background health watchdog. Advises the router only; safe defaults until its
        // first check, and the answer path (incl. local/14B) works even if it never runs.
        prahari = new Prahari(router);
        router.setHealth(prahari);
        prahari.start();

        // Council: multi-model deliberation over the router (proposer -> critic -> chair). Built here so the
        // AskTool can convene it for hard questions and Manthan can fold its resolved debates into the Playbook.
        council = new Council(router);

        conversation = new Conversation();   // rolling short-term memory (last 20 turns)

        registry = new Registry();
        registry.register(new ClockTool());
        registry.register(new WriteTool(access));
        registry.register(new EditTool(access));   // surgical file edit (patch part of a file, not overwrite)
        registry.register(new ReadTool(access));
        registry.register(new ListTool(access));
        registry.register(new ShellTool(backends));
        registry.register(new AskTool(router, conversation, council));   // answers understand the flow; hard ones go to the council
        registry.register(new FindTool(access));
        registry.register(new PhotoShowTool(access));   // preview an existing photo in the HUD frame (stage 1)
        registry.register(new VideoShowTool(access));    // play an existing local video in the HUD frame (stage 2)
        registry.register(new YouTubeTool());            // play/search YouTube in the HUD frame (stage 3)
        registry.register(new ConsoleRunTool());         // run a shell command in a live in-HUD console
        registry.register(new LinkCheckTool());          // phishing/scam link check -> visual report frame
        registry.register(new WebOpenTool());            // open a URL in the Chromium subsystem (modern engine)
        registry.register(new OpenAppTool(backends));
        registry.register(new CloseAppTool(backends));
        registry.register(new WebSearchTool());
        registry.register(new MoveTool(access));
        registry.register(new DeleteTool(access));
        registry.register(new WebFetchTool());
        registry.register(new ImageTool());
        VisionTool vision = new VisionTool(access);
        netra = new Netra(vision, prahari);   // Netra owns vision; VisionTool is its executor
        vision.setNetra(netra);
        registry.register(vision);            // still registered as image.look (planner/Gate unchanged)
        registry.register(new ScreenReadTool(vision, backends));   // capture screen -> reuse the vision pipeline

        for (PluginTool p : PluginLoader.load(backends)) {
            registry.register(p);
            if (pluginNotice != null) pluginNotice.accept(p.name());
        }

        gate = new Gate(in);
        engine = new WorkflowEngine(registry, gate);

        planner   = new AiPlanner(registry, memory, lessons, playbook, router, conversation);
        planCache = new PlanCache();

        // Manthan: background self-consolidation. It churns long-term memory (merge/prune/de-dupe) while
        // the user is idle. Safe when offline (no-op) and never blocks a turn; started here like Prahari.
        manthan = new Manthan(memory, habits, router, playbook, council);
        manthan.start();

        // Sub-agent delegation - registered last because it needs the planner (which is built above).
        registry.register(new DelegateTool(planner, registry, gate));
    }
}
