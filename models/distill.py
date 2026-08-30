#!/usr/bin/env python3
"""
distill.py - behavior distillation for ALL of Vyom's dedicated models (NO training).

For each tier we ask the strongest cloud model you have a key for ("the teacher")
a fixed set of representative tasks, keep the good answers, and bake them into that
tier's Modelfile as MESSAGE few-shot pairs. The small local model then imitates the
teacher's style/format/discipline - offline, at its own speed. No weights change.

Tiers:
  fast   vyom-fast:3b    - one-sentence quick answers
  code   vyom-code:7b    - plain-JDK Java 21, no frameworks
  think  vyom-think:14b  - multi-step planning over the tool Registry (tool-validated)

Uses curl (macOS system trust store, so no CA-bundle setup). Reads keys from
$VYOM_ENV_FILE, else ~/vyom-workspace/keys.env, else ~/.vyom/keys.env - same as Env.java.

  python3 models/distill.py                 # distill + build every tier
  python3 models/distill.py --dry           # write Modelfiles, don't call ollama
  python3 models/distill.py fast think      # only the named tiers
"""
import json, os, sys, subprocess
from pathlib import Path

HERE = Path(__file__).resolve().parent

# ---- keys.env loader (mirrors the app's Env resolution order) ----
def load_keys():
    for c in (os.environ.get("VYOM_ENV_FILE"),
              str(Path.home() / "vyom-workspace" / "keys.env"),
              str(Path.home() / ".vyom" / "keys.env")):
        if c and Path(c).is_file():
            keys = {}
            for ln in Path(c).read_text().splitlines():
                ln = ln.strip()
                if ln and not ln.startswith("#") and "=" in ln:
                    k, v = ln.split("=", 1)
                    keys[k.strip()] = v.strip().strip('"').strip("'")
            return keys
    return {}

# ---- teachers, strongest first; first one that answers wins ----
def teachers(keys):
    t = []
    if keys.get("OPENROUTER_API_KEY"):
        t.append(("nemotron-ultra-550b", "https://openrouter.ai/api/v1/chat/completions",
                  "nvidia/nemotron-3-ultra-550b-a55b:free", keys["OPENROUTER_API_KEY"]))
    if keys.get("GROQ_API_KEY"):
        t.append(("gpt-oss-120b", "https://api.groq.com/openai/v1/chat/completions",
                  "openai/gpt-oss-120b", keys["GROQ_API_KEY"]))
    if keys.get("MISTRAL_API_KEY"):
        t.append(("mistral-large", "https://api.mistral.ai/v1/chat/completions",
                  "mistral-large-latest", keys["MISTRAL_API_KEY"]))
    return t

def call(url, model, key, spec, prompt):
    # curl (not urllib): uses the macOS system trust store, so no CA-bundle setup.
    body = json.dumps({"model": model, "temperature": 0,
                       "messages": [{"role": "system", "content": spec},
                                    {"role": "user", "content": prompt}]})
    r = subprocess.run(
        ["curl", "-sS", "--max-time", "60", url,
         "-H", "Content-Type: application/json",
         "-H", "Authorization: Bearer " + key, "-d", "@-"],
        input=body, capture_output=True, text=True)
    if r.returncode != 0:
        raise RuntimeError("curl failed: " + r.stderr.strip())
    data = json.loads(r.stdout)
    if "choices" not in data:
        raise RuntimeError(str(data.get("error", data))[:200])
    return data["choices"][0]["message"]["content"]

# ---- the real Vyom tools; a planner line using anything else is dropped ----
KNOWN = {"clock.now","app.open","app.close","fs.find","fs.read","fs.write","fs.list",
         "fs.move","fs.delete","fs.edit","web.search","web.open","web.fetch","ask",
         "image.generate","image.look","photo.show","video.show","youtube.play",
         "console.run","link.check","screen.read","shell.run","agent.run"}

def _norm_step(ln):
    """Tidy a plan line: strip each pipe segment, drop trailing empty ones (e.g. 'clock.now |  |')."""
    segs = [s.strip() for s in ln.split("|")]
    while len(segs) > 1 and segs[-1] == "":
        segs.pop()
    return " | ".join(segs)

def keep_plan(text):
    """think tier: keep only lines whose tool is a real Vyom tool (drop prose/fences/invented)."""
    out = []
    for ln in text.splitlines():
        ln = ln.strip()
        for pre in ("1.","2.","3.","4.","5.","6.","7.","8.","9.","-","*"):
            if ln.startswith(pre):
                ln = ln[len(pre):].strip()
        if not ln or ln.startswith("```"):
            continue
        if ln.split("|")[0].strip() in KNOWN:
            out.append(_norm_step(ln))
    return "\n".join(out)

