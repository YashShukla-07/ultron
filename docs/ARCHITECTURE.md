# Vyom — Architecture & Source Map

A guide to how the code is laid out and why. Read this first when you want to find or add
something.

## The one rule that makes the layout work

Every `.java` file lives in Java's **default (unnamed) package** — there are **no `package`
declarations and no `import` statements between Vyom's own classes**. Files are grouped into
folders under `src/` purely for *human* navigation; the compiler is simply handed every file:

```sh
javac ... -d build/classes $(find src -name '*.java')     # see package.sh
```

**What this means for you:**

- **To add a class:** drop `Foo.java` into whichever folder fits. No package line, no imports —
  just refer to other classes by their name (`new Bar()`), same as before. The build picks it up
  automatically via `find`.
- **To move a class:** `git mv` it to another folder. Nothing else changes; it compiles the same.
- The folder a file sits in is **documentation, not a dependency** — misfiling something can never
  break the build, only make it harder to find.

## The mental model: anatomy

Vyom is organised as a body. The wiring lives in [`mind/Mastak.java`](../src/mind/Mastak.java)
("the head"), which assembles:

- **Kavach** (कवच · shield/skull) — the security shell around everything → `security/`
- **Buddhi** (बुद्धि · the mind) — all cognition, inside the shell → `mind/` + `knowledge/`
- **Netra** (नेत्र · the eyes) — vision → lives with the model layer in `ai/`
- **Vaani** (वाणी · speech) — voice, hearing and speaking → `voice/`

Around the head sits the body: **tools** (the hands), **backends** (where the hands act),
**browser** (the web), **ui** (the face/orb), and **core** (the nervous system that runs a goal).

## Folder map

```
src/
├── core/        run a goal: plan → gate → execute; lifecycle, config, shared plumbing
├── ai/          model tiers, routing, health, and the vision model pool (Netra)
├── backends/    WHERE a shell step runs: this Mac, Docker, a Kali VM, an Android phone
├── mind/        the faculties — cognition, feeling, values, will, memory (Sanskrit-named)
├── knowledge/   what Buddhi knows & learns: gathering, deliberation, RAG, learning loop
├── voice/       Vaani — STT (hear), TTS (speak), wake-word, VAD, echo cancellation
├── browser/     driving a live web page + the embedded Chromium window
├── ui/          the JavaFX HUD and the animated orb
├── security/    the network choke-point (Kavach) and the link-sandbox sanitizer
├── tools/       the Tool interface + every tool the planner can call
└── test/        the unit suite (the build is gated on it)
```

---

## core/ — orchestration & plumbing

| File | Purpose |
|------|---------|
| `Main` | the run loop: plan a goal, gate risky steps, execute; a plan is learned only if it worked |
| `VyomCore` | builds and wires the whole object graph (router, tools, faculties) |
| `VyomEngine` | thin facade over `VyomCore` (`run()`, `toolCount()`) sharing the same core |
| `WorkflowEngine` | executes a plan step-by-step, self-correcting (tries one alternative on failure) |
| `Conversation` | turn history + compaction (evicted turns fold into a running summary) |
| `RunContext` | per-run state handed to tools |
| `Step` | `record(tool, args)` — one planned action |
| `StepBudget` | caps how much work a single run may spend |
| `Gate` | the approval choke-point for risky steps (the GUI approver plugs in here) |
| `Validator` | checks a plan is well-formed before it runs |
| `Abort` | cooperative cancellation flag |
| `Journal` | append-only log of every run |
| `Scheduler` | persistent, cron-like scheduling of commands |
| `Lifecycle` | the ONE owner of WHEN for every process/engine/model/daemon: exit (the only JVM hook), idle release, duties, online/offline mode policy, the `lifecycle` readout — new resources register here, see [LIFECYCLE.md](LIFECYCLE.md) |
| `AppDirs` | where data, secrets and the workspace live on disk |
| `Env` | reads `keys.env` / environment config |
| `Http` | shared HTTP client with rotating realistic desktop User-Agents |
| `Proc` | small process/exec helper |
| `Words` | boundary-aware keyword matching used across the faculty layer |
| `FileAccess` | filesystem access policy — which roots Vyom may read/write |

## ai/ — models, routing, health

