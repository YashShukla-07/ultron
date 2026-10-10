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