def plan_complete(goal, plan):
    """Reject a plan that ignores an explicit part of the goal (so we don't bake bad habits)."""
    g, p = goal.lower(), plan.lower()
    # a "save/write/store ... to a file" goal MUST end in an fs.write
    if any(w in g for w in ("save", "write it", "store")) and \
       any(w in g for w in (".txt", ".md", "file", "markdown")) and "fs.write" not in p:
        return False
    return True

def keep_text(text):
    """fast/code tiers: trim, and strip a single wrapping ``` fence if the teacher added one."""
    t = text.strip()
    if t.startswith("```"):
        body = t.split("\n", 1)[1] if "\n" in t else ""
        t = body.rsplit("```", 1)[0].strip() if "```" in body else body.strip()
    return t

PLAN_SPEC = """You are a planning engine. Turn a plain-English goal into an ordered plan of tool steps.
Output ONLY the plan - one step per line, no prose, no code fences, no numbering.

Each line is:   tool | key=value | key=value
Chain a previous step's output with ${n} (n = 1-based line number of the earlier step).

The ONLY tools you may use (with their args):
  clock.now
  app.open | name=<app>
  app.close | name=<app>
  fs.find | name=<what to search for>
  fs.read | path=<path>
  fs.write | path=<path> | content=<text>
  fs.list | path=<dir>
  web.search | query=<query>
  web.open | url=<url>
  web.fetch | url=<url>
  ask | question=<question>

Rules:
- Emit ONLY tools from the list above. Never invent a tool or an argument.
- One action per line. Prefer the SHORTEST plan that fully achieves the goal.
- If the goal is unclear or unsafe, emit a SINGLE 'ask' step instead of guessing.
- Never pad the plan with steps the goal did not ask for."""

# ---- per-tier recipes -------------------------------------------------------
#   spec    = system prompt the TEACHER answers under (defines the house style)
#   system  = permanent SYSTEM baked into the small model's Modelfile
#   keep    = post-processor applied to each teacher answer before baking
TIERS = {
    "fast": {
        "model": "vyom-fast:3b", "base": "qwen2.5:3b", "file": HERE / "vyom-fast.Modelfile",
        "header": "# SIMPLE tier - fast one-sentence answers. Slots into Ai.localFor() case SIMPLE.",
        "system": ("You are Vyom's quick-answer voice. Answer in ONE short, correct sentence. "
                   "No preamble, no lists, no markdown - just the answer."),
        "spec": "Answer in ONE short, plain, correct sentence. No preamble, no markdown, no lists.",
        "params": ["temperature 0.2", "top_p 0.9", "num_ctx 2048"],
        "keep": keep_text,
        "prompts": ["what is the capital of Japan?", "how many bits are in a byte?",
                    "what does a CPU do?", "who wrote Romeo and Juliet?",
                    "what year did World War II end?", "how far is the Moon from Earth, roughly?"],
    },
    "code": {
        "model": "vyom-code:7b", "base": "qwen2.5-coder:7b", "file": HERE / "vyom-code.Modelfile",
        "header": "# CODE tier - plain-JDK Java 21, no frameworks. Slots into Ai.localFor() case CODE.",
        "system": ("You are Vyom's coding model. Target Java 21 on the plain JDK - NO Spring, Maven, "
                   "Lombok or external frameworks unless asked. Give the smallest correct code, then "
                   "ONE line on why. Prefer standard-library APIs."),
        "spec": ("You are a senior Java 21 engineer using ONLY the plain JDK (no frameworks). "
                 "Give the smallest correct code in one fenced block, then ONE line explaining it."),
        "params": ["temperature 0.2", "top_p 0.9", "num_ctx 8192"],
        "keep": keep_text,
        "prompts": ["write a method to reverse a String.",
                    "read a text file line by line in Java 21.",
                    "turn a List<Integer> into a comma-separated String.",
                    "make an immutable value type for a 2D point.",
                    "run a shell command and capture its stdout."],
    },
    "think": {
        "model": "vyom-think:14b", "base": "qwen2.5:14b", "file": HERE / "vyom-think.Modelfile",
        "header": ("# COMPLEX tier - multi-step planning over the tool Registry. OFFLINE ONLY (9GB).\n"
                   "# Slots into Ai.localFor() case COMPLEX. Output is checked by Validator."),
        "system": ("You are Vyom's planning engine. You turn a plain-English goal into an\n"
                   "ordered plan of tool steps. You never execute anything yourself.\n\n"
                   "Rules:\n"
                   "- Emit ONLY steps that use a tool from the Registry you were given. Never invent a tool.\n"
                   "- One action per step. Chain a previous step's output with ${n}.\n"
                   "- Prefer the shortest plan that fully achieves the goal.\n"
                   "- If the goal is unclear or unsafe, emit a single 'ask' step instead of guessing.\n"
                   "- Never pad the plan with steps the goal did not ask for."),
        "spec": PLAN_SPEC,
        "params": ["temperature 0.3", "top_p 0.9", "num_ctx 8192"],
        "keep": keep_plan,
        "prompts": ["what time is it right now",
                    "open safari",
                    "find my notes about the quarterly budget and read them",
                    "search the web for the three tallest mountains and save the list to mountains.txt",
                    "plan a 3-day trip to jaipur with a rough budget and save it as a markdown file",
                    "list everything in my downloads folder",
                    "find the readme in my project folder, read it, and tell me what the project does",
                    "just do the thing you know"],
    },
}

