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
    public final MediaMemory mediaMemory;   // multimodal memory: images (+audio) Vyom has seen, recallable by meaning
    public final Lessons lessons;   // error-driven learning: failures Vyom should avoid repeating
    public final Playbook playbook; // success-driven learning: approaches that worked, reused on similar goals
    public final Habits habits;     // temporal learning: recurring goals -> habits folded into memory
    public final Registry registry;
    public Scheduler scheduler;   // user-defined cron; VyomEngine wires its goal-runner after construction
    public Timeline timeline;     // local life-timeline / total recall
    /** Names of tools loaded as plugins this run (self-authored "self:x", script plugins, "jar:x"), for the HUD. */
    public final java.util.List<String> pluginNames = new java.util.ArrayList<>();
    public final WorkflowEngine engine;
    public final Conversation conversation;
    public final AiPlanner planner;
    public final PlanCache planCache;
    public final Backends backends;
    public final AiRouter router;
    public final Prahari prahari;   // background health watchdog; advises the router (body-wide sentinel, outside the head)
    public final Mastak mastak;     // मस्तक - the head: Kavach (skull) around Buddhi (mind) + Netra (eyes) + Vaani (voice)
    public final Gate gate;
    public final FileAccess access;   // file sandbox; UI grants it any file the user explicitly attaches

    /**
     * @param in           shared Scanner used by the approval Gate
     * @param pluginNotice called once per loaded plugin; callers route it to
     *                     stdout (terminal) or the HUD (GUI) as they see fit
     */
    public VyomCore(Scanner in, Consumer<String> pluginNotice) {
        access = new FileAccess();       // internal: tools use it; UI widens it per attachment
        memory   = new Memory();
        mediaMemory = new MediaMemory();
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
                // (gemini-2.5-flash / -lite / -pro removed Sept 2026: Google returns 404 "no longer available
                //  to new users - use gemini-3.x" for the 2.5 family, so keeping them only wasted a round-trip.)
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
                // NEW free OpenRouter models (verified live 2026-09-22): a fast small reasoner, a 512k-context
                // model for long docs, and a FREE vision model (text+image+video) for the image bucket.
                .addCloud(CloudModel.orNexMini())
                .addCloud(CloudModel.orDots())
                .addCloud(CloudModel.orLingVl())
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
                .addCloud(CloudModel.hfOf("hf-lunaris", "Sao10K/L3-8B-Lunaris-v1"));
                // Cloudflare Workers AI removed Sept 2026: the OpenAI-compatible path
                // (/ai/v1/chat/completions) now returns 410 Gone, and the only working path (/ai/run/{model})
                // returns a non-OpenAI {"result":{...}} shape the generic client can't parse. It was 405/410-ing
                // ~6-12x per answer for six models; the roster (Groq/Mistral/Gemini/OpenRouter/NVIDIA/HF) is
                // more than deep enough without it. Re-add via a CF-specific request/response path if wanted.

        // Prahari: background health watchdog. Advises the router only; safe defaults until its
        // first check, and the answer path (incl. local/14B) works even if it never runs.
        prahari = new Prahari(router);
        router.setHealth(prahari);
        prahari.start();

        conversation = new Conversation();   // rolling short-term memory (last 20 turns)
        conversation.setSavePath(java.nio.file.Path.of(AppDirs.workspace(), "conversation.tsv"));

        registry = new Registry();

        // Buddhi (बुद्धि - the thinking mind): builds and owns all cognition - Vivek (discernment), the three
        // Bodh tiers, Gyan (gathering) and Manthan (refining) around the per-field Knowledge base. Built after
        // the registry object exists so Bodh/Gyan can reach web.search at runtime; its daemons start below.
        // It is seated inside the head (Mastak), assembled once Netra is built too.
        Buddhi buddhi = new Buddhi(router, registry, memory, habits, playbook);
        registry.register(new ClockTool());
        registry.register(new WriteTool(access));
        registry.register(new MkdirTool(access));  // create folders inside the same sandbox as file writes
        registry.register(new DocMakeTool(access)); // real PDF/RTF/CSV documents (never a fake-extension text dump)
        registry.register(new EditTool(access));   // surgical file edit (patch part of a file, not overwrite)
        registry.register(new ReadTool(access));
        registry.register(new ListTool(access));
        registry.register(new ShellTool(backends));
        timeline = new Timeline();   // built here (started + registered below) so AskTool can give Hetu the causal lead-up
        registry.register(new AskTool(router, conversation, registry, buddhi, timeline));   // the mind answers: reflex + knowledge + web + soul + episodic + causal
        registry.register(new FindTool(access));
        registry.register(new GrepTool(access));   // content search (find locates names; grep locates text)
        registry.register(new PhotoShowTool(access));   // preview an existing photo in the HUD frame (stage 1)
        registry.register(new VideoShowTool(access));    // play an existing local video in the HUD frame (stage 2)
        registry.register(new YouTubeTool());            // play/search YouTube in the HUD frame (stage 3)
        registry.register(new ConsoleRunTool());         // run a shell command in a live in-HUD console
        registry.register(new LinkCheckTool());          // phishing/scam link check -> visual report frame
        registry.register(new WebOpenTool());            // open a URL in the Chromium subsystem (modern engine)
        registry.register(new OpenAppTool(backends));
        registry.register(new CloseAppTool(backends));
        registry.register(new WebSearchTool());
        registry.register(new WebImageTool());
        registry.register(new SelfCodeTool(registry));
        registry.register(new MoveTool(access));
        registry.register(new DeleteTool(access));
        registry.register(new WebFetchTool());
        // Agentic browsing (the Browser organ): drive a real browser like a person - read JS-rendered/SPA pages,
        // map clickables, click, type, run JS with a value returned, watch console/network, screenshot, multi-tab.
        registry.register(new BrowserTools.Goto());       // open a page Vyom can operate
        registry.register(new BrowserTools.Read());       // rendered text (post-JS) - reads SPAs web.fetch can't
        registry.register(new BrowserTools.Source());     // rendered HTML / live DOM
        registry.register(new BrowserTools.MapTool());    // clickable-elements map (links/buttons/fields)
        registry.register(new BrowserTools.Click());      // click by selector or visible text (WRITE - gated)
        registry.register(new BrowserTools.Type());       // type into a field, optionally submit (WRITE - gated)
        registry.register(new BrowserTools.Js());         // run JS, get the value back (WRITE - gated)
        registry.register(new BrowserTools.Shot());       // screenshot -> HUD preview
        registry.register(new BrowserTools.Console());    // captured console messages
        registry.register(new BrowserTools.Network());    // network requests (resource timing)
        registry.register(new BrowserTools.Tabs());       // list / close browser tabs
        registry.register(new ImageTool());
        VisionTool vision = new VisionTool(access);
        Netra netra = new Netra(vision, prahari);   // Netra owns vision; VisionTool is its executor
        vision.setNetra(netra);
        // B2: images follow the text rule — online (and not LOCAL-pinned) the cloud eyes lead; offline / LOCAL the local VLM.
        netra.setCloudPrimary(() -> router.online() && router.cloudEnabled());
        vision.setMediaMemory(mediaMemory);   // remember every image it looks at, for later recall
        // The head: skull (Kavach) around the mind (Buddhi), plus the eyes (Netra). Voice (Vaani) is attached
        // later from the GUI voice layer. Prahari stays outside - it guards the whole body, not just the head.
        mastak = new Mastak(buddhi, netra);
        registry.register(vision);            // still registered as image.look (planner/Gate unchanged)
        registry.register(new ScreenReadTool(vision, backends));   // capture screen -> reuse the vision pipeline

        // --- Capability gaps closed: system, dev, comms, scheduling, security, network, a11y, sync ---
        registry.register(new SysStatTool());                 // CPU / RAM / disk / heap snapshot
        registry.register(new JournalTool());                 // observability: read past runs + eval stats
        registry.register(new MediaEditTool(access));         // ffmpeg crop/resize/rotate/trim/convert
        registry.register(new TranscribeTool(access));        // audio/video file -> text (Groq Whisper / local)
        registry.register(new CryptoTool(access, false));     // crypto.encrypt (AES-256-GCM)
        registry.register(new CryptoTool(access, true));      // crypto.decrypt
        registry.register(new GitTool());                     // native version control
        registry.register(new CodeTool(access));              // code intelligence: repo map + symbol find
        registry.register(new DockerTool());                  // container lifecycle mgmt
        registry.register(new NotifyTool());                  // macOS notification banners
        registry.register(new CalendarTool());                // Calendar.app events
        registry.register(new RemindersTool());               // Apple Reminders (syncs to iPhone)
        registry.register(new ScreenshotTool(access));        // capture the screen to a PNG file
        scheduler = new Scheduler();                          // user-defined cron (persists + ticks)
        registry.register(new ScheduleTool(scheduler));
        timeline.start();                                     // local life-timeline (opt-in; constructed above, samples only when on)
        registry.register(new TimelineTool(timeline));
        registry.register(new WatchTool(access));             // filesystem change watchers
        registry.register(new MacTool());                     // defaults / keychain / automator / applescript / volume / brightness / dnd / wifi
        registry.register(new MailReadTool());                // READ the inbox (sending is done by driving Mail with the cua desktop tools)
        registry.register(new PyRunTool());                   // Python code interpreter (compute / parse data)
        registry.register(new NotesTool());                   // Apple Notes: list / read / create / append
        registry.register(new SpotlightTool());               // system-wide content search (mdfind) — beyond fs.find's allowed folders
        registry.register(new ArchiveTool(access));           // zip / unzip / list arbitrary files
        registry.register(new SqlTool(access));               // run SQL against a SQLite .db file
        registry.register(new WeatherTool());                 // current weather + short forecast (Open-Meteo, no key)
        registry.register(new PdfTool(access));               // PDF merge / split / info (fs.read reads a PDF's text)
        registry.register(new ShortcutsTool());               // run the user's Apple Shortcuts (bridge to HomeKit / automations)
        registry.register(new MapsTool());                    // open a place / directions in Apple Maps
        registry.register(new MusicTool());                   // playback control for Spotify / Apple Music
        registry.register(new TranslateTool());               // machine translation (MyMemory, no key)
        registry.register(new FinanceTool());                 // read-only stock/index quote (never trades)
        OcrTool ocrTool = new OcrTool(access);
        ocrTool.setMediaMemory(mediaMemory);                  // remember the words read from each image
        registry.register(ocrTool);                           // OFFLINE text extraction from images (Apple Vision / tesseract) — also VisionTool's offline fallback
        registry.register(new MediaRecallTool(mediaMemory));  // recall images Vyom has SEEN before, by meaning
        registry.register(new InputTool());                   // computer-use: coordinate mouse/keyboard control
        registry.register(new UiTool());                      // app automation via Accessibility (click/menu/type by name)
        registry.register(new DesktopSeeTool());              // READ-ONLY: look at a Mac app via the cua driver
        registry.register(new DesktopActTool());              // WRITE: one reversible UI action (click/type/scroll) — trustable
        registry.register(new DesktopCommitTool());           // DANGEROUS: one outward/irreversible action — confirmed every time; never payments
        // Outbound messaging (whatsapp/imessage/telegram/email send) is handled by the cua desktop-automation
        // subsystem now (drive the real app), so the dedicated send tools were removed. Inbound (the Doot listener)
        // and the Contacts helpers on WhatsAppTool (used by PeopleTool) are untouched.
        registry.register(new PeopleTool());                  // relationship keeper: birthdays + contact details
        registry.register(new TlsTool());                     // TLS cert + VPN inspection
        registry.register(new WebSocketTool());               // persistent WebSocket client
        registry.register(new OAuthTool());                   // OAuth 2.0 token acquisition
        registry.register(new HttpTool());                    // authenticated REST / cloud API calls
        registry.register(new DownloadTool(access));          // save a URL to a file (Kavach-guarded)
        registry.register(new ClipboardTool());               // read/write the macOS clipboard
        registry.register(new A11yTool());                    // screen-reader speech + VoiceOver
        registry.register(new BackupTool(access));            // workspace snapshot / restore
        registry.register(new SyncTool(access));              // cross-device rsync
        registry.register(new VideoGenTool());                // text-to-video generation

        // --- Ecosystem parity with top-tier agents (Claude Code): MCP, Skills, GitHub PR/CI ---
        registry.register(new McpTool.ListTool());            // discover Model Context Protocol servers + their tools
        registry.register(new McpTool.CallTool());            // borrow any MCP tool (filesystem/GitHub/Slack/db/...) - gated
        registry.register(new SkillTool.ListTool());          // authored capability packs (progressive disclosure)
        registry.register(new SkillTool.LoadTool());          // load one skill's instructions on demand
        registry.register(new GitHubTool.Read());             // read PRs / issues / CI check status
        registry.register(new GitHubTool.Pr());               // open / comment / merge / close a PR - gated
        scheduler.start();

        // Self-authored tools: capabilities Vyom created for himself in a past session, reloaded and
        // RE-VALIDATED (a line that no longer passes the safety checks is dropped). tool.create adds more.
        registry.register(new ToolCreateTool(registry, backends));
        for (SelfTool st : SelfToolLoader.load(backends)) {
            // Safety: a self-tool (loaded from a file that could be hand-edited) must NEVER shadow a core
            // tool. Self-tools load AFTER every built-in, so an already-registered name means "core wins".
            if (registry.get(st.name()) != null) {
                System.out.println("  self-tool skipped (would shadow an existing tool): " + st.name());
                continue;
            }
            if (registry.register(st)) {
                pluginNames.add("self:" + st.name());
                if (pluginNotice != null) pluginNotice.accept(st.name());
            }
        }

        for (PluginTool p : PluginLoader.load(backends)) {
            if (registry.register(p)) {
                pluginNames.add(p.name());
                if (pluginNotice != null) pluginNotice.accept(p.name());
            } else {
                System.out.println("  plugin skipped (name in use): " + p.name());
            }
        }
        for (Tool t : PluginLoader.loadJars()) {              // hot-loaded jar plugins (no rebuild)
            if (registry.register(t)) {
                pluginNames.add("jar:" + t.name());
                if (pluginNotice != null) pluginNotice.accept(t.name());
            } else {
                System.out.println("  jar plugin skipped (name in use): " + t.name());
            }
        }

        gate = new Gate(in);
        // Automatic checkpoint / rewind: snapshot a file's bytes before any WRITE step touches it, so a wrong
        // edit/overwrite/delete is one `checkpoint restore <id>` away from being undone (JARVIS-ROADMAP #5).
        Checkpoints checkpoints = new Checkpoints(access);
        engine = new WorkflowEngine(registry, gate);
        engine.setCheckpoints(checkpoints);
        // Sanchalan (संचालन) — the cerebellar forward model (BRAIN-ROADMAP §D Phase 4). It wraps every PLAN step this
        // engine runs (not faculties' direct lookups — Grounding/Bodh/Gyan; see Sanchalan's scope note, BRAIN-AUDIT
        // R6c) predict → compare → correct, producing a genuine prediction error that routes to Prerna (the RPE,
        // Part 20), Playbook (skill confidence, driven by low error — Part 06) and Dwar (a large error → a
        // salient reorient — Part 05/15). Hands it the engine's real Prerna + Playbook so the error lands in
        // learning; degrades to a no-op offline/erroring, adds no autonomy (every step still defers to Seema).
        Sanchalan sanchalan = new Sanchalan(buddhi.prerna, playbook);
        engine.setSanchalan(sanchalan);
        Sanchalan.I = sanchalan;   // Phase 13: expose THE forward model to the Kara/cua action path (outside WorkflowEngine)
        registry.register(new CheckpointTool(checkpoints));

        planner   = new AiPlanner(registry, memory, lessons, playbook, router, conversation);
        planCache = new PlanCache();
        // Training-data flywheel: Vyom can grow his OWN offline training set from the plans that truly worked
        // (self.dataset on demand + the idle inner loop automatically). Prepares data only - never trains - and
        // writes inside his boundary.
        Sadhana sadhana = new Sadhana(planCache, buddhi.pratibha);   // proven plans AND settled knowledge -> the model
        registry.register(new TrainDataTool(sadhana));
        registry.register(new TrainTool(sadhana));   // opt-in, DANGEROUS-gated retrain of the offline model (compute-heavy)
        registry.register(new LearnTool());           // toggle constant background learning (headless daemon + login agent)
        buddhi.antahkarana.setSadhana(sadhana);   // fold proven plans into the dataset during idle mulling too
        buddhi.antahkarana.setAtma(buddhi.atma);  // Phase 7: fold identity into the honest reportable self-model

        // Phase 6 (BRAIN-ROADMAP §C.4): give Manthan the organs its staged sleep cycle needs — the episodic store
        // it REPLAYS, the PlanCache it DOWNSCALES (the paired weakening for reinforce), and the inner life it
        // PROSPECTS with. Wired before the daemon starts; all null-safe, so this never changes offline behaviour.
        buddhi.manthan.setConsolidationOrgans(buddhi.smriti, planCache, buddhi.antahkarana, buddhi.prerna);
        buddhi.manthan.setAntara(buddhi.antara);   // Phase 14: consolidation grows + prunes the durable user-model
        // Lean-online: let the Powertrain pre-warm the local fast tier ONLY when local is the primary brain
        // (offline → instant first answer); stay lazy when the cloud is primary (online → ~3.8 GB not pinned).
        Powertrain.setCloudPrimaryProbe(() -> router.online() && router.cloudEnabled());

        // Start the mind's background daemons (Gyan gathering + Manthan refining). Safe when offline (no-op)
        // and never block a turn; started here like the Prahari guardian.
        buddhi.start();

        // Jagat (जगत् - the world): Vyom's live environmental awareness (time / focused app / online / battery).
        // A low-priority daemon caches one snapshot the answer path reads for free. It reflects the router's
        // cached online() rather than probing the network itself. Off with VYOM_WORLDSTATE=off.
        Jagat.I.start(router::online);

        // Sub-agent delegation - registered last because it needs the planner (which is built above).
        // It gets the same Checkpoints so a delegated worker's file edits are snapshotted too.
        registry.register(new DelegateTool(planner, registry, gate, checkpoints));
    }
}
