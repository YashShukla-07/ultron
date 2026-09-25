# Vyom external upgrades — safe setup

These two upgrades need software **you** install and authorize. Vyom's side is already wired, so each
is turnkey once the external piece is running. **Claude did not download or run any of this third‑party
software** — installing and granting it permissions is your step, by design (it runs code with system
access). Both repos below were vetted read‑only (stars/license/activity noted) on 2026‑09‑25.

---

## 1. Faster local brain — Rapid‑MLX (optional engine swap)

- **Repo:** github.com/raullenchai/Rapid‑MLX — ~3.8k★, Apache‑2.0, actively developed.
- **What it gives:** an OpenAI‑compatible local server on Apple Silicon, ~4× faster than Ollama with
  native tool‑calling. Drop‑in for Vyom's local heavy tier.

### Install (you run these)
```bash
brew install rapid-mlx        # preferred; avoids piping a script to a shell
rapid-mlx serve qwen3.5-4b-4bit   # starts an OpenAI server on http://localhost:8000
```
Pick a bigger model with `rapid-mlx recipe` / `rapid-mlx models` if your RAM allows.

### Point Vyom at it (env only — no code change)
Vyom's local OpenAI‑compatible path is `Colibri`, selected by `VYOM_COLIBRI_URL`:
```bash
export VYOM_COLIBRI_URL=http://localhost:8000
# optional: pin a model id (else discovered from GET /v1/models)
export VYOM_COLIBRI_MODEL=default
```
`Colibri.up()` now probes `/health` **then** `/v1/models`, so Rapid‑MLX (which has `/v1` but no `/health`)
reads as up instead of silently looking down. To verify it's reachable:
```bash
curl http://localhost:8000/v1/models
```
The Ollama path is independently overridable with `VYOM_OLLAMA_URL` (default `http://127.0.0.1:11434`) if
you'd rather point the Ollama tier at a remote/alternate host.

**Safety:** localhost only; no keys leave the machine. Prefer the `brew` install over the `curl | bash`
one‑liner so nothing unreviewed runs as a shell script.

---

## 2. 100+ macOS automation tools — a native macOS‑use MCP server

Vyom already speaks MCP (`mcp.list` / `mcp.call`) and reads `<workspace>/mcp.json` (the Claude Desktop
shape). Adding a server gives Vyom a large, battle‑tested set of app‑automation tools **with zero Vyom
code** — it strengthens the `ui` / `desktop.*` faculties.

- **Vetted candidate:** github.com/mediar‑ai/mcp-server-macos-use — 354★, Swift, speaks **stdio MCP**,
  drives apps via the Accessibility APIs (`MacosUseSDK`).

### ⚠️ Read before enabling
This server gets **Accessibility control of your Mac** (mouse, keyboard, reading any app's UI). Only
enable a server whose source you've reviewed, and only from a trusted client. Vyom launches the command
in `mcp.json` **when you call it** — so nothing runs until you both install the binary and activate the
config.

### Install + build (you run these, after reviewing the source)
```bash
git clone https://github.com/mediar-ai/mcp-server-macos-use
cd mcp-server-macos-use && swift build -c release
# the launch command is the built binary path, e.g.:
#   <clone>/.build/release/mcp-server-macos-use
```
Then grant it Accessibility under System Settings › Privacy & Security › Accessibility.

### Activate in Vyom
An example config lives at [`docs/mcp.json.example`](mcp.json.example). After you've installed the binary
and are ready, copy it to the live workspace path and fix the command path:
```bash
cp docs/mcp.json.example "${VYOM_WORKSPACE:-$HOME/ALPHAP/ultron/runtime/vyom-workspace}/mcp.json"
# then edit "command" to your built binary's absolute path
```
Verify with `mcp.list` in Vyom — it should show the server and its tools.

**Safety:** keep `mcp.json` pointing only at binaries you built/reviewed; remove the entry to revoke.
Vyom never installs or updates the server for you.
