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
    public final Bodh bodh;   // multi-model deliberation chamber for hard questions
    public final Knowledge knowledge; // growing per-field world-knowledge base (JARVIS "knows a lot")
    public final Gyan gyan;         // background web knowledge-gatherer that fills Knowledge while idle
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
        knowledge = new Knowledge();   // world-knowledge base Gyan fills and the answer path reads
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
                .addCloud(CloudModel.openrouterGemma())
                // Extra FREE models found live (Sept 2026) - reuse the same Groq/OpenRouter keys, so they
                // light up automatically for whichever keys are set and deepen the bodh + fallback bench.
                .addCloud(CloudModel.groqQwen36())
                .addCloud(CloudModel.orLightning())
                .addCloud(CloudModel.orMinimax27())
                .addCloud(CloudModel.orGemmaFlash())
                .addCloud(CloudModel.orNorthCode())
                .addCloud(CloudModel.orInkling())
                .addCloud(CloudModel.orLing())
                .addCloud(CloudModel.orAuto())
                .addCloud(CloudModel.orLfm())
                // ===== Broad FREE roster (verified live Sept 2026) - ALL on the same four keys, no new
                // signups. Each lights up only if its provider key is set; a wrong/absent id is benched by
                // Prahari's probe, so the roster degrades gracefully to whatever keys you actually have. =====
                // Google (GEMINI_API_KEY): the free Gemini/Gemma family - flash tiers + a real pro reasoner.
                .addCloud(CloudModel.geminiOf("gemini-3.8", "gemini-3.8-flash"))
                .addCloud(CloudModel.geminiOf("gemini-3.7", "gemini-3.7-flash"))
                .addCloud(CloudModel.geminiOf("gemini-3.5", "gemini-3.5-flash"))
                .addCloud(CloudModel.geminiOf("gemini-3.5-lite", "gemini-3.5-flash-lite"))
                .addCloud(CloudModel.geminiOf("gemini-3.1-lite", "gemini-3.1-flash-lite"))
                .addCloud(CloudModel.geminiOf("gemini-3-flash", "gemini-3-flash-preview"))
                .addCloud(CloudModel.geminiOf("gemini-2.5", "gemini-2.5-flash"))
                .addCloud(CloudModel.geminiOf("gemini-2.5-lite", "gemini-2.5-flash-lite"))
                .addCloud(CloudModel.geminiOf("gemini-2.5-pro", "gemini-2.5-pro"))
                .addCloud(CloudModel.geminiOf("gemini-3.1-pro", "gemini-3.1-pro-preview"))
                .addCloud(CloudModel.geminiOf("gemini-flash", "gemini-flash-latest"))
                .addCloud(CloudModel.geminiOf("gemma4", "gemma-4-31b-it"))
                .addCloud(CloudModel.geminiOf("gemma4-flash", "gemma-4-26b-a4b-it"))
                // Mistral (MISTRAL_API_KEY): medium, magistral (reasoning), ministral tiers, codestral (code).
                .addCloud(CloudModel.mistralOf("mistral-medium", "mistral-medium-latest"))
                .addCloud(CloudModel.mistralOf("mistral-medium-3.5", "mistral-medium-3.5"))
                .addCloud(CloudModel.mistralOf("magistral", "magistral-medium-latest"))
                .addCloud(CloudModel.mistralOf("magistral-small", "magistral-small-latest"))
                .addCloud(CloudModel.mistralOf("ministral-14b", "ministral-14b-latest"))
                .addCloud(CloudModel.mistralOf("ministral-8b", "ministral-8b-latest"))
                .addCloud(CloudModel.mistralOf("ministral-3b", "ministral-3b-latest"))
                .addCloud(CloudModel.mistralOf("codestral", "codestral-latest"))
                // Groq (GROQ_API_KEY): the agentic Compound systems (built-in tools) + Allam (Arabic expert).
                .addCloud(CloudModel.groqOf("groq-compound", "groq/compound"))
                .addCloud(CloudModel.groqOf("groq-compound-mini", "groq/compound-mini"))
                .addCloud(CloudModel.groqOf("groq-allam", "allam-2-7b"))
                // OpenRouter (OPENROUTER_API_KEY): remaining strong :free models.
                .addCloud(CloudModel.orOf("or-inkling-small", "thinkingmachines/inkling-small:free"))
                .addCloud(CloudModel.orOf("or-laguna", "poolside/laguna-s-2.1:free"))
                .addCloud(CloudModel.orOf("or-nemotron-nano", "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free"))
                // ===== NVIDIA NIM (NVIDIA_API_KEY): forever-free, OpenAI-compatible. PRUNED to the models
                // that actually answer on this free account - 47 of the 58 catalog entries return 404
                // (listed but not served free) or time out, so only these verified-working ones are wired. =====
                .addCloud(CloudModel.nvidiaOf("nv-gemma-4-31b-nim", "google/gemma-4-31b-it"))
                .addCloud(CloudModel.nvidiaOf("nv-llama-3.2-11b-vision", "meta/llama-3.2-11b-vision-instruct"))
                .addCloud(CloudModel.nvidiaOf("nv-muse-glimmer-30b", "meta/muse-glimmer-30b"))
                .addCloud(CloudModel.nvidiaOf("nv-minimax-m3-nim", "minimaxai/minimax-m3"))
                .addCloud(CloudModel.nvidiaOf("nv-mistral-nemotron", "mistralai/mistral-nemotron"))
                .addCloud(CloudModel.nvidiaOf("nv-nemotron-super-120b", "nvidia/nemotron-3-super-120b-a12b"))
                .addCloud(CloudModel.nvidiaOf("nv-nemotron-ultra-550b", "nvidia/nemotron-3-ultra-550b-a55b"))
                .addCloud(CloudModel.nvidiaOf("nv-nemotron-lightning-30b", "nvidia/nemotron-3.5-lightning-30b-a3b"))
                .addCloud(CloudModel.nvidiaOf("nv-gpt-oss-20b", "openai/gpt-oss-20b"))
                .addCloud(CloudModel.nvidiaOf("nv-nemotron-nano-omni-30b", "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning"))
                .addCloud(CloudModel.nvidiaOf("nv-laguna-xs-2.1", "poolside/laguna-xs-2.1"))
                // ===== HuggingFace Inference router (HF_API_KEY): PROBED to the free-servable set (many
                // catalog models 402 payment-required). Adds top OPEN experts: DeepSeek-R1 (reasoning/
                // science), Qwen-Coder 32B/480B + Kimi-Code (code), Lunaris (creative), GLM-5.3/Kimi-K3. =====
                .addCloud(CloudModel.hfOf("hf-glm53", "zai-org/GLM-5.3"))
                .addCloud(CloudModel.hfOf("hf-deepseek-r1", "deepseek-ai/DeepSeek-R1"))
                .addCloud(CloudModel.hfOf("hf-deepseek-v4-pro", "deepseek-ai/DeepSeek-V4-Pro"))
                .addCloud(CloudModel.hfOf("hf-kimi-k3", "moonshotai/Kimi-K3"))
                .addCloud(CloudModel.hfOf("hf-qwen-max", "Qwen/Qwen3.8-2.4T-A95B"))
                .addCloud(CloudModel.hfOf("hf-llama4", "meta-llama/Llama-4-Maverick-17B-128E-Instruct-FP8"))
                .addCloud(CloudModel.hfOf("hf-phi4", "microsoft/phi-4"))
                .addCloud(CloudModel.hfOf("hf-qwen-coder", "Qwen/Qwen2.5-Coder-32B-Instruct"))
                .addCloud(CloudModel.hfOf("hf-qwen3-coder", "Qwen/Qwen3-Coder-480B-A35B-Instruct"))
                .addCloud(CloudModel.hfOf("hf-kimi-code", "moonshotai/Kimi-K2.7-Code"))
                .addCloud(CloudModel.hfOf("hf-lunaris", "Sao10K/L3-8B-Lunaris-v1"))
                // ===== Cloudflare Workers AI (CF_API_KEY + CF_ACCOUNT_ID): free 10k neurons/day. QwQ (math),
                // R1-distill (reasoning), Qwen-Coder (code), Nemotron/Llama-4/Mistral-Small (general). =====
                .addCloud(CloudModel.cfOf("cf-qwq", "@cf/qwen/qwq-32b"))
                .addCloud(CloudModel.cfOf("cf-r1-distill", "@cf/deepseek-ai/deepseek-r1-distill-qwen-32b"))
                .addCloud(CloudModel.cfOf("cf-qwen-coder", "@cf/qwen/qwen2.5-coder-32b-instruct"))
                .addCloud(CloudModel.cfOf("cf-nemotron", "@cf/nvidia/nemotron-3-120b-a12b"))
                .addCloud(CloudModel.cfOf("cf-llama4-scout", "@cf/meta/llama-4-scout-17b-16e-instruct"))
                .addCloud(CloudModel.cfOf("cf-mistral-small", "@cf/mistralai/mistral-small-3.1-24b-instruct"));

        // Prahari: background health watchdog. Advises the router only; safe defaults until its
        // first check, and the answer path (incl. local/14B) works even if it never runs.
        prahari = new Prahari(router);
        router.setHealth(prahari);
        prahari.start();

        conversation = new Conversation();   // rolling short-term memory (last 20 turns)

        registry = new Registry();

        // Bodh: multi-model deliberation over the router (proposer -> critic -> chair). Built after the
        // registry so it has a direct line to web.search (the internet) and to Gyan's Knowledge - it grounds
        // every debate in what Vyom knows + fresh web facts, and files its answers back for Manthan to refine.
        bodh = new Bodh(router, knowledge, registry);
        registry.register(new ClockTool());
        registry.register(new WriteTool(access));
        registry.register(new EditTool(access));   // surgical file edit (patch part of a file, not overwrite)
        registry.register(new ReadTool(access));
        registry.register(new ListTool(access));
        registry.register(new ShellTool(backends));
        registry.register(new AskTool(router, conversation, bodh, knowledge));   // answers understand the flow; hard ones go to the bodh; all draw on gathered knowledge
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
        manthan = new Manthan(memory, habits, router, playbook, bodh, knowledge);
        manthan.start();

        // Gyan: background web knowledge-gatherer. While idle + online it researches topics (what the user
        // asks about, plus broad seeds), distils the results into durable facts, and files them into the
        // per-field Knowledge base the answer path reads back. Safe when offline (no-op); never blocks a turn.
        gyan = new Gyan(registry, router, knowledge);
        gyan.start();

        // Sub-agent delegation - registered last because it needs the planner (which is built above).
        registry.register(new DelegateTool(planner, registry, gate));
    }
}
