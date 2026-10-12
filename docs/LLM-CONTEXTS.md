# Vyom — LLM-call map

Every distinct model call Vyom can make on a turn: its tier, what triggers it, the deadline, the output cap, and
whether its prompt prefix is cached. This is the reference for finding calls that aren't needed (isair's
`llm_contexts.md` idea). **Keep it current in every PR that adds, removes, or re-tiers a model call.**

Two ground rules the map reflects:
- **Online = cloud only.** When the cloud is the primary brain, no local chat model is loaded (only `nomic-embed`
  stays resident for memory search). See `docs/latency-baseline.md` §A1.1.
- **Offline, one heavy model at a time.** A HEAVY local model (the ~13 GB 30B) is never co-resident with another;
  `OllamaModels.oneHeavyBefore` unloads our small models first. See `docs/LIFECYCLE.md`.

## Thinking is already off everywhere (why there is no `"think":false`)

The local models never burn tokens on a visible reasoning monologue, so no request sets `"think":false`:
- The fast **3B** (`vyom-fast-trained:3b…`) and **`qwen2.5:7b`** are non-thinking models (ChatML template, no
  `<think>` tags).
- **`vyom-think:30b`** / `…:30b-chat` carry `/no_think` in their Modelfile SYSTEM (Qwen3's switch), and
  `AiRouter.stripThink` removes the empty `<think></think>` that remains.
- Every router/local call is also capped by `routerNumPredict` (2048), which bounds any runaway.

Adding `"think":false` would be redundant for these models and change nothing measurable. Revisit only if a future
local model defaults to thinking **and** ignores `/no_think`.

## The calls

Deadlines/caps are the code values on `feat/f1-powertrain`; flags in `()` override.

### Online (cloud primary)

| # | Call | Model(s), in order | Trigger | Deadline | Max out | Prefix cache |
|---|---|---|---|---|---|---|
| O1 | **Planner** (`AiPlanner`) | `claude-opus` → `claude-sonnet` → `groq` → OpenRouter/Gemini bench (`CloudPicker.planOrder`), first valid plan wins | any non-reflex, non-cached turn; skipped on reflex/fast/cache/attach | 30 s (90 s Anthropic) | 4096 (1024 non-Anthropic) | yes — stable persona head + `cache_control` (Anthropic), `PromptCache` prefix |
| O2 | **Answer** (`AiRouter.askCloudsRaceStream`) | provider race, streamed; `CloudPicker` routes reasoning/math cues | every answered turn | idle-gap cap after headers | 4096 | yes (`PromptCache`) |
| O3 | **Triage re-check** (`Nirnay`) | best reachable cloud, else `qwen2.5:7b` | only when keyword triage is borderline and the turn is long enough | short | small | no |
| O4 | **Debate** (`Bodh`) | proposer→critic→chair across families | MEDIUM/HARD, EVC-gated; **skipped online when the panel is rate-limited** (`localDebateAllowed`) | per sub-call | per sub-call | partial |
| O5 | **Verify** (`Samiksha`) | one judge model | EVC-gated; forces a web lookup on a confident-unbacked answer | short | small | judge prompt cached |
| O6 | **Replan / nextAction** (`AiPlanner`) | same bench as O1, lean catalog | agentic follow-up only | as O1 | as O1 | lean prefix |

### Offline (local primary, or brain pinned LOCAL)

| # | Call | Model | Trigger | Deadline | Max out | num_ctx |
|---|---|---|---|---|---|---|
| L1 | **Fast answer** (`Ai` SIMPLE) | `vyom-fast-trained:3b` (`VYOM_FAST_OLLAMA_MODEL`) → `vyom-fast:3b` → `qwen2.5:7b` | greetings / short chat | first-token + stall budget | 384 (SIMPLE cap) | 8192 |
| L2 | **Normal answer** (`Ai` NORMAL) | `qwen2.5:7b` | ordinary questions | stall budget | −1 | 8192 |
| L3 | **Code** (`Ai` CODE) | `vyom-code:7b` → `vyom-think:30b` → `qwen2.5:7b` | code turns | stall budget | −1 | 8192 |
| L4 | **Complex answer / planner** (`Ai`/`AiPlanner` COMPLEX) | `vyom-think:30b` → `qwen2.5:7b` | hard reasoning, offline planning | `VYOM_OLLAMA_HEAVY_TIMEOUT_MS` (8 min) first-token; stall budget | −1 | 8192 |
| L5 | **Triage** (`Nirnay`) | `qwen2.5:7b` | borderline keyword triage | 3 min first-token | 2048 | 8192 |
| L6 | **Debate chair / judge** (`Bodh`, `Samiksha`) | `vyom-think:30b` (`VYOM_LOCAL_CHAIR_MODEL` → `…:30b-chat`) | offline MEDIUM/HARD, EVC-gated | heavy budget | 2048 | 8192 |
| L7 | **Embeddings** (`Embeddings`) | `nomic-embed-text` | memory search, semantic gates, plan-cache paraphrase match | 20 s | — | — |
| L8 | **Vision** (`VisionTool`/`Netra`) | local vision model (`think:false`), cloud fallback | `image.look` / `screen.read` | per call | tier | 8192 |

### No-model fast paths (no LLM at all)

- **`FastRouter`** reflexes: clock, power/interoception, `app.open`, `youtube.play`, screen read, etc.
- **`PlanCache`** (`route=cache`): a remembered plan replays instantly; exact goal text, plus an **opt-in** meaning
  match (`VYOM_PLANCACHE_SEMANTIC`, guarded by `argsCovered`).
- **`Pratibha`**: an exact-answer reflex before any thinking.

## Known redundant / deferred (kept here so they stay visible)

- The rotted free cloud bench (5 planner/Bodh slots 404/402, judges 429) is skipped once by `VYOM_ONLINE_FASTFAIL`,
  not paid per turn.
- The agentic **replan can still 413 on groq** on a very long multi-tool goal — extend the lean catalog's reach on
  `nextAction`/`recoverStep`. (`docs/latency-baseline.md` "What ships, what's deferred".)
