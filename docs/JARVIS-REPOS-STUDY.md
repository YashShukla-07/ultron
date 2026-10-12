# How the top "jarvis" repos get fast replies, and what Vyom should take

_Research 2026-10-12. Shallow clones read from source (not just READMEs)._

## Repos studied (by relevance to Vyom)

| Repo | ★ | What it is | Speed philosophy |
|---|---|---|---|
| open-jarvis/OpenJarvis (Stanford) | 11k | Local-first personal-AI framework (Python + Rust core) | Route each query to the *cheapest model that can answer*; latency/energy/$ are first-class metrics on every call |
| isair/jarvis | 2k | Private offline voice assistant (Ollama) | Two model tiers, fail-open short-deadline helpers, and a written map of every LLM call |
| Priler/jarvis | 3k | Offline Rust voice assistant | **No LLM on the command path**: embedding intent match plus pre-recorded voice lines |
| ethanplusai/jarvis | 0.9k | Voice front-end for Claude Code | One long-lived warm brain process with a lean ~13k-token context. Speaks sentence by sentence |
| microsoft/JARVIS (HuggingGPT) | 25k | LLM plans tasks, then runs HF models | Each plan step runs in its own thread as soon as its dependencies finish (a DAG) |
| huwprosser/jarvis-mlx | 0.5k | MLX Whisper + Phi-3 + MeloTTS on Mac | Out of date. Only takeaway: small model with a hard "≤3 sentences" cap |

## The techniques, and whether Vyom already has them

Status is checked against the code on `feat/f1-powertrain` today.

| # | Technique (source) | How they do it | Vyom today |
|---|---|---|---|
| 1 | **Apple Foundation Models as an instant tier** (OpenJarvis `engine/apple_fm.py`) | Calls Apple's on-device model in-process. No HTTP hop and no second server process | **Missing, and NOT a win (re-measured, see §Verification).** The 0.46 s figure used a one-line instruction. With Vyom's real 8.4k-char persona prompt: 0.9–1.0 s first token prewarmed, 1.7–3.4 s not; replies off-persona/wrong. Vyom's warm `hii` today is ~1–1.4 s (F1 was fixed by `fa66fbe`), not 9–11 s |
| 2 | **Command path with no LLM** (Priler `intent/embeddingclassifier.rs`) | Each command has example phrases, embedded once and cached on disk, keyed by a hash of the commands list. Each utterance gets one embedding and a cosine argmax. Above the threshold it runs directly, with GLiNER pulling out slots. Otherwise it falls through | **Partial.** Only keyword/word-bounded reflexes (clock, power, self-state). Exact-answer recall exists (Pratibha), and the embedder exists (`Embeddings`, `Vichar`), but tool commands still go through the router/planner |
| 3 | **Instant audio acknowledgement** (Priler `voices::play_reply/play_ok`; isair `tune_player`) | Pre-recorded reply clip on wake and an "ok" clip on success. While the LLM works, a locally synthesized "thinking" loop plays, so dead air never reads as a hang | **Partial.** Voice turns already speak "One moment" after 1.2 s of thinking (`VyomUI.armFiller`). Missing: an instant pre-made ack clip and a non-verbal thinking tone |
| 4 | **Per-turn planner skip** (isair `planner.py`) | If the tool router picks no tools *and* the query is ≤ 8 words, the plan is set to `["Reply to the user."]` with no LLM call. Planner deadline is 3 s and it fails open | **Have it** (Route/Complexity SIMPLE, reflexes, Pratibha) |
| 5 | **Byte-stable prompt head; dynamic parts at the END** (isair `llm_contexts.md`) | System prompt is byte-identical on every call in the loop. Time/location sit at the *end* of the system message, so the KV/prefix cache reuses the whole head. Router prompt order is static catalogue, then dynamic hint, then the query as the final token | **Have it** (AskTool front block, `PromptCache`, single `num_ctx` 8192 fix in A1) |
| 6 | **Cached router/extractor results** (isair `tools/selection.py`) | Canonical-JSON fingerprint of (query, live context, tool defs) → cached selection, cleared on stop or a new conversation | **Have it, exact-text only.** `PlanCache` replays a remembered plan (`route=cache`), keyed by the lower-cased goal text, so a paraphrase misses |
| 7 | **Thinking OFF by default, explicitly** (OpenJarvis `engine/ollama.py`, isair) | `"think": false` in every Ollama request unless opted in. Their note: Qwen3 with thinking on can stall the visible stream 60+ s | **Partial.** Vyom relies on `/no_think` and strips `<think>` afterwards (`Ai.java:319`, `AiRouter.java:484`). The request body never sets `think` |
| 8 | **Sentence-level TTS streaming + barge-in** (ethanplusai `speech.py`) | Splits the token stream into sentences, sends one TTS request per sentence, tracks playback acks for barge-in. After an interruption it resumes with a bridge line ("As I was saying —") | **Have it** (`VoiceOutput` livePump plus `SmartTurn.clauses`, park/resume) |
| 9 | **One warm brain, lean context** (ethanplusai `brain.py`) | A single long-lived process fed over stdin. Flags are stripped down to ~13k context, giving sub-second first tokens once warm | **Have it** (Powertrain warm tier). F1 was fixed (`fa66fbe`, history hop: warm `hii` ~1 s). The 3B is released before a 30B on purpose (one-heavy, RAM) |
| 10 | **DAG-parallel plan steps** (HuggingGPT `awesome_chat.py`) | A step starts in a thread as soon as all its deps are in the results map | **Have it.** `Yukti.waves` (used by `VyomEngine`) already DAG-schedules: independent reads run in parallel waves, even across a dependent step; writes are barriers |
| 11 | **Pick one model, don't debate** (OpenJarvis `agents/hybrid/`) | Measured on GAIA/SWE: a skill-aware per-query router (one pick, then one answer) reached cloud accuracy at 1/50 the cost. Minions (local + cloud loop) matched the cloud at ~10× cheaper. Archon (gen→rank→fuse ensemble) came out *worst* on GAIA (−19 pp) | Already moving this way (askCloudsRace, fast-fail, Bodh skip). This is outside evidence that a debate on the hot path doesn't pay |
| 12 | **A map of every LLM call** (isair `docs/llm_contexts.md`, kept updated in every PR) | Every distinct LLM call is listed with tier, trigger, gating, deadline, token cap and caching. They call it "the reference for optimising the app's main bottleneck" | **Missing as one doc.** The request-path knowledge is spread across memory notes and roadmap logs |
| 13 | **Telemetry on every call** (OpenJarvis `instrumented_generate`) | TTFT, latency, tokens, energy and $ recorded per call through an event bus, and it never blocks | **Have it** (`Lap` / `TurnLap`) |

