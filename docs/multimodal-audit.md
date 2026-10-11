# B0 — Multimodal surface audit (measure-first)

> **Scope.** Track B, Phase B0 of `docs/SPEED-AND-MULTIMODAL-ROADMAP.md`. **Audit only — no fixes** (fixes are B1/B2).
> Every pass/fail below was **reproduced on the unchanged `feat/f1-powertrain` HEAD** (`4a72e42`), driving the real
> compiled tool classes (`build/classes`) with the live keys in `runtime/vyom-workspace/keys.env`
> (`VYOM_ENV_FILE`). Generated test artifacts were deleted; nothing under `runtime/` was committed.

## Keys present (names only, from `keys.env`)
`GEMINI_API_KEY` ✓ · `OPENROUTER_API_KEY` ✓ · `GROQ_API_KEY` ✓ · `CF_API_KEY`+`CF_ACCOUNT_ID` ✓ · `HF_API_KEY` ✓ ·
`NVIDIA_API_KEY` ✓ · `MISTRAL_API_KEY` ✓ · `YOUTUBE_API_KEY` ✓. **No Anthropic key.** → **keyed Gemini vision is
available** (better than the free OpenRouter bench, which the runs below show is rotted).

## How the reproductions were run
A standalone driver (scratchpad, not committed) built `FileAccess` + `VisionTool` + `Netra(executor, null)` and the
other tool classes directly against `build/classes:lib/*:lib/jcef/*`, and a `FastRouter.fastPlan(goal)` probe checked
the input routing. Test image = a generated 600×300 PNG: a **red rectangle**, the text **"VYOM TEST 42"**, and a
**blue circle** — so a correct read is unambiguous.

---

## Capability matrix

| # | Capability | Works today? | How input is given | Reproduced result | Root cause of any gap |
|---|------------|--------------|--------------------|-------------------|-----------------------|
| 1 | **attach-image** (UI + / drag-drop) | ✅ **Yes** | UI folds the file into the goal as a trailing `\n\nAttached file(s):\n- /abs/path` block; `VyomEngine.attachmentPlan` (deterministic, **before** FastRouter/cache) routes an image → `image.look`, else → `fs.read`; the user's text before the block becomes the vision question (generic "what's in it" → `null` → thorough default). | `image.look` on the test PNG via **Gemini** → read **"VYOM TEST 42"** exactly + red rectangle + blue circle. `ok=true`, **4.5 s**. | — (this is the one reliable image-analysis input path) |
| 2 | **image path / URL typed in the goal** (analysis) | ❌ **No / unreliable** | Typed inline as prose, e.g. "analyse /x.jpg", "what does /x.jpg say", "analyse this image https://…png". | `FastRouter.fastPlan` probe: `"analyse /x.jpg"` → **null** (→ non-deterministic LLM planner); `"what does /x.jpg say"` → **`photo.show`** (display, *wrong*); `"look at /x.png and read the error"` → **`photo.show`** (*wrong*); `"describe the image at /x.png"` → **null**; URL cases → **null**. | **THE CULPRIT.** No deterministic typed-path/URL→`image.look` route; `photo.show`'s image-extension rule hijacks analysis intents to *display*; and `VisionTool.resolve()` accepts a **local path only** — it can't fetch a URL, so even a planner-chosen `image.look` fails on a URL without a `web.image`→`image.look` chain the planner isn't guaranteed to build. → **B1** |
| 3 | **screen.read** (live screen) | ✅ **Yes** (pipeline + honest grounding); live correctness gated on a macOS grant | "what's on my screen" / "read the error on my screen" | `FastRouter` routes **both** goals → `screen.read` deterministically. Live run: capture → Gemini → **honest** "the image is completely blank and dark grey" (**no fabrication**). `ok=true`, 4.7 s. | Capture was blank because a **terminal-launched `java` lacks the Screen Recording TCC grant** (it belongs to `Vyom.app`). In the packaged app with the grant it reads the real screen. Not a code bug — an environment/permission reality to verify live in **B4**. |
| 4 | **ocr** (offline text) | ✅ **Yes** | `path` (+ optional `lang`); on-device Apple Vision / tesseract, no key, no network | Apple Vision read **"VYOM TEST 42"** exactly. `ok=true`. | Minor: **56 s first-call warmup** (cold Apple Vision); fast thereafter. |
| 5 | **pdf** (read a PDF) | ✅ **Yes** | **`fs.read`** (ReadTool → `DocText` → **PDFBox**) extracts PDF/docx/xlsx/pptx text; an attached PDF → `attachmentPlan` → `fs.read`. The **`pdf` tool itself is structural only** (merge/split/info), *not* reading. | Code-verified: `ReadTool` description + `DocText.extract` PDFBox path; the attach path is the same `fs.read` the suite exercises. | — (naming trap: "read a PDF" is `fs.read`, not the `pdf` tool) |
| 6 | **image.generate** | ✅ **Yes** | `prompt` (+ optional `quality=best\|quick`); providers cloudflare → huggingface → pollinations (quick reorders pollinations first) | `quality=quick` → **pollinations** saved a jpg in **3.9 s**. `ok=true`. | — (CF + HF keys present as higher-quality options) |
| 7 | **photo.show** (display) | ✅ **Yes** (as display) | `query` = local name/path, an http(s) image URL, or a subject to find online; hands a `VYOM_VIEW <path>` marker to the UI | Route path code-verified; FastRouter sends image-ext / (photo-word + show-verb) here. | — as a *display* tool. Its image-ext rule is exactly what **steals typed analysis paths** (row 2); display itself needs the UI (live in B4). |
| 8 | **web.image / video.show** | ✅ **web.image Yes** | web.image: `query` → Wikipedia/Wikimedia, downloads + returns a local path for `image.look`. video.show: local/web video in the HUD. | web.image: downloaded an **Eiffel Tower** photo from Wikipedia, local path returned, **14 s**, `ok=true`. video.show = UI-bound (code-verified). | — |
| 9 | **voice-in** (mic / audio file) | ⚠️ **Code-verified, deferred to B4** | Live mic via `Vaani`/`VaaniEar` (capture/VAD/wake/barge-in) → STT pool **[groq Whisper (keyed ✓), ~/vyom-ear sidecar (optional), whisper.cpp (optional)]**; files via `media.transcribe` (Groq online / whisper.cpp offline). | Not headless-reproducible (needs mic + daemons). Groq key present → online STT/transcribe available. | Needs mic + optional sidecars; **live battery in B4**. |
| 10 | **voice-out** (TTS) | ⚠️ **Code-verified, deferred to B4** | `Vaani` TTS pool **[kokoro daemon, piper, espeak]** | Not headless-reproducible (needs the Kokoro daemon/venv). | Needs the TTS daemon; **live battery in B4**. |