| File | Purpose |
|------|---------|
| `Ai` | the offline model tiers (one source of truth), chosen by complexity |
| `AiPlanner` | turns a goal into a validated multi-step plan (with Bodh plan-critique) |
| `AiRouter` | picks which model answers, health-filtered via Prahari |
| `FastRouter` | the big deterministic reflex router — intent & fast paths with no model call |
| `CloudModel` | cloud provider client, incl. 429 rate-limit cooldown |
| `CloudPicker` | routes hard-reasoning/math cues to the right cloud reasoner |
| `ModelHealth` | interface: is a model usable / fast? |
| `OllamaManager` | auto-starts and manages the local Ollama server |
| `Planner` | legacy minimal planner (superseded by `AiPlanner`) |
| `Prahari` | sentinel: background model health/latency watchdog that advises the router |
| `Netra` | **the eyes** — vision agent owning the vision model pool + fallback (`image.look` executes it) |

## backends/ — where a step runs

| File | Purpose |
|------|---------|
| `Backend` | interface: an execution environment for a shell step |
| `Backends` | selects/holds the available backends |
| `LocalBackend` | run on this Mac |
| `DockerBackend` | run inside a Docker container |
| `KaliBackend` | run on a Kali VM (the WiFi-crack lab) |
| `PhoneBackend` | run on an Android phone over SSH |

## mind/ — the faculties

The Sanskrit names are the project's own vocabulary; each is one faculty of the mind.

| File | Meaning | Purpose |
|------|---------|---------|
| `Mastak` | the head | assembles the mind + senses under the shield (the wiring hub) |
| `Buddhi` | intellect | the hub that houses all cognition (Vivek, Bodh, Gyan, Manthan, Knowledge) |
| `Chetana` | consciousness | the global workspace every faculty reads/writes (a shared "now") |
| `Vivek` | discernment | triage: decides SIMPLE / MEDIUM / HARD before an answer is attempted |
| `Manas` | the feeling-mind | reads how the user feels and lets it shape the reply |
| `Ahamkara` | the ego / "I" | Vyom's persistent self-model |
| `Atma` | the soul | who Vyom immutably IS — the core essence |
| `Antara` | inner sense of another | theory of mind: what Yash already knows, so answers pitch right |
| `Dharma` | conscience | values check — names concerns, never hard-blocks |
| `Dhyaan` | attention/focus | salience: what deserves focus now and what to hold onto |
| `Iccha` | will | ask-first volition — offers to act, never acts unbidden |
| `Kaal` | time | prospective memory / reminders |
| `Kalpana` | imagination | foresee consequences + simulate a plan before committing |
| `Karna` | hearing | tone/prosody from the voice, blended with the words |
| `Prerna` | inspiration | drive / initiative (persisted) |
| `Pratibha` | intuition | the reflex before any thinking (an LRU of quick reads) |
| `Personality` | — | shapes replies into Vyom's persona/voice |
| `Smriti` | memory | episodic memory — what happened (one line per episode) |
| `Vismriti` | forgetting | decay / pruning of memory |
| `Memory` | — | durable facts store with semantic recall |

## knowledge/ — what Buddhi knows & learns

| File | Purpose |
|------|---------|
| `Bodh` | deliberation: proposer / critic / chair debate across model families |
| `Gyan` | background web knowledge-gatherer (grinds continuously, expands its own frontier) |
| `Knowledge` | per-field knowledge base (RAG into answers) |
| `Manthan` | idle-time consolidation pass (churns during downtime) |
| `Grounding` | shared "reach for fresh web facts" helper for every answer path (freshness-gated, treats web as untrusted data) |
| `Relevance` | relevance scoring of retrieved facts |
| `SemanticIndex` | vector index over facts (embeds lazily, not on the hot path) |
| `Embeddings` | embedding client |
| `EmbedServer` | local embedding server (localhost) |
| `Habits` | detects recurring habits worth surfacing (filters trivial ones) |
| `Lessons` | lessons learned from past runs |
| `PlanCache` | reinforced cache of plans that worked |
| `Playbook` | reusable playbooks / recipes |

## voice/ — Vaani (hear & speak)

| File | Purpose |
|------|---------|
| `Vaani` | the voice subsystem entry: STT (hear a command) + TTS (speak) |
| `VaaniDaemon` | manages the Python voice sidecar processes |
| `VaaniEar` | mic capture pipeline |
| `VaaniAec` | acoustic echo cancellation glue |
| `VaaniLex` | addressing lexicon — is Vyom being spoken to? |
| `VoiceDsp` | DSP helpers (echo cancel / far-end alignment) |
| `VoiceOutput` | TTS output, incl. the persistent Kokoro daemon |
| `SpeakStream` | streaming speech playback |
| `SpeechToText` | online command transcription (Groq Whisper) with fallback |
| `EarVad` | voice-activity detection (voiced speech vs clicks/noise) |
| `SmartTurn` | end-of-turn detection |
| `SttHit` | a single transcription result |
| `Wake` | interface: wake-word detection |
| `WakeSpot` | spots "vyom" / "hey vyom" |
| `PortableVoice` | self-contained capture/playback fallback |

