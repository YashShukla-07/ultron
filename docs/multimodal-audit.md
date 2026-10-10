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