---

## Vision-pool reliability (observed live, every call)
On each live vision/screen call the **free OpenRouter bench threw junk** — `404` from `openrouter.ai` and repeated
`429` rate-limits — while **keyed Gemini (`gemini-3.6-flash`) won every race and carried the answer.** Netra's design
already absorbs this: it keeps `gemini` in the race even when Prahari marks it degraded, and
`Netra.isRealDescription()` rejects a free model's fast junk/refusal so it can't beat Gemini's real (slower) answer.
**Conclusion: the free bench is rotted; the `GEMINI_API_KEY` is what makes vision reliable** — exactly as the roadmap
suspected. (→ B2: prefer a keyed frontier/fast VLM, keep the honest "couldn't read that" when all fail.)

## Named real gaps (for B1/B2/B4)
1. **GAP 1 — the input path (THE CULPRIT, confirmed).** A typed image **path or URL for *analysis*** has no
   deterministic route to `image.look`: it either falls to the non-deterministic LLM planner or is **mis-routed to
   `photo.show` (display, not analysis)**, and `image.look` can't fetch a URL at all. Only the **UI attachment block**
   reaches `image.look` reliably. → **B1** (frictionless image input: accept a bare path/URL for analysis, fetch URLs
   natively, honest ask when no image).
2. **GAP 2 — free-vision-bench rot.** Free OpenRouter vision models return `404`/`429` live; reliability rests
   entirely on the Gemini key. → **B2** (prefer keyed frontier VLM, document the key, keep junk-rejection + honest
   failure — already partly in place).
3. **GAP 3 — screen.read permission.** Correct live reads need the app's Screen Recording grant; the fallback
   **honestly degrades (no fabrication)**, which is the right behaviour. Environment reality, not a code bug — verify
   live in **B4**.
4. **Minor** — `ocr` pays a ~56 s cold Apple-Vision warmup on first call.

## Verdict
**Image understanding, OCR, generation, web-image, and PDF-text reading all work today** (reproduced live where
possible; keyed Gemini carries vision despite a rotted free bench). **The one firing defect is the input path for
typed image analysis — the suspected culprit is confirmed.** Voice in/out and `media.transcribe` are code-verified
and keyed (Groq) but need a mic/daemons, so their live battery is deferred to **B4**. No fixes were made.

---

# B2 — Top-tier vision + reliability (2026-10-10)