def esc(s):
    """Safe inside an Ollama triple-quoted block."""
    return s.replace('\\', '\\\\').replace('"""', '\\"\\"\\"')

def distill(tier, spec_tt, dry):
    r = TIERS[tier]
    print(f"\n== {r['model']}  ({len(r['prompts'])} tasks)")
    pairs = []
    for p in r["prompts"]:
        for name, url, model, key in spec_tt:
            try:
                ans = r["keep"](call(url, model, key, r["spec"], p))
                if ans and tier == "think" and not plan_complete(p, ans):
                    print(f"   -- [{name}] {p[:52]} -> incomplete plan, next teacher"); continue
                if ans:
                    print(f"   ok [{name}] {p[:52]}")
                    pairs.append((p, ans)); break
                print(f"   -- [{name}] {p[:52]} -> empty, next teacher")
            except Exception as e:
                print(f"   !! [{name}] {p[:40]} -> {str(e)[:60]}; next teacher")
    if not pairs:
        print(f"   no examples captured - {r['file'].name} left unchanged"); return False

    lines = [r["header"],
             f"# {len(pairs)} few-shot example(s) distilled from a cloud teacher (distill.py) - NO training.",
             f"FROM {r['base']}", "",
             f'SYSTEM """{r["system"]}"""', ""]
    lines += [f"PARAMETER {p}" for p in r["params"]]
    lines += ["", "# ---- distilled few-shot examples (teacher-authored) ----"]
    for q, a in pairs:
        lines.append(f'MESSAGE user """{esc(q)}"""')
        lines.append(f'MESSAGE assistant """{esc(a)}"""')
    r["file"].write_text("\n".join(lines) + "\n")
    print(f"   wrote {r['file'].name}  ({len(pairs)} baked example(s))")
    if not dry:
        # The FROM base may have been deleted to declutter (its weights live on inside the
        # dedicated model - shared blob). ollama create needs it present, so re-pull if missing;
        # this reuses the on-disk blob, so it re-materializes the base pointer, not a full download.
        if os.system(f'ollama show {r["base"]} >/dev/null 2>&1') != 0:
            print(f"   base {r['base']} absent - re-pulling (reuses shared blob)…")
            os.system(f'ollama pull {r["base"]}')
        rc = os.system(f'ollama create {r["model"]} -f "{r["file"]}" >/dev/null 2>&1')
        print(f"   {'built ' + r['model'] if rc == 0 else 'BUILD FAILED ' + r['model']}")
    return True

def main():
    dry = "--dry" in sys.argv
    picks = [a for a in sys.argv[1:] if not a.startswith("--")] or list(TIERS)
    keys = load_keys()
    tt = teachers(keys)
    if not tt:
        print("no teacher key found (need OPENROUTER/GROQ/MISTRAL). aborting.", file=sys.stderr)
        return 2
    print("teachers (in order):", ", ".join(t[0] for t in tt))
    ok = False
    for tier in picks:
        if tier not in TIERS:
            print(f"== skip unknown tier '{tier}'"); continue
        ok = distill(tier, tt, dry) or ok
    print("\n==> done" + (" (dry run, not built)" if dry else ""))
    return 0 if ok else 1

if __name__ == "__main__":
    sys.exit(main())