## browser/ — the web

| File | Purpose |
|------|---------|
| `Browser` | the live page engine Vyom drives (goto / read / click / type / js / screenshot) |
| `BrowserTools` | the `web.*` tool surface over `Browser` |
| `Chromium` | JCEF/Chromium embedded in a native window (with the clean-shutdown handshake) |
| `GoldenEye` | dev-server lifecycle for the web preview cockpit (`npm run dev` + port wait) |

## ui/ — the face

| File | Purpose |
|------|---------|
| `VyomUI` | the JavaFX app and HUD (the app's main class), amber-on-black |
| `Orb` | the animated orb HUD |
| `OrbBehavior` | orb animation/state controller (heat, status) |
| `AgentOrb` | per-agent orb indicator |
| `SimplexNoise` | noise generator behind the orb animation |

## security/ — the shell

| File | Purpose |
|------|---------|
| `Kavach` | "shield/armour" — the single network-egress choke-point / security agent |
| `SandboxSanitizer` | sanitizes suspicious pages for the zero-network link sandbox |

## tools/ — the hands

Infrastructure:

| File | Purpose |
|------|---------|
| `Tool` | the interface every tool implements |
| `ToolResult` | `record(ok, output, error)` |
| `ToolSchema` | a tool's declared argument schema |
| `Registry` | the tool registry (discovery by id) |
| `PluginLoader` | loads external plugin tools |
| `Osa` | injection-safe AppleScript helpers shared by the macOS tools |
| `DocText` | extract text from PDF / Word / Excel / PPT (backs `fs.read`) |

Tools (the id the planner calls in parentheses):

| File | id | File | id |
|------|----|------|----|
| `ReadTool` | `fs.read` | `WriteTool` | `fs.write` |
| `EditTool` | `fs.edit` | `FindTool` | `fs.find` |
| `ListTool` | `fs.list` | `MoveTool` | `fs.move` |
| `DeleteTool` | `fs.delete` | `ShellTool` | `shell.run` |
| `ConsoleRunTool` | `console.run` | `DelegateTool` | `agent.run` |
| `AskTool` | `ask` | `WebSearchTool` | `web.search` |
| `WebFetchTool` | `web.fetch` | `WebOpenTool` | `web.open` |
| `HttpTool` | `http.request` | `WebSocketTool` | `ws` |
| `TlsTool` | `tls` | `LinkCheckTool` | `link.check` |
| `ImageTool` | `image.generate` | `VisionTool` | `image.look` |
| `PhotoShowTool` | `photo.show` | `VideoGenTool` | `video.generate` |
| `VideoShowTool` | `video.show` | `MediaEditTool` | `media.edit` |
| `YouTubeTool` | `youtube.play` | `ScreenReadTool` | `screen.read` |
| `A11yTool` | `a11y` | `MacTool` | `mac` |
| `OpenAppTool` | `app.open` | `CloseAppTool` | `app.close` |
| `NotifyTool` | `notify.send` | `CalendarTool` | `calendar` |
| `EmailTool` | `email.send` | `ClockTool` | `clock.now` |
| `SysStatTool` | `sys.stat` | `ScheduleTool` | `schedule` |
| `WatchTool` | `watch` | `SyncTool` | `sync` |
| `BackupTool` | `backup` | `GitTool` | `git` |
| `DockerTool` | `docker` | `OAuthTool` | `oauth` |
| `CryptoTool` | `crypto.encrypt` / `crypto.decrypt` | `DocMakeTool` | `doc.create` |
| `PluginTool` | (plugin host) | | |

## test/

| File | Purpose |
|------|---------|
| `Tests` | the unit suite; `package.sh` aborts the build if it fails (`java ... Tests`) |

---

## Building

`./package.sh` compiles every `.java` under `src/`, runs `Tests`, then `jpackage`s
`dist/Vyom.app`. The `vyom` launcher builds on first run and opens the app. Secrets stay in
`~/vyom-workspace/keys.env` and are never bundled.