## Verification (2026-10-12, second pass — supersedes the first-pass claims above it)

A second chat checked every "Vyom today" claim against the code and re-timed Apple's model the way Vyom would use it.

**Apple Foundation Models with Vyom's REAL prompt** (`AskTool.stablePrefix` = persona CORE + answer preamble, 8,407
chars / ~2k tokens; Swift `FoundationModels`, macOS 27.0.1, M3 16 GB, battery 99 %, Low Power Mode off):

| setup | first token | total | sample replies |
|---|---:|---:|---|
| one-line instruction (the first pass) | — | 0.42 s | "hii" → "Hello! How can I assist you today?" (generic, not Vyom) |
| real prompt, new session, cold | 3.35 s | 3.39 s | "hii" → "haan sir, sab thik hai." |
| real prompt, new session, not prewarmed | 1.71–2.07 s | 1.78–2.75 s | Hinglish question answered in **Devanagari**; "17×23" prefixed with "Haan sir, maine dekh liya hai." |
| real prompt, prewarmed 3 s before | 0.89–0.96 s | 0.93–1.14 s | "hii" → "haan sir, maine dekh liya hai." · "17×23 is **313**" (wrong) |
| real prompt, one reused session | 0.85–0.98 s | 0.90–1.32 s | English questions answered in Hinglish; joke incoherent |

Vyom today (from `latency-baseline.md`, same day): warm `hii` ~1.0–1.4 s total offline (3B), ~1.2 s online.
**Verdict: no speed win (≤0.3 s at best, only when prewarmed) and a clear quality drop** (wrong replies, wrong
arithmetic, breaks the language gate). Its ~4k context also leaves little room after the ~2k-token stable prompt +
the casual context (≤2,400 chars) + history. Its memory is still the Mac's RAM (just not in Vyom's process tree).
**Do not build "A8 instant brain" on this.** Re-check only if Apple ships a bigger model or Vyom gets a
much shorter casual prompt that keeps the persona.

**Code checks:** #3 partial (a spoken "One moment" filler exists) · #6 have it (exact-text `PlanCache`) ·
#9 F1 already fixed · #10 have it (`Yukti` DAG waves) · #7 true (only `VisionTool` sends `"think":false`), but the
30B tags already use `/no_think` and leave an empty `<think></think>`, so the expected token saving is ~0 — measure
before changing.

## What to do, highest payoff first (revised)

1. **Paraphrase-tolerant command reuse.** Extend the existing `PlanCache` with a meaning match (`Vichar.nearest`,
   already used by Antahkarana) so "turn the volume up a bit" reuses the plan learned for "volume up". Only for plans
   that worked, still through Seema/confirm-once; exact match first, then the meaning match above a high floor. No new
   classifier or hand-written example lists.
