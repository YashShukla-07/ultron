# Vyom → JARVIS: Capability Roadmap

> **STATUS (implemented):** #1 agentic loop ✅ · #3 verification (partial: loop DONE-check + failure
> reflection) ✅ · #4 relevance-ranked memory/lessons retrieval ✅ · #5 session compaction (rolling
> summary) ✅ · #6 error-driven lessons ✅ · #7 sub-agent delegation (`agent.run`) ✅ · #9 subtask
> tracking ✅ · #10 `fs.edit` surgical editing ✅ · #11 code write→run→verify (loop + prompt) ✅ ·
> #12 live narration ✅ · #13 clarify-with-evidence ✅ · #14 authority scoping ✅ · #15 multi-source
> cross-check ✅ · #16 step/time budget ✅ · plus Gson cloud layer + optional Claude frontier driver.
>
> **SELF-LEARNING subsystem (new):** Vyom now learns from experience in five ways — reinforced
> **PlanCache** (successful plans promoted, failing remembered plans demoted/evicted), a **Playbook**
> of approaches that worked (fed into planning, the positive mirror of Lessons #6), **Manthan** — a
> background daemon that consolidates long-term memory while idle (merge/prune/de-dupe + fold in
> habits), **Habits** (recurring goals + time-of-day become durable facts), and **semantic memory**
> (#4 upgraded: local nomic-embed-text vectors + cosine recall, with lexical fallback). Each is a
> no-op when offline / model-absent, never blocks a turn, and is gated by the unit suite (`Tests`).
>
> **MIND-COMPLETION faculties (new):** three gaps in the cognitive architecture, now closed — **Kaal**
> (काल · prospective memory: a "remind me … when" intention is parsed deterministically, persisted, and
> fired by a low-priority daemon on the Manthan/Prahari contract), **Dharma** (धर्म · conscience: weighs a
> proposed action against Atma's values — honesty / loyalty / humility — and surfaces the tension rather
> than swallowing it; it names, it never blocks, the Gate stays the hard stop), and **Iccha** (इच्छा ·
> will, in its safe form: the reactive→proactive lean — Vyom forms a wish about the useful next step and
> OFFERS it, phrased as a question; he never acts on his own initiative, Yash's yes is what runs it). All
> three are pure/deterministic (no model call, no latency), Dharma/Iccha static, Kaal persisted atomically,
> and each is gated by the unit suite.
>
> **RESILIENCE (new):** **multi-key rotation** — a provider can be given several keys (`MISTRAL_API_KEY`,
> `MISTRAL_API_KEY2`, … up to `…40` — stack the most on the expert/important providers); on a 429 the model
> rotates to the next key and RETRIES immediately, and
> only benches (cools down) when EVERY key is throttled. One key = unchanged behaviour. This multiplies the
> free quota for the same model and is the fix for the 429 thrash seen in strict testing. Lives in
> `CloudModel` (`ask`/`askStream` loop over `keys()`), validated by a rotation probe.
>
> **Deferred (with reason):** #2 native function-calling — a hot-path rewrite that needs live API
> testing to avoid regressions; with the Gson layer + frontier-driver option the text tool format is
> already reliable, so this is a refinement, not a blocker. #8 parallel tool calls — concurrent
> execution of side-effecting Mac tools (screen/app/shell) is unsafe for marginal gain and needs
> per-tool thread-safety review; the sequential loop is the correct default for this app.


> **FRONTIER GAPS CLOSED (this session):** a fresh gap-analysis vs. 2026 top agents surfaced capabilities
> Vyom still lacked; two are now built, tested, and live-verified:
> - **Checkpoint / rewind** (`checkpoint` tool + `Checkpoints` + a `WorkflowEngine` hook): the engine
>   automatically snapshots a file's bytes just before any `fs.write`/`fs.edit`/`fs.delete`/`fs.move`, and
>   `checkpoint op=list|diff|restore` rolls a wrong change back (a fresh-file create is undone by deleting it).
>   Bounded store under `<workspace>/checkpoints/`, restore is sandbox-scoped via `FileAccess`, delegated
>   sub-agents share the same undo net. Gated by `Tests.checkpoints_snapshotAndRestore`.
> - **Code intelligence** (`code` tool): `op=map` prints a repo map (every source file's types + functions);
>   `op=find symbol=X` jumps to where X is defined and samples its uses. Heuristic, multi-language, read-only.
>   Gated by `Tests.code_mapAndFind` and live-verified on Vyom's own source.
> - **Observability / eval** (`journal` tool): `op=list` recent runs + outcomes, `op=show id=` one run's full
>   step trace, `op=stats` completion/failure rates and busiest tools across all runs. Reads the existing
>   per-run `Journal` logs. Gated by `Tests.journal_readsRunsAndStats`.
> - **Media-file transcription** (`media.transcribe` tool): audio OR video file → text, reusing the existing
>   STT stack — Groq Whisper online (auto language, many formats), ffmpeg + local whisper.cpp offline; honest
>   message when neither is available. Gated by `Tests.transcribe_wiringAndGuards`.
> - **Computer-use** (`input` tool): coordinate mouse/keyboard control (click/doubleclick/rightclick/move/
>   drag/type/key) via `cliclick`, gated (WRITE) and paired with `screen.read` to find where to act; honest
>   install/permission messages. Gated by `Tests.input_wiringAndGuards` (failure paths only — never a real click).
> - **Clipboard** (`clip` tool): `op=paste` reads the clipboard, `op=copy text=` writes it (pbcopy/pbpaste).
>   The everyday person↔tool hand-off channel Vyom had no access to. Gated by `Tests.clipboard_roundTrip`
>   (a real round-trip that saves + restores the user's clipboard).
> - **Web download** (`download` tool): save a URL (PDF/zip/dataset/…) to a file, routed through Kavach's
>   SSRF-guarded, size-capped browse path; WRITE-gated, writes inside an allowed folder only. Gated by
>   `Tests.download_guards` (deterministic guards, no network in tests).
> - **Screenshot** (`screenshot` tool): capture the screen (or a region) to a PNG file via `screencapture`
>   — distinct from `screen.read` which describes the screen. WRITE-gated, writes inside an allowed folder.
> - **Apple Reminders** (`reminders` tool): create/list system reminders that sync to iPhone via iCloud
>   (locale-safe date build, like `calendar`) — the synced "put it on my list", distinct from in-process Kaal.
>   Both gated by `Tests.screenshot_and_reminders_guards`.
> - **Latent fix uncovered on the way:** `AiPlanner.parse()` gated planner output against a stale hardcoded
>   `KNOWN_TOOLS` set, silently dropping ~27 registered tools (git, email, backup, calendar, checkpoint, code, …).
>   It now also accepts any tool actually in the `Registry`, so every catalogued tool is reachable from a plan.
>
> Every one of the above is fully wired into the live path and unit-gated (580 tests passing) — no dead
> scaffolding. Dependency-gated tools (transcribe, input) degrade with an honest message, never a silent stub.
>
> - **Native tool-calling — now live as a SAFE fallback:** `tryNativePlan()` (previously built+tested but
>   deliberately never called) is now wired as the LAST-RESORT rung in `AiPlanner.plan()`. It fires only after
>   the tuned text planner fails to produce any valid plan, so it can't regress the primary path or the
>   compound-goal synthesis — a single schema-validated `tool_call` beats dumping the goal into a bare `ask`.
>
> - **Self-authored tools — BUILT, defence-in-depth** (`tool.create`, `SelfTool`, `SelfToolLoader`): Vyom can
>   author a new tool for himself at runtime and use it the same session. Because a self-tool runs via `sh -c`,
>   the safety contract is enforced at BOTH create and load: (1) plain lowercase name, no dots, can't shadow a
>   core tool; (2) the executable must be in a conservative read-only allowlist (`SelfTool.SAFE_CMDS` — no
>   awk/sed/find/interpreters/network/fs-mutation/privilege); (3) no shell plumbing at all (`; | & $ \` < > \ ( )`
>   and newlines rejected — one command only); (4) denylist of dangerous words + secret paths; (5) placeholders
>   must stand alone; (6) every arg VALUE is POSIX single-quote escaped at run time → inert data, proven by a
>   real end-to-end injection test that shows `; touch <sentinel>` never fires; (7) arg values naming a secret
>   path are refused; (8) risk floored to WRITE so every use is gated, and `tool.create` itself is DANGEROUS so
>   the user approves the new capability. 24 safety checks in `Tests.selfTool_safety`.
>
> **Still open (each needs live keys / hardware, so deferred honestly):** native tool-calling as the PRIMARY
> planner (needs the multi-`tool_call` design + live API A/B so it doesn't regress compound goals — the
> fallback above is the safe first step), and async/remote human-in-the-loop approval (needs a
> phone/notification channel; won't ship a dead stub).

Goal: make Vyom reason and act like a top-tier agent (Claude Code / GPT-5 Codex class).
This is a research-grounded gap analysis + concrete engine upgrades. Ranked by impact.

Sources mined: the leaked system prompts of Claude Code (opus-4.8), OpenAI Codex (gpt-5.6),
Cursor, Perplexity; plus 2026 agent-architecture literature (ReAct / Plan-and-Execute /
Reflexion). Links at the bottom.

---

## Where Vyom is today (honest baseline)

- **Pattern:** one-shot **Plan-and-Execute**. `FastRouter`/`AiPlanner` emit a *fixed linear
  plan* of `tool | key=value` steps; `WorkflowEngine` runs them with `${n}` substitution.
- **Just added (this session):** self-correct on step failure (1 retry), reflect-on-failure
  into a human message, async auto-learn of stated preferences, grounded proactive hints,
  sharp-model planning, intent + contrastive + referent NLU rules, fresh-info web rule.
- **Tools:** fs read/write/find/move/delete, app open/close, shell (local/kali/phone), web
  search/fetch/open (Chromium), image gen/look, screen read, photo/video/youtube, console.run,
  link.check, clock.
- **Memory:** flat text list (`memory.txt`) + rolling 20-turn conversation.

## The core gap

Vyom **plans once and never looks back**. It substitutes earlier outputs into later steps but
never *reasons about a tool result to choose the next action*, never revises the plan mid-task
(except on hard failure), never verifies it actually succeeded. That single-shot nature is the
whole distance between "command runner" and "agent."

---

## TIER 1 — The core leap (this is what makes it feel like an agent)

| # | Capability | What a top agent does | Vyom gap | Engine upgrade | Effort |
|---|-----------|----------------------|----------|----------------|--------|
| 1 | **Agentic loop (ReAct + replanning)** | Think → act → **observe result** → decide next → repeat until done. Revises approach based on what tools return. | One-shot; no observe/rethink. | Replace `WorkflowEngine.run(plan)` with an **iterate loop**: run one step, feed its real output back to the planner, ask "next action / revise / done?", cap at ~6–8 iterations + a token budget. Keep Plan-and-Execute as the *first* plan, then loop. | High |
| 2 | **Native structured tool-calling** | Uses the model's function-calling / JSON tool API — reliable, schema-validated. | Fragile hand-parsed `tool \| key=value` text; small models mis-format. | For cloud models, send tools as JSON schemas and parse tool-call objects. Keep the text parser as the local-model fallback. Biggest *reliability* win. | Med |
| 3 | **Success self-verification (Reflexion)** | After acting, checks "did this satisfy the goal?" and iterates if not. | Only reflects on *failure*; a wrong-but-"successful" result passes silently. | Add a cheap verify pass on completion (sharp model): goal + what happened → OK / needs-more. If needs-more, loop (Tier 1.1). Cap iterations (returns diminish after 2–3). | Med |

## TIER 2 — Memory & context (so it knows and remembers like an agent)

| # | Capability | What a top agent does | Vyom gap | Engine upgrade | Effort |
|---|-----------|----------------------|----------|----------------|--------|
| 4 | **Semantic / RAG memory** | Retrieves *relevant* memories/notes/files by meaning before acting. | Dumps the whole flat list into every prompt; won't scale. | Embed memories (+ optional notes/recent files) locally; retrieve top-k by cosine similarity for the prompt. A small local embedding model or a cloud embed endpoint. | Med |
| 5 | **Context compaction** | Summarizes long sessions so it stays coherent over many turns. | Hard 20-turn window; older context just falls off. | Rolling summary: when the window fills, summarize the oldest turns into a compact "so far" note kept in context. | Med |
| 6 | **Error-driven learning (lessons)** | Records *why* something failed and avoids repeating it. | Auto-learn covers preferences, not failures. | On a failed/recovered run, store a one-line "lesson" (what didn't work) and surface relevant lessons into future planning. Extends `maybeLearn`. | Low |

## TIER 3 — Capability breadth (so it can *do* more)

| # | Capability | What a top agent does | Vyom gap | Engine upgrade | Effort |
|---|-----------|----------------------|----------|----------------|--------|
| 7 | **Sub-agents / delegation** | Spawns a focused worker for a subtask (research, multi-file op) with its own tools. | Single planner does everything in one context. | A `spawn` tool that runs a scoped sub-plan for a subtask and returns a result. The four organs (Prahari/Kavach/Netra/Vaani) are a natural home. | High |
| 8 | **Parallel tool execution** | Runs independent tool calls at once. | Strictly sequential. | Detect independent steps (no `${n}` cross-refs) and run them on a small pool. | Low |
| 9 | **Todo / subtask tracking** | Decomposes a big goal into tracked subtasks, marks progress, reports. | No decomposition or tracking surface. | A task list the planner writes/updates; render it live in the HUD (perfect fit for the activity panel). | Med |
| 10 | **Real file editing (patch)** | Surgical edits (str-replace / apply_patch), not whole-file rewrite. | fs.write overwrites; risky for code. | An `fs.edit` tool doing exact-match replacement with a read-before-write guard. | Low |
| 11 | **Code execution + test loop** | Writes code, runs it, reads the error, fixes, repeats. | Can run shell but doesn't close the write→run→verify loop. | Wire console.run/shell into the Tier-1 loop as a verification step for code goals. | Med |
| 12 | **Streaming progress preambles** | Narrates what it's doing in real time. | Status logs exist but aren't in-voice progress. | Emit short in-voice "doing X now" lines per loop iteration to the HUD/voice. The HUD already has the surface. | Low |

## TIER 4 — Polish & safety rails

| # | Capability | Upgrade | Effort |
|---|-----------|---------|--------|
| 13 | **Clarify with evidence** | When clarifying, state the assumption + reasoning + what's missing (not a bare question). Upgrade the existing best-guess/clarify rule. | Low |
| 14 | **Authority scoping** | Confirm when an action is a *meaningful expansion* beyond implied intent (not just risk-tier). Extends Gate/Kavach. | Low |
| 15 | **Multi-source web synthesis** | Fetch 2–3 sources, cross-check, cite. Extends the current single-URL web flow. | Med |
| 16 | **Iteration caps + token budgets** | Hard caps on the agentic loop so it can't spin or burn quota. **Prerequisite for Tier 1.** | Low |

---

## Recommended build sequence

1. **#16 caps/budgets** (safety rail — do this *with* #1).
2. **#1 agentic loop** — the transformative change; everything else compounds on it.
3. **#2 native tool-calling** — reliability, removes the fragile text parser for cloud.
4. **#3 success verification** — closes the loop into Reflexion.
5. **#9 todo tracking + #12 preambles** — makes the loop *visible* in the HUD (huge JARVIS feel, low effort).
6. **#6 lessons + #4 RAG memory** — it starts to genuinely learn and remember.
7. Breadth: **#10 file edit, #8 parallel, #11 code loop, #7 sub-agents**.

After #1–#4 Vyom stops being a command router and starts being an agent that plans, acts,
watches what happens, corrects itself, and knows when it's actually done — the JARVIS core.

## Sources
- [Claude Code opus-4.8 system prompt (leak)](https://github.com/asgeirtj/system_prompts_leaks)
- [OpenAI Codex gpt-5.6 system prompt (leak)](https://github.com/asgeirtj/system_prompts_leaks)
- [LLM Agent Architectures in 2026 — futureagi](https://futureagi.com/blog/llm-agent-architectures-core-components/)
- [ReAct, Plan-and-Execute, or Reflection — dev.to](https://dev.to/gabrielanhaia/react-plan-and-execute-or-reflection-the-three-agent-patterns-every-engineer-needs-in-2026-355p)
- [Agentic Design Patterns 2026 — SitePoint](https://www.sitepoint.com/the-definitive-guide-to-agentic-design-patterns-in-2026/)
- [Secure Plan-then-Execute (arXiv 2509.08646)](https://arxiv.org/pdf/2509.08646)