> Closes **GAP 2** above (vision rested entirely on the Gemini key). Every provider row below was verified **live** on two
> real generated images — `test.jpg` (600×300: red rectangle, blue circle, "VYOM TEST 42") and `big.jpg` (2400×1600:
> green rectangle, yellow triangle, "INVOICE #7731 TOTAL $482.19") — through the real `VisionTool → Netra →
> callModel` code path with the keys in `runtime/vyom-workspace/keys.env`. Nothing under `runtime/` was committed.

## The live finding that makes B2 matter
During this phase the Gemini key's vision model **ran out of quota**: `gemini-3.6-flash` → `429`
`GenerateRequestsPerDayPerProjectPerModel-FreeTier`, **limit 20 requests/day per model**, `retryDelay` ≈ 12 h. Before
B2, every look after the 20th of the day fell to the rotted free bench (`404`/`429`) → "all vision models were
unavailable". With B2 the very same image was answered by **Pixtral** (fallback, 4.2 s) and then — once the Gemini eye
learned to rotate models — by **Gemini again** via `gemini-3.8-flash`, which has its own daily quota on the same key.

## Netra pool (tiered, best first)
| Tier | Eye (tag) | Provider / model | Key | Live result (test.jpg / big.jpg) |
|---|---|---|---|---|
| 1 PREFERRED | `gemini` | Gemini `gemini-3.6-flash` → `gemini-3.8-flash` → `gemini-3.5-flash-lite` (rotates on a per-model 429, rests the model for Google's `retryDelay`, capped 1 h) | `GEMINI_API_KEY` | 3.6-flash: **429 (daily quota spent)**; 3.8-flash: ✅ 5.5–7.2 s / ✅ 8.4 s (exact text, shapes, positions); 3.5-flash-lite ✅ 2.0 s (raw probe) |
| 2 keyed | `pixtral` | Mistral `pixtral-12b-2409` | `MISTRAL_API_KEY` | ✅ 2.7 s / ✅ 4.5 s — exact text both |
| 2 keyed | `cf-mistral-vl` | Cloudflare `@cf/mistralai/mistral-small-3.1-24b-instruct` | `CF_API_KEY`+`CF_ACCOUNT_ID` | ✅ 7.0 s / ✅ 10.6 s — exact text, correct positions |
| 2 keyed | `nv-llama-3.2-11b-vision` | NVIDIA NIM `meta/llama-3.2-11b-vision-instruct` | `NVIDIA_API_KEY` | ✅ 6.6 s / ✅ 16.6 s — exact text (big image auto-fitted under NIM's ~180 KB inline cap) |
| 2 keyed | `cf-llama4-scout` | Cloudflare `@cf/meta/llama-4-scout-17b-16e-instruct` | `CF_API_KEY` | ✅ 5.4 s / ✅ 7.3 s — exact text (one spatial slip: circle "top-right") |
| 3 free | OpenRouter `:free` bench | `dots-3-note-preview`, `nemotron-3-nano-omni`, `gemma-4-31b/26b` | `OPENROUTER_API_KEY` | dots ✅ 5.4 s, omni ✅ 15.3 s, both gemmas `429` upstream. **Dropped:** `nemotron-nano-12b-v2-vl` and `openrouter/free` (hard `404`, "no endpoints support image input") |
| offline | `local` | Ollama `qwen3-vl:4b` (see below) | none | ✅ correct offline reads (see local section) |

**Tried and dropped on these key tiers (honest):** NVIDIA `llama-3.2-90b-vision` (timed out at 120 s),
`llama-4-maverick`, `phi-4-multimodal`, `nemotron-nano-vl-8b` (all `410` end-of-life); Mistral `pixtral-large-latest` /
`-2411` (`400` invalid model on this tier), `mistral-small/medium-latest` (vision-capable but `429` on every probe);
Cloudflare `llama-3.2-11b-vision` (`403` — requires submitting a licence "agree" prompt; **not accepted on the user's
behalf** — send `agree` once yourself to unlock it), `gemma-3-12b-it` (`403` account not allowed), `llava-1.5-7b-hf`
(native `/ai/run` only — no content via the chat endpoint).

## How the race works now (`src/ai/Netra.java`)
- **Tiers, not a flat race.** Tier 1 (Gemini) runs alone; tier 2 (keyed) fires **at once if tier 1 fails** or after the
  **hedge** (`VYOM_VISION_HEDGE_MS`, default 8 s) if it stalls — a stalled Gemini can still win if it lands first. Tier 3
  (free bench) only after tier 2. So a weaker/free model can **never pre-empt** a healthy Gemini or a keyed answer
  (before B2 the free bench raced Gemini from t=0).
- **Junk/refusal rejection unchanged** (`isRealDescription`); a loser cut off after the win is **not** counted as a failure.
- **Health-aware:** a keyed eye is skipped while its `CloudModel` is in a 429 cooldown or hard-4xx bench, while Prahari
  says DOWN, or after **2 consecutive failures** (Netra benches it 2 min). Gemini is never benched (B0's false-DEGRADED fix
  kept); its models rest individually on a 429 instead.
- **online = cloud, offline = local** (same rule as text): `VyomCore` wires `router.online() && router.cloudEnabled()`.
  Offline or Brain pinned LOCAL → **only** the local VLM (zero cloud calls). Online → cloud tiers only; the local VLM is
  used online only if **no** cloud eye is usable at all, or with `VYOM_VISION_LOCAL_FALLBACK=1`.
- **Honest failure:** all eyes fail → on-device OCR text if any (labelled "text only"), else
  *"I couldn't read that image — every vision model (cloud and local) was unavailable or gave no real description, so I
  won't guess at it."* Never a fabricated description.

## Flags (all reversible; defaults = B2 behaviour)
| Flag | Default | Effect |
|---|---|---|
| `VYOM_VISION_KEYED` | on | `0` drops the keyed tier (back to Gemini + free bench) |
| `VYOM_VISION_HEDGE_MS` | 8000 | per-tier head start; `0` = every tier at once (the old flat race) |
| `VYOM_VISION_GEMINI_MODELS` | `gemini-3.6-flash,gemini-3.8-flash,gemini-3.5-flash-lite` | the Gemini eye's model rotation |
| `VYOM_VISION_LOCAL` | on | `0` disables the local VLM |
| `VYOM_VISION_LOCAL_MODEL` | `qwen3-vl:4b` | the Ollama vision model |
| `VYOM_VISION_LOCAL_FALLBACK` | off | `1` also tries the local VLM online after every cloud eye failed |
| `VYOM_VISION_LOCAL_TIMEOUT_MS` | 150000 | race budget when the local VLM is in play |
| `VYOM_VISION_LOCAL_KEEPALIVE` | `2m` | how long Ollama keeps the VLM resident after a look |

## Which key upgrades quality
1. **A paid / higher-tier `GEMINI_API_KEY`** — the single biggest lever: lifts the 20/day/model free cap that is the
   *real* reason vision fell over. (Add `GEMINI_API_KEY2…` for more free quota; `CloudModel` already rotates numbered keys
   for text — the vision path uses the primary key.)
2. `MISTRAL_API_KEY` — Pixtral is the fastest fallback (1.3–4.5 s) and read every test exactly.
3. `CF_API_KEY` — Mistral-Small-3.1 on Workers AI is the most spatially accurate fallback; sending `agree` once to
   `@cf/meta/llama-3.2-11b-vision-instruct` would add another.
4. `NVIDIA_API_KEY` — reliable, slower on large frames.

## Local offline VLM — `qwen3-vl:4b` (Ollama)
- **Pulled:** `ollama pull qwen3-vl:4b` — 4.4 B params, Q4_K_M, **3.3 GB on disk**, **≈4.3 GB resident** (all on GPU, ctx 8192).
  Released after `VYOM_VISION_LOCAL_KEEPALIVE` (default 2 min) so it never sits in RAM between looks.
- **Live (offline mode, zero cloud calls):** read both images correctly — "VYOM TEST 42" + red rectangle + blue circle;
  "INVOICE #7731 TOTAL $482.19" + green rectangle + yellow triangle.
- **Honest caveat — it is slow on this M3/16 GB:** ~100 s per look with the thorough default question (image prefill
  ≈43 tok/s, generation ≈10 tok/s in this Ollama 0.32.5 build). Hence `think:false`, a 768-token reply cap, a 1024-px
  frame, and a 150 s race budget when local is the eye. It is the *offline* guarantee, not a fast path — online, the cloud
  tiers answer in 2–8 s. A smaller/faster local VLM (e.g. `qwen2.5vl:3b`) was not benchmarked in this phase; swap with
  `VYOM_VISION_LOCAL_MODEL` after pulling one.
- If the model isn't pulled (or Ollama is down) Netra skips the local eye and degrades honestly (OCR text, else
  "couldn't read that image").

---

# B3 — Multimodal chaining: see → reason → act / compare (2026-10-10)

> Vision worked and the hands worked; the **sequence** between them didn't. Every row below was reproduced on the
> unchanged router (`1eb9356`) with a probe over `FastRouter.fastPlan`, then fixed and proven by the deterministic
> driver `src/test/MultimodalB3Tests.java` (real router + `VisionChain` + `WorkflowEngine.runStep` + `Gate` + the
> Phase-13 `Sanchalan` forward model, with scripted eyes/hands so nothing touches the real screen or desktop).

## What was broken (reproduced on unchanged code)
| Goal | Before B3 | Defect |
|---|---|---|
| "read the error on my screen and fix it" (also "…? fix it", "can you fix the error on my screen", "…and dismiss it") | `[screen.read]` on the **fast path → no agentic loop** | the **act step was dropped**: Vyom described the error and stopped |
| "compare /a.png and /b.png" | `[photo.show(/a.png)]` | **display**, not compare; b dropped |
| "what's different between /a.png and /b.png" | `[image.look(/a.png)]` (question mangled) | **second image dropped**, no compare step |
| "compare /a.png to https://shop…/item" | LLM planner | non-deterministic |
| "compare this photo to the website's" (photo attached) | `[image.look(photo)]` | the website side never looked at, no compare step |
| two attached images + "what's different?" | `[image.look(x), image.look(y)]` | no compare step (only generic synthesis) |

## The fix — `src/ai/VisionChain.java` (pure + static), thin wiring elsewhere
1. **SEE → ACT.** A screen goal that also asks for an action (an *imperative* act clause — "and fix it", "? fix it",
   "can you dismiss…"; **not** "how do I fix…" (advice) or "what does the update dialog say" (a noun)) gets a
   deterministic **seed `[screen.read]`** with a see-focused question (quote the error word-for-word, name the app,
   list the controls) and the **agentic loop stays ON** (`VyomEngine.choosePlan` → `Planned.loopGoal`), with a loop
   goal naming the Kara route: `desktop.see app=<app>` → `desktop.act` (reversible) or `desktop.commit` (outward —
   asks first), or the file/code tools if the error is in code. The act step is still chosen by the planner **from
   what was actually seen** — never pre-baked.
2. **LOOK → COMPARE.** A compare ask over ≥2 sources (attachments, typed paths, image URLs, a web page) becomes
   `image.look × N` (a page = `web.shot show=false` then `image.look ${shot}`) **then one compare `ask`** over the real
   descriptions, which forbids inventing any detail neither description contains. Independent looks still run in
   parallel (U5). "Compare this photo…" with **no image given** → `image.look` with no path → the honest
   "attach one / give me a path" (B1's contract).
3. **Honest degradation.** `VisionChain.actGate` sits between the seed and the loop: if the B3 screen read failed or
   came back blank/unreadable (no Screen Recording grant, B0's "completely blank and dark grey", every eye down), the
   loop **never decides an action** — the turn ends with *"I couldn't actually make out your screen, so I haven't
   touched anything — I won't act on a guess."* + the concrete reason (the grant). A real read — even "I don't see any
   error" — is not gated (the loop decides). Compare: an unreadable image or no browser page → the dependent compare
   step is **skipped** (`dependsOnFailed`), so nothing is compared on a guess.
4. **Boundaries unchanged.** No change to `Kara`, `Sanchalan`, `Seema`, `Gate`, `DesktopSafety` or the desktop tools:
   `desktop.act` still refuses outward steps, `desktop.commit` is DANGEROUS (confirms every time, even after
   "always"), payments are never performed, both hands still execute through `Kara.perform` (forward model).
5. Small seams: `web.shot` gained an internal `show=false` knob (not advertised in `argNames`, so the planner
   catalog/prompt-cache prefix is byte-identical) — without it the capture's `VYOM_VIEW` marker would replace the
   turn's reply; `VisionTool.capturedPath` pulls the file out of a chained capture's output.

## Driver results (deterministic — `MultimodalB3Tests`, all green)
| Goal | Plan / trace |
|---|---|
| read the error on my screen and fix it | seed `screen.read` (see-question) → loop ON → trace **screen.read → desktop.see → desktop.act**; Gate asked once (WRITE only); `Sanchalan.samples(desktop.act)=1` |
| compare this photo to the website's (+ attached photo) | **image.look(photo) → web.shot(show=false) → image.look(${2}) → ask(${1}, ${3})** |
| compare /tmp/a.png to https://shop.example.com/item/42 | image.look(a) → web.shot(url) → image.look(${2}) → ask |
| what's different between /tmp/a.png and /tmp/b.png | image.look(a) ∥ image.look(b) → ask(${1}, ${2}) — compare runs over both real descriptions |
| outward fix (desktop.commit delete) | DENY → DECLINED, never ran; ALLOW_ALWAYS → still re-asked next time (3 asks / 2 runs) |
| blank / no-grant / all-eyes-down screen read | gate stops; **0 actions, 0 gate prompts**; no-grant reply names Screen Recording |
| one compare image unreadable / no browser page | compare step skipped — nothing compared on a guess |
| controls ("how do I fix…", "what's on my screen", "show /a.png", "what's in /a.png", "find similar photos", "compare iphone vs pixel photo quality", image+pdf attachments) | unchanged routes |

## Live planner check (scratch driver, not committed; real cloud `AiPlanner.nextAction`, 52 real tools, scripted screen reading)
- Finder alert *"The operation can't be completed because the item "report.pdf" is in use." [OK]* → `desktop.see app=Finder`
  → **`desktop.act click target=OK`** (WRITE, reversible) → (then investigates `fs.find report.pdf`).
- Mail alert *"The message could not be sent… [Try Again] [Send Later]"* → `desktop.see app=Mail` →
  **`desktop.commit click "Try Again"`** (DANGEROUS → confirms first), summary "resend the email after SMTP timeout".
- The user's brain pin (`runtime/vyom-workspace/brain.txt` = LOCAL) was not touched (scratch pin used).
- Observed, out of B3 scope: the planner sometimes leaves `params={}` on `desktop.act` instead of copying the element
  index from `desktop.see`; the cua driver then has to resolve the target by its label — a live-battery check for B4.

## Flags
| Flag | Default | Effect |
|---|---|---|
| `VYOM_VISION_CHAIN` | on | `0` → no see→act chain, no compare chain, no act gate: the pre-B3 routes exactly |

---

# B4 — SHIP TRACK B: live battery on REAL data (2026-10-10)

> The headless rows below were re-confirmed on the **built** classes (`build/classes:lib/*:lib/jcef/*`) with the live
> keys in `runtime/vyom-workspace/keys.env`, driving the real tool classes (`VisionTool`/`Netra`, `OcrTool`,
> `ReadTool`, `ImageTool`, `WebImageTool`, `FastRouter`) via the throwaway driver `src/test/B4Battery.java`
> (manual `main`, **not** in the suite). Generated artifacts were written to a temp dir under the project and
> deleted; nothing under `runtime/` was committed. Suite **2665/0** (= B3's count) before and after.

## The one fix this phase made — the LOCAL OFFLINE eye was truncating (closes the B2 open item)
B2 shipped `qwen3-vl:4b` as the offline eye but its live read was only spot-checked. B4 drove it through the real
`Netra.see` with the thorough **default** vision question and it **truncated mid-sentence** — the read stopped at
`"1. **Left Shape**: A"` (~95 chars), `done_reason=length`. Root cause (measured against Ollama 0.32.5 directly):
**`think:false` is NOT honoured for qwen3-vl in this build** — the model still emits ~800 tokens into a **separate
`thinking` field** (not inside `content`, so `stripThink` can't recover it), and with the old `num_predict:768` cap
the hidden reasoning starved the visible answer. Fix (`src/tools/VisionTool.java`, local path only, nothing cloud/UI):
raise the local budget to **`num_predict:2048`** (overridable with `VYOM_VISION_LOCAL_NUMPREDICT`). Re-measured:
`done_reason=stop`, the read completes in full. **No cloud/online behaviour changed; reversible; suite 2665/0.**

**LOCAL OFFLINE VLM proof (brain pinned LOCAL via `setCloudPrimary(()->false)` ⇒ `stages()=[[local]]`, ZERO cloud
calls), after the fix:**
```
local look (87.7 s) => (local:qwen3-vl:4b)
  "… plain white background … 1. Left Shape: a solid RED RECTANGLE on the left …
     2. Right Shape: a solid BLUE CIRCLE on the right … Text: black uppercase "VYOM TEST 42" … bold sans-serif."
```
- **Exact pull command:** `ollama pull qwen3-vl:4b`  (already pulled from B2; `ollama list` shows it)
- **RAM cost (measured live, `ollama ps` during the look):** **4.2 GB resident, 100% GPU, ctx 8192**; released after
  `VYOM_VISION_LOCAL_KEEPALIVE` (default 2 min). On disk 3.3 GB (Q4_K_M).
- **Speed:** ~66–92 s per offline look on this M3/16 GB (image prefill + ~1 000 generated tokens incl. the hidden
  reasoning). Offline is the **correctness guarantee, not the fast path** — online cloud eyes answer in 2–10 s.
- Swap a different local VLM with `VYOM_VISION_LOCAL_MODEL` after pulling it (e.g. `ollama pull qwen2.5vl:3b`).

## Headless battery — every row re-confirmed live (online, the full stack)
| Row | Input path | Result (live) |
|---|---|---|
| attach-image → `image.look` | typed file path (UI folds attachments the same way) | ✅ **Gemini** 4.6 s — white bg, red rectangle, blue circle, read correctly |
| **typed image URL** analysis (B1) | bare `https://…Eiffel…jpg` in `path` | ✅ Gemini hit its **daily 429**, **Pixtral** fallback answered in 9.6 s: *"the Eiffel Tower in Paris, France"* — B1 URL-fetch + B2 keyed fallback both firing |
| honest ask, **no image** (B1) | `question` only, no path/attach | ✅ *"I don't see an image to analyse — attach one … or give me a file path or an image URL"* — **never fabricated** |
| `ocr` (offline) | file path | ✅ on-device read **"VYOM TEST 42"** exactly |
| **pdf** read = `fs.read` | PDF path → DocText → PDFBox | ✅ extracted **"INVOICE #7731 TOTAL $482.19"** exactly |
| `image.generate` | prompt, quality=quick | ✅ pollinations saved a jpg |
| `web.image` | query "Eiffel Tower" | ✅ downloaded a real photo, local path returned (ready for `image.look`) |
| **routing** `FastRouter.fastPlan` (B1/B3, deterministic) | — | ✅ all correct ↓ |

**Routing (deterministic, all green):** `analyse <path>` → `[image.look]`; `what does <path> say` → `[image.look]`;
`describe the image at <url>` → `[image.look]`; `show <path>` → `[photo.show]` (display unchanged); `read the error on
my screen and fix it` → `[screen.read]` (B3 SEE→ACT seed, loop stays on); `compare /a and /b` and `what's different
between /a and /b` → `[image.look, image.look, ask]` (B3 LOOK→COMPARE); and the non-hijack guards hold —
`what is the capital of france` → `[ask]`, `read main.py` → `[fs.find, fs.read]`, `what's on my screen` →
`[screen.read]`.

## Which keys / models / grants upgrade each capability
| Capability | Works with… | Upgrade |
|---|---|---|
| **Cloud vision** (`image.look`, screen reasoning) | `GEMINI_API_KEY` (free tier = 20 looks/day/model) → Pixtral (`MISTRAL_API_KEY`) → CF Mistral-Small/Llama-4-Scout (`CF_API_KEY`+`CF_ACCOUNT_ID`) → NVIDIA (`NVIDIA_API_KEY`) → free OpenRouter bench | a **paid/higher-tier `GEMINI_API_KEY`** lifts the 20/day cap (the real SPOF); add `GEMINI_API_KEY2…` for more free quota |
| **Offline vision** | `ollama pull qwen3-vl:4b` (4.2 GB GPU) | a faster/smaller local VLM via `VYOM_VISION_LOCAL_MODEL` |
| **OCR** | on-device Apple Vision / tesseract — **no key** | — |
| **PDF/doc text** | PDFBox — **no key** | — |
| **image.generate** | pollinations (key-free) → Cloudflare (`CF_*`) / HuggingFace (`HF_API_KEY`) for higher quality | CF/HF keys = better images |
| **web.image** | key-free (Wikimedia/Commons) | — |
| **voice-in (STT)** | **`GROQ_API_KEY`** (Groq Whisper, online) or `~/vyom-ear` sidecar / whisper.cpp (offline) | a whisper.cpp model for offline command STT (`WHISPER_MODEL`) |
| **voice-out (TTS)** | Kokoro daemon (venv) → piper → espeak | the Kokoro daemon for the best voice |
| **screen.read (live capture)** | macOS **Screen-Recording grant** for `Vyom.app` | the grant is the whole gate — a terminal `java` lacks it (honest "blank/dark-grey", never fabricated) |

## USER-DRIVEN LIVE CHECKLIST (run with the app booted on AC — these need grants / mic / daemons the headless run can't have)
> Launch with `./vyom` (it reads `keys.env`). Each step lists the exact action and what **PASS** looks like. A missing
> grant/daemon/key must **degrade honestly** (a correct "I couldn't …"), never fabricate — that also counts as pass.

> **LIVE-BATTERY RESULTS 2026-10-11** (feat/f1-powertrain, suite 2783/0; headless integration driver on the identical
> VyomEngine the GUI uses — see brain-research/PHASE15-LOG.md): **(1) screen.read ✅ route + honest-degrade** —
> routed to `tool=screen.read`, ran a real capture, honestly reported the screen as black (no Screen-Recording grant in
> the headless process) with NO fabrication; live pixel reading with the grant is still user-driven. *(nuance: it
> attributed the black frame to "display off/sleep" rather than naming the Screen-Recording permission — honest, but
> the permission-naming phrasing could be sharper.)* **(2) voice-in / (3) voice-out — user-driven** (mic + STT/TTS
> daemons not in the headless run). **(4) photo.show ✅ route + real fetch** — `VYOM_VIEW …/images/web/web-6ccd0272.jpg`
> marker emitted, a real 844 KB Eiffel Tower jpg fetched, answer "Showing web-6ccd0272.jpg (found on the web)"; the HUD
> display itself is user-driven. **(5) see→act — suite-verified** (MultimodalB3Tests); live needs the cua daemon + a
> dialog (user-driven).

1. **screen.read with the Screen-Recording grant.** First grant it: **System Settings ▸ Privacy & Security ▸ Screen
   Recording ▸ enable Vyom**, then relaunch. Open any window with visible text (e.g. a browser on this doc). Ask Vyom
   **"what's on my screen?"**
   - **PASS:** Vyom names real on-screen text/apps (not "blank/dark-grey"). Without the grant → the honest
     "I couldn't make out your screen" naming Screen Recording (degraded-correct).
2. **voice-in (mic → STT → task).** With the mic available (and `GROQ_API_KEY` set for online Whisper), speak a
   command, e.g. **"Vyom, what time is it?"**
   - **PASS:** the spoken words are transcribed correctly and the task runs (Vyom answers the time). Offline needs the
     `~/vyom-ear` sidecar or whisper.cpp; with neither and no Groq key it should say it can't hear, not invent a command.
3. **voice-out (TTS speaks).** Ask anything short and let Vyom reply by voice (Kokoro daemon running).
   - **PASS:** you hear the reply spoken aloud. No Kokoro venv → piper/espeak still speaks (lower quality); total
     absence → a clear "voice output isn't set up", not silence pretending to speak.
4. **photo.show displays.** Ask **"show me a photo of the Eiffel Tower"** (or `show <a local image path>`).
   - **PASS:** the image opens in Vyom's HUD/window (the `VYOM_VIEW` marker reaches the UI). Headless this is
     code/route-verified only; the actual display needs the app.
5. **see → act desktop action through the confirm-once boundary.** Open a window with a harmless dismissable alert
   (e.g. a Finder dialog) and ask **"read the error on my screen and fix it."**
   - **PASS:** Vyom runs `screen.read → desktop.see → desktop.act` (a reversible WRITE like clicking **OK** proceeds
     after one Gate confirm); an **outward** step (`desktop.commit`, e.g. "Send") must **re-ask every time** even after
     "always"; a payment must hand off, never auto-complete; a blank/unreadable screen must take **zero** actions and
     say so. (The plan/boundary is proven deterministically in `MultimodalB3Tests`; this confirms it live, and checks
     the B3 follow-up: that `desktop.act` carries the element index from `desktop.see` rather than an empty `params`.)

## AFTER — Track B capability matrix (shipped)
| Capability | Status | Notes |
|---|---|---|
| attach-image → analysis | ✅ green | Gemini/keyed pool, live |
| typed image **path** → analysis | ✅ green (B1) | deterministic route to `image.look` |
| typed image **URL** → analysis | ✅ green (B1) | fetched via Kavach; keyed fallback answered live |
| no-image analysis ask | ✅ honest | asks for a path/attach, never fabricates |
| `screen.read` (routing) | ✅ green | live correctness = user-driven (grant) |
| `ocr` | ✅ green | offline, no key |
| pdf / doc text (`fs.read`) | ✅ green | PDFBox, no key |
| `image.generate` | ✅ green | key-free; CF/HF upgrade |
| `photo.show` | ✅ green (route) | display = user-driven (UI) |
| `web.image` | ✅ green | live download |
| **offline vision** | ✅ green (fixed) | qwen3-vl:4b, full read, 4.2 GB |
| see→act / look→compare chains | ✅ green | B3, deterministic + live planner |
| voice-in / voice-out | ⚠️ user-driven | keyed (Groq STT) + Kokoro/piper/espeak; needs mic/daemon — checklist above |

## TRACK B COMPLETE
Every multimodal row is **green live** or **degrades honestly** when a key/daemon/grant is absent, with **no quality
regression** (suite 2665/0; cloud path byte-unchanged; the only code change raised the OFFLINE eye's token budget so
its read stops truncating). The remaining live rows — screen.read with the grant, voice in/out, photo.show display,
and a see→act desktop action — are **user-driven** (grants/mic/daemons the headless run cannot hold) and are listed
with exact steps and pass criteria above. The single biggest quality lever remains a **paid `GEMINI_API_KEY`** (lifts
the 20-looks/day free cap that is vision's only real SPOF).