2. **Instant acknowledgement for voice turns.** Extend `armFiller`: a pre-synthesized Kokoro ack at accept time, and
   a soft tone instead of (or before) "One moment". Changes felt speed only.
3. **`docs/LLM-CONTEXTS.md`** — one map of every LLM call (tier, trigger, deadline, cap, cache).
4. `"think":false` — only after measuring `eval_count` on the 30B tags shows a real saving.

## Not worth copying

- Whole-reply TTS (isair Piper) and its single-threaded serial pipeline: Vyom's clause streaming is already better.
- Vosk STT (Priler): it's Russian-first and weaker than what Vyom already runs.
- jarvis-mlx: stale.
- Ensemble/fuse paradigms (Archon): measured worse on both cost and accuracy.
- ethanplusai's Claude-Code-subscription brain: a different product shape (it drives coding sessions), and it relies on a paid cloud TTS (Fish Audio).

---

# Top-10 deep harvest (2026-10-12, second research pass)

Goal: read the **tools/plugins/implementation** of the 10 most-starred GitHub "jarvis" repos (not just READMEs) and
list every capability, then check each against Vyom's **89 registered tools** so only REAL gaps are proposed.

## The 10 (by stars, personal-assistant / agent relevant)

| Repo | ★ | Lang | What it is | Tooling shape |
|---|--:|---|---|---|
| microsoft/JARVIS (HuggingGPT) | 25k | Py | LLM plans → runs HF models | task-DAG; HF model zoo as "tools" |
| open-jarvis/OpenJarvis | 11k | Py/Rust | On-device personal AI | per-query model router; Apple FM |
| sukeesh/Jarvis | 3.7k | Py | Linux/macOS CLI assistant | **~180 plugins** (one file each) |
| Priler/jarvis | 3k | Rust | Offline voice assistant | embedding intent + GLiNER slots; voice clips |
| isair/jarvis | 2k | Py | Private voice assistant (Ollama) | 2 tiers, tool-selection cache, llm_contexts map |
| kalliope-project/kalliope | 1.8k | Py | Assistant **framework** | **neurons** (modules) + **signals** (triggers) |
| GauravSingh9356/J.A.R.V.I.S | 1.4k | Py | Voice assistant | email/news/wiki/weather/yt/maps, 2 voices |
| kishanrajput23/Desktop-Voice | 1k | Py | Desktop voice assistant | bilingual FR/EN, system control, screenshot, notes |
| ethanplusai/jarvis | 0.9k | Py | Voice front-end for Claude Code | one warm brain, sentence TTS |
| danilofalcao/jarvis | 0.65k | Py | AI **coding** assistant | web terminal (xterm.js), file-attach OCR, multi-model |
| AlexandreSajus/JARVIS | 0.53k | Py | Voice→LLM→speech web UI | Deepgram + GPT + ElevenLabs + Taipy |
| Melissa-AI/Melissa-Core | 0.5k | Py | Cross-OS assistant | espeak/Ivona TTS; basic |

(Excluded as off-topic: jev-chat (chat-reply judge), zouhir (webpack dashboard), ascending-llc (enterprise MCP
registry), LYL1015/JarvisArt+Hub (image-edit research), ctaylo21 (vim dotfiles), mwenge/defender (a 1981 game),
lkuza2 (a Java speech API lib).)

## Capability → does Vyom already have it?

Vyom's 89 tools already cover the overwhelming majority. Checked against the registry:

| Capability (seen in the repos) | Vyom today |
|---|---|
| weather, maps/geo, news, wikipedia | ✅ `weather`, `maps`, `web.search`/`web.fetch` |
| email send + read | ✅ `notify.send`/email, `mail.read` |
| play music / YouTube | ✅ `music`, `youtube.play` |
| stocks / crypto | ✅ `finance` (quotes) |
| translate / detect language | ✅ `translate` |
| notes, reminders, tasks, routines, schedule, timers | ✅ `notes`, `reminders` (Kaal), `schedule`, `watch` |
| screenshot / screen read | ✅ `screenshot`, `screen.read`, `ocr` |
| system control (volume/brightness/shutdown/battery/perf) | ✅ `mac`, `sys.stat` |
| file manage / organise / find / grep | ✅ `fs.*` (read/write/edit/find/grep/list/move/mkdir/delete) |
| PDF / Word / Excel / PPT read, OCR attachments | ✅ `pdf`, `doc.create`, `image.look`/`ocr` |
| image/video edit: crop/resize/rotate/trim/convert/frame | ✅ `media.edit` (ffmpeg) |
| hash / cipher / crypto | ✅ `crypto.encrypt`/`decrypt` |
| shell / terminal / python | ✅ `shell.run`, `console.run`, `py.run` |
| HTTP / websocket / TLS / link check | ✅ `http.request`, `ws`, `tls`, `link.check` |
| Apple Shortcuts / HomeKit scenes | ✅ `shortcuts` (can trigger HomeKit) |
| generic file download | ✅ `download` |
| speech transcription | ✅ `media.transcribe` |
| **DAG task planning** (HuggingGPT) | ✅ `Yukti.waves` |
| **per-query model routing / one-pick** (OpenJarvis) | ✅ `CloudPicker`/`AiRouter`/`Ai` tiers |
| **embedding intent match** (Priler) | ✅ `Vichar` + opt-in PlanCache paraphrase reuse |
| **llm-call map** (isair) | ✅ `docs/LLM-CONTEXTS.md` |
| **sentence/clause TTS + barge-in** (ethanplus) | ✅ `VoiceOutput` livePump + SmartTurn |
| **code-assistant file attach / multi-model** (danilofalcao) | ✅ `code`, `gh.*`, DocText, multi-provider |

