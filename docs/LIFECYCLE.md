# Lifecycle — the one owner of WHEN

[`src/core/Lifecycle.java`](../src/core/Lifecycle.java) is Vyom's launchd: the single place that decides **when**
every resource starts, idles out, flips with the brain mode, and stops. Each subsystem keeps its proven **how**
(spawn, health check, stop, idle re-check under its own lock) and hands it to Lifecycle as a `Resource`.

Before it, lifecycle was scattered: 11 JVM shutdown hooks, 5 private reaper/warmer/watchdog threads, and a GUI
quit path that called six cleanups by hand. Now the app has **one** JVM hook, **one** scheduler, **one** idle tick.

## What it owns

| Concern | How |
|---|---|
| **Exit** | ONE JVM shutdown hook + `Lifecycle.shutdownAll()` (the GUI calls it before Chromium's `Runtime.halt(0)`, which skips hooks). Stops in `Kind` order; only what **we** started (`ours()`) is ever stopped. Idempotent (quit + hook). |
| **Idle** | One reap tick (`VYOM_LIFECYCLE_TICK_MS`, 5 s) releases any resource idle past its own window, never while it reports busy; the subsystem's `reap` re-checks under its own lock. A window `<= 0` is never idle-released. |
| **Duties** | Keep-warm pings, the engine watchdog, heartbeats: named `every` / `once` duties on one scheduler (fixed delay, never overlapping itself; a throwing duty is noted, not killed). |
| **Mode** | `watchMode` observes "is the cloud the primary brain?" every `VYOM_POWERTRAIN_WATCHDOG_MS` (10 s). offline→online runs each resource's `onCloudPrimary` (park OUR heavy :8001, unload OUR non-embedding Ollama models); online→offline runs `onLocalPrimary` (relaunch the parked heavy engine). Edge-triggered and idempotent; an online boot applies the online policy on the first observation. Flips are **debounced**: a flip away from the established mode acts only on its 2nd consecutive observation. `observeMode()` itself is immediate. |
| **Readout** | `Lifecycle.report()` backs the read-only **`lifecycle`** command: mode, policy flags, every resource (UP/down, started-by-me, policy, idle left, detail) grouped by Kind with children indented, and the duty list. |
| **Explicit control** | `Lifecycle.start/stop/restart(name)` — the Servers menu and the Settings server rows go through these (stop refuses anything not ours). |

## Kind order (shutdown = ordinal)

`MIND → DATA → ENGINE → MODEL → SERVER → VOICE → PROCESS`

Thinking stops first, then data is flushed, then the heavy processes go.

| Kind | Registered today |
|---|---|
| MIND | `mind`, `prahari`, `mind (headless learner)` |
| DATA | `app-heartbeat-file`, `sanchalan-flush` |
| ENGINE | `engines` (supervisor) → `fast:8000`, `heavy:8001` |
| MODEL | `ollama-models`, `ollama-fast-warm` (both under `ollama`) |
| SERVER | `ollama` |
| VOICE | `voice.stt`, `voice.tts` → `voice.tts-prefetch`, `voice.qwen-tts`, `voice.aec` |
| PROCESS | `ocr`, `mcp-servers`, `chromium`, `golden-eye` |

Lazy owners (`Ocr`, `McpClient`, `GoldenEye`, `Chromium`, `VaaniAec`) register when their class loads; the readout
loads them (registration only — their static init starts nothing) so they are listed before first use, and
`Lifecycle.start/stop/restart(name)` does the same for a name not registered yet — so a menu action reaches its
owner even in a fresh session (Servers ▸ Start Golden Eye before anything loaded GoldenEye).

## Flags

All reversible; unset = the default shown.

| Flag | Default | Effect |
|---|---|---|
| `VYOM_LIFECYCLE_EVICT` | on | `0` turns the mode policies off (pre-Lifecycle WHEN, byte-identical): nothing is parked/unloaded on a flip, the fast warmer is not gated by mode, an online boot launches heavy :8001. |
| `VYOM_LIFECYCLE_DEBOUNCE` | on | `0` makes `watchMode` act on every observation (no 2-sample hysteresis). |
| `VYOM_LIFECYCLE_TICK_MS` | 5000 | idle reap tick period (min 1000). |
| `VYOM_ENGINE_SHUTDOWN_HOOK` | on | `0`: the crash/exit **hook** leaves ENGINE + SERVER resources alone (a clean quit still stops them). |
| `VYOM_POWERTRAIN_WATCHDOG_MS` | 10000 | engine watchdog and mode-watch period. |
| `VYOM_STREAM_HEAVY` | off | enables the heavy :8001 streamer (and its offline-only policy). |
| `VYOM_PREWARM_FAST` | auto | `1`/`0` force the boot pre-warm of the Ollama fast model; auto = eager offline, lazy online. |
| `VYOM_EAR_IDLE_MS` | 120000 | STT model idle release; `0` = never idle-released. |
| `VYOM_TTS_MAIN_IDLE_MS` / `VYOM_TTS_PRE_IDLE_MS` | 120000 / 20000 | Kokoro main / prefetch idle release (never mid-speech). |
| `VYOM_COLIBRI_WARM_MS` / `VYOM_COLIBRI_IDLE_MS` | 180000 / 600000 | Colibri keep-warm ping period / stop warming after this idle. |

## Registering a new resource

Anything that starts a process, holds a model, owns a timer, or must flush at exit registers here. **Never** add a
JVM shutdown hook or a private sleep-loop thread — `LifecycleGuardTests` fails the suite on any `addShutdownHook(`
outside `Lifecycle.java` (explicit allowlist, empty today).

```java
final Foo self = this;
Lifecycle.resource("foo", Lifecycle.Kind.PROCESS, "foo daemon: spawned on first use, released after 2m idle")
    .up(new BooleanSupplier() { public boolean getAsBoolean() { Process p = self.proc; return p != null && p.isAlive(); } })
    .ours(new BooleanSupplier() { public boolean getAsBoolean() { Process p = self.proc; return p != null && p.isAlive(); } })
    .start(new Runnable() { public void run() { self.ensure(); } })        // optional: Servers menu / restart
    .stop(new Runnable() { public void run() { self.shutdown(); } })       // idempotent; only what WE started
    .idle(120_000, lastUseSupplier, busySupplier, new Runnable() { public void run() { self.reapIfIdle(); } })
    .onCloudPrimary(...).onLocalPrimary(...)                               // optional mode policies
    .under("parent")                                                       // optional: indent in the readout
    .register();

Lifecycle.atExit("foo-flush", Lifecycle.Kind.DATA, new Runnable() { public void run() { self.flush(); } });
Lifecycle.every("foo-warm", firstDelayMs, periodMs, body);                 // a named duty (re-register replaces)
Lifecycle.once("foo-bringup", delayMs, body);
```

Rules: `ours()` is true only while **we** started it and it is alive (an external process is never stopped);
`reap` must re-check idleness under the subsystem's own lock; `lastUse` counts real use only (warming never counts);
`stop` must be safe to call twice.

## Deliberate behaviour changes

- **L0-F3 — the Ollama fast warmer does not re-warm while the cloud is the brain.** Its `ollama-fast-warm` duty
  skips its ping when `VYOM_LIFECYCLE_EVICT` is on and the cloud is primary, and the online flip clears the fast-use
  clock — so an online session never re-pins the ~3.8 GB local fast model. The first local turn after going offline
  loads it naturally and the warmer keeps it hot again. `VYOM_LIFECYCLE_EVICT=0` restores the old behaviour.
- **Mode-flip debounce** — a genuine flip lands one watch period later (≤ 20 s instead of ≤ 10 s); a single-sample
  network blip no longer parks + relaunches the heavy engine (a 60 s cold start each time).
- **Watchdog vs online flip** — the engine watchdog never restarts heavy :8001 once it is parked or the cloud is the
  brain, even if its health probe was in flight when the flip ran.

## Memory-pressure-aware release — measured, NOT built (2026-10-11)

A hook on `kern.memorystatus_vm_pressure_level` would plug into `tick()`. Before building it we measured whether it
was needed: a realistic offline session (M3/16 GB, battery + Low Power Mode, user's Chrome/Claude/WhatsApp open)
driven through the real `VyomEngine`/`Powertrain`/`Lifecycle` — `hii` (SIMPLE, 3B), a NORMAL→local-debate turn (7B),
one COMPLEX B-tree/LSM turn (planner + 30B + 7B + web, 808 s), a long idle stretch, then a casual follow-up —
sampled every 5 s (297 samples, 27 min): pressure level, `vm_stat` free/compressed/wired, `/api/ps`, process-tree RSS.

Result: **164× normal / 125× warn / 8× critical; min free 14 MB, max compressed 10.1 GB.** Every warn **and** every
critical sample coincided with a turn **in flight** loading or running a big model (30B 13.6 GB or 7B 4.9 GB) — *not*
with an idle one — with a single exception: a ~28 s tail where the 30B sat in its own 30 s `keep_alive` immediately
after the COMPLEX turn and unloaded itself on schedule, dropping straight back to normal. The genuine sustained-idle
stretches — nothing resident for 5½ min, then the 3.6 GB fast model warm in its 5 m window — stayed **normal the whole
time**. macOS compression absorbs an idle local model; pressure is driven almost entirely by a model actively loading.

**Decision: not needed, and it would risk a quality drop.** The only warn-while-resident window is a heavy model's own
`keep_alive` tail (self-resolves in ≤ 30 s). A release hook firing there would evict a *just-used* 30B ~24 s early and
pay a ~60 s cold reload on a likely COMPLEX follow-up — the regression the "be conservative, a cold reload costs
5–20 s" rule exists to prevent. The real sustained-idle RAM holder (the fast 3B) never pushed past normal, so the hook
has no beneficial case here. Ollama's `keep_alive` (heavy 30 s / fast 5 m / online 30 s) already *is* the idle-release
policy; `VYOM_LIFECYCLE_PRESSURE` was left unbuilt. Re-measure if the heavy tier ever becomes resident-by-default or the
idle windows grow. (Matches the master-live-battery L3 summary, 2026-10-11.)

## Orphan reclaim — ownership survives a hard kill (2026-10-12)

Why a Vyom-started `ollama serve` ran for days and degraded (~5x slower): ownership lived only in the running JVM.
A hard kill (`run.sh`'s old `kill -9`, a crash, a force-quit) skips every cleanup, the server kept running, and every
later Vyom saw a server it "didn't start", treated it as the user's, and — correctly — never touched it.

Root fix: `OwnedProcesses` persists each server Vyom starts (`ollama`, `fast:8000`, `heavy:8001`) as
**pid + exact start time + executable** in `<workspace>/owned-processes.tsv` (`VYOM_OWNED_LEDGER` overrides; the test
runner uses a temp file). When a later Vyom finds that server already answering, it re-adopts it **only if all three
still match a live process** — a reused pid or a server the user started has no matching record, so it is never
adopted. A reclaimed server is managed and stopped at quit like any of ours; a clean stop forgets the record; stale
records are dropped when read. `run.sh` now stops the app gracefully (SIGTERM → Lifecycle's exit hook; SIGKILL only
if it hangs). Proven end-to-end in `OwnedProcessesTests` (a child JVM adopts a real process and is SIGKILLed; the next
manager reclaims + stops it; an unrecorded process survives untouched). An orphan from BEFORE this fix has no record
and is still treated as the user's — restart it once by hand.

## Guardian + boot sweep + Vyom owns Ollama (2026-10-12, the user's order)

**Force quit / crash / `kill -9`:** `VyomGuardian` starts a tiny `/bin/sh` watcher (~1 MB) at boot. Every 2 s the app
snapshots every process it has spawned (pid + start time + command) to `<workspace>/run/children-<pid>.tsv`. When the
app is gone — by ANY means — the guardian stops every snapshotted process that is still the same process (start time
re-checked: a reused pid is never touched) plus, when Vyom owns Ollama, the Ollama server on Vyom's port and its model
runners; then it deletes the snapshot and exits. Live proof: boot → own Ollama + a model runner → `kill -9` the app →
2 s later nothing left (guardian.log: `app … gone - stopping: <ollama> <runner>`).

**Boot sweep (every GUI start, before anything launches):** (1) a dead session's snapshot (its guardian never ran) is
swept the same way; (2) orphaned Vyom helpers (parent = launchd; kokoro / vaani / vyom-aec / OCR / Vyom-path whisper /
colibri, or an Ollama model runner whose server is gone) are stopped. Java processes are never swept.

**Vyom owns Ollama (`VYOM_OWN_OLLAMA`, default ON):** an Ollama already answering on this machine's default port that
Vyom didn't start is stopped at boot and replaced by a fresh one Vyom starts with its own settings (keep_alive 5m,
max 2 models, 8-bit KV cache) — so a days-old degraded server can't persist — and is stopped at quit / force quit.
Never for a remote/custom URL, never when the ollama binary isn't available to restart it, never a non-ollama process.
Flags: `VYOM_GUARDIAN=0` (no guardian, no sweep), `VYOM_OWN_OLLAMA=0` (leave an Ollama Vyom didn't start alone).
The test runner defaults both OFF; tests opt in explicitly.

## RAM & pressure (2026-10-12) — what was measured, what shipped, what didn't

* **Heavy admission (`VYOM_HEAVY_ADMISSION`, default ON):** offline, a HEAVY local model (the ~13 GB 30B) that is
  not already resident is NOT started loading while memory pressure reads critical twice a second apart — the caller
  falls back to its lighter path, and a fault note says why. Online, small models and a resident heavy are unaffected.
* **Readout:** `lifecycle` now shows `machine: memory pressure … · on AC/battery N% · Low Power Mode`.
* **Measured, NOT shipped:** (1) `OLLAMA_NUM_PARALLEL` — Ollama 0.32.5 already defaults to 1 slot (3B 3,576 MB / 7B
  4,882 MB either way). (2) Ollama partial GPU offload (`num_gpu` 36/24/12 of 48 layers) — Ollama COPIES the
  off-GPU layers into ordinary memory: total stays 13.3 GB, pressure stays critical, speed drops (2.1–3.4 tok/s,
  compression up to 8.8 GB). True partial loading needs llama.cpp's mmapped experts (`--n-cpu-moe`) — a new install.
* Online (AUTO + internet) after today's fixes no local chat model loads at all (only nomic-embed, ~350 MB).

### 30B true partial loading with llama.cpp (measured 2026-10-12, NOT shipped)
llama.cpp (Homebrew, same 13.3 GB Q3_K_S GGUF Ollama uses), MacBook Air M3 16 GB, 35 W AC:
* All layers on the GPU, or experts on the CPU (`--cpu-moe` / `--n-cpu-moe 24`) with mmap: **Metal out of memory** —
  on Apple Silicon a mapped model is registered whole as a GPU buffer, past macOS's GPU working-set limit.
* CPU only, file-mapped (`-ngl 0 -t 4`): app footprint **1.2 GB**, pressure **normal**, model held as reclaimable file
  cache (~10.6 GB) — the RAM goal is met. But on a real 2,581-token Vyom prompt: prompt read **114–175 s** and write
  **3–7 tok/s**, vs Ollama **21 s cold / 0.1 s cached** and **~12 tok/s**. Too slow → not integrated. (8 threads is
  slower than 4: the efficiency cores drag.) The heavy-admission rule covers the dangerous case instead.