**Capabilities Vyom has that NONE of the 10 do:** desktop computer-use (`desktop.see/act/commit` via cua), self
build/train (`self.compile`/`self.train`/`self.dataset`), an MCP client (`mcp.call`/`mcp.list`), GitHub PR tools
(`gh.pr`/`gh.read`), checkpoint/rewind (`checkpoint`/`timeline`), semantic memory + a learning loop, people/WhatsApp
context, loadable skills, SQL, doc generation. **Vyom is already broader than every repo on this list.**

## The genuine gaps (small, verified absent)

| # | Gap | Seen in | Vyom today | Cost / caveat |
|---|---|---|---|---|
| G1 | **Unit + currency conversion** (deterministic) | sukeesh `*_conv`, `currency_conv` | `finance` = stock quotes only; conversions fall to the model (not reliable/offline) | unit = pure offline math (no dep); currency = one keyless FX API (network) + offline fallback |
| G2 | **QR generate / decode** | sukeesh `qr_generator` | only via `shortcuts` (Apple) | needs `qrencode`/a lib (**install → ask**) or a keyless web API; decode needs a lib |
| G3 | **YouTube / media download** (save, extract audio) | GauravSingh, sukeesh | `youtube.play` plays; `download` is generic files | needs `yt-dlp` (**install → ask**) |
| G4 | **Webcam / camera capture** | sukeesh `camera` | `screenshot`/`screen.read` only | needs camera **permission grant** + `imagesnap`/AVFoundation |
| G5 | **Network diagnostics one-shots** (speedtest, dns, host/website status) | sukeesh `speed_test`, `dns_lookup`, `website_status` | doable via `shell.run`; no one-shot tool | shell-based, no dep |
| G6 | **Smart-home / IoT** (Hue, MQTT, yeelight) | sukeesh `yeelight`, kalliope `mqtt_publisher` | only via `shortcuts`/HomeKit | native MQTT/Hue = new dep |

## Architectural ideas worth stealing (not tools)

- **kalliope signals** — a trigger fires an action on an *event*: a cron time, an **MQTT message**, or a
  **geolocation** enter/leave. Vyom has `schedule`/`watch` (time + file), but no location/MQTT trigger. A "when X,
  do Y" rule layer on top of the existing Scheduler would be the clean home for it.
- **sukeesh plugin economy** — ~180 single-file plugins with a `create_plugin` scaffold + auto-discovery. Vyom's
  `PluginLoader` (Phase 1) + `tool.create` already do this; a curated in-repo catalog + a `jarvis_tour`-style
  "what can you do?" listing is the lightweight win.
- **danilofalcao web terminal** — a live xterm.js pane with streaming output. Vyom has `console.run` + the HUD; a
  real interactive terminal pane is a UI feature if ever wanted.
- **neurotransmitter dialog branching** (kalliope) — an explicit yes/no dialog FSM. Vyom's `Conversation` + `Iccha`
  offers already cover this; a formal FSM is likely not worth it.

## Recommendation (ranked, honest)

The breadth race is won — these repos surface only a few small convenience tools. Best value, lowest risk first:
1. **G1 unit/currency convert** — most-used, offline unit math + keyless FX, no install, deterministic. Build first.
2. **G5 network one-shots** — thin wrappers over shell, no install, genuinely handy.
3. **G3 yt-dlp media download** and **G2 qrencode** — both need an install (your yes).
4. **G4 camera** — needs a macOS camera-permission grant (your action).
5. **The kalliope "when X do Y" trigger layer** — a real capability step, bigger; worth its own phase.
6. **G6 IoT** — only if you actually want Vyom driving smart-home gear natively (else `shortcuts` already does it).
