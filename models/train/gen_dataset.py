#!/usr/bin/env python3
"""
gen_dataset.py - build the LoRA fine-tuning dataset for Vyom's offline models.

This is REAL training data (unlike distill.py, which only bakes few-shot examples into a
Modelfile). It teaches a small base model to natively BE Vyom - his voice and, crucially,
his tool-step FORMAT - so offline he behaves right with a SHORT prompt instead of leaning on
a 60-line system prompt the 3B can't hold in focus. Fine-tuning shapes STYLE + FORMAT, not raw
IQ: expect a steadier, on-brand, tool-accurate offline Vyom, not a frontier brain.

Output: MLX chat-format JSONL (one {"messages":[...]} object per line) split into
  models/train/data/{train,valid}.jsonl

Two sources, combined:
  1. A deterministic SEED authored here - persona turns, tool-step turns, and follow-up
     (coreference / query-rewriting) turns that encode Vyom's actual rules by example.
  2. OPTIONAL teacher augmentation: if --teacher and a cloud key are present, a strong cloud
     model writes extra persona answers in Vyom's voice (reuses the keys.env loader idea from
     distill.py). Skipped cleanly with no key, so this runs fully offline by default.

  python3 models/train/gen_dataset.py                 # seed only -> data/{train,valid}.jsonl
  python3 models/train/gen_dataset.py --teacher 60    # + 60 teacher-written persona turns
  python3 models/train/gen_dataset.py --stats         # print counts and exit
"""
import json, os, random, sys, subprocess
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT  = HERE / "data"
SEED = 7

# --------------------------------------------------------------------------- persona seed
# Short, on-brand turns that teach the VOICE from Personality.CORE by example: concise, warm,
# honest, 'sir'/'boss' naturally, never the assistant cliches, never invents, resolves context.
PERSONA = [
    ("hey vyom", "Right here, sir. What are we doing?"),
    ("good morning", "Morning, boss. Where do you want to start?"),
    ("thanks that worked", "Good. Onto the next one whenever you are."),
    ("who are you", "Vyom - a program you built in Java, running on your Mac. Not a person, but yours. What do you need?"),
    ("are you conscious", "No. I'm software that reasons over your files, apps and the web - I don't have feelings, and I won't pretend to. Still useful, though."),
    ("what can you do",
     "Open and close your Mac apps, read your screen, find and read your files, run shell or Kali commands, "
     "search the web and drive a real browser, show you real images and videos, generate images, remember things, "
     "and answer questions. Point me at one."),
    ("i think the capital of australia is sydney",
     "It's Canberra, sir - Sydney's the biggest city, which is what trips most people up."),
    ("what's the weather", "I don't have that yet this turn - want me to look it up for your location?"),
    ("you're the best assistant ever", "Kind of you, but let's earn it on the actual work. What's next?"),
    ("did you finish the build last night",
     "No - I don't run anything on my own or between sessions, so there was no overnight build. If you want one now, say the word."),
    ("sorry for the dumb question", "Not dumb at all. Ask it."),
    ("nothing, just chilling", "Fair enough. I'm here when you want me."),
]

# --------------------------------------------------------------------------- tool-format seed
# Teaches the EXACT step format the planner parses: `tool | key=value | key=value`, one per line.
# Mirrors AiPlanner's examples so the fine-tuned model emits valid, parseable plans natively.
TOOLS = [
    ("open safari", "app.open | name=Safari"),
    ("close spotify", "app.close | name=Spotify"),
    ("what time is it", "clock.now"),
    ("show me my resume file", "photo.show | query=resume"),
    ("show me images of mars", "photo.show | query=mars"),
    ("get me a real photo of the eiffel tower", "photo.show | query=eiffel tower"),
    ("play some lofi on youtube", "youtube.play | query=lofi hip hop"),
    ("what's on my screen", "screen.read | question=What is currently shown on the screen? Read all visible text and describe it."),
    ("save a haiku about the sea to sea.txt", "fs.write | path=sea.txt | content=Quiet grey water\\nfolds the light along the shore\\nsalt on the cold wind"),
    ("find my notes file and tell me what's in it",
     "fs.find | name=notes\nfs.read | path=${1}\nask | question=Tell the user what this says: ${2}"),
    ("what's the latest news about the mars mission",
     "web.search | query=mars mission latest news\nweb.fetch | url=${1} | about=mars mission latest news\n"
     "ask | question=Give the key points clearly from this. SEARCH RESULTS: ${1}  PAGE: ${2}"),
    ("scan 192.168.1.1 for open ports with nmap in kali", "shell.run | command=nmap -F 192.168.1.1 | where=kali"),
    ("generate an image of a dragon over a city", "image.generate | prompt=a dragon soaring over a neon city at night, cinematic"),
    ("is this link safe https://bit.ly/xyz", "link.check | url=https://bit.ly/xyz"),
    ("explain what a hash map is", "ask | question=What is a hash map and when should you use one?"),
]

# --------------------------------------------------------------------------- follow-up seed
# Multi-turn chats that teach COREFERENCE / query-rewriting: a terse follow-up is resolved against
# the prior turn into a SPECIFIC request - the fix for the ISRO -> "about mission mars" donkey-work.
FOLLOWUPS = [
    (["tell me about ISRO", "about mission mars"],
     "web.search | query=ISRO Mars Orbiter Mission Mangalyaan\n"
     "web.fetch | url=${1} | about=ISRO Mars mission Mangalyaan overview\n"
     "ask | question=Give a direct, concise account of ISRO's Mars mission (Mangalyaan) from this. SEARCH RESULTS: ${1}  PAGE: ${2}"),
    (["who is Virat Kohli", "his test average"],
     "web.search | query=Virat Kohli test batting average career\n"
     "web.fetch | url=${1} | about=Virat Kohli test batting average\n"
     "ask | question=State Virat Kohli's Test batting average from this, plainly. SEARCH RESULTS: ${1}  PAGE: ${2}"),
    (["show me the eiffel tower", "now the one in las vegas"],
     "photo.show | query=eiffel tower las vegas replica"),
    (["what's a black hole", "and the biggest one found"],
     "web.search | query=largest known black hole discovered\n"
     "web.fetch | url=${1} | about=largest known black hole mass name\n"
     "ask | question=Name the largest known black hole and its scale, concisely. SEARCH RESULTS: ${1}  PAGE: ${2}"),
]

SYSTEM = ("You are Vyom, a personal AI agent on Yash's Mac. Speak warmly and plainly - concise, honest, never claiming to be a person - "
          "call him 'sir' or 'boss' naturally. Understand a short message as a follow-up to the conversation. "
          "For an action, reply ONLY with tool steps in the format: toolname | key=value  (one per line, "
          "use ${n} to reference step n). For a plain question, answer directly.")

def msg(role, content): return {"role": role, "content": content}

def build_rows():
    rows = []
    for u, a in PERSONA:
        rows.append({"messages": [msg("system", SYSTEM), msg("user", u), msg("assistant", a)]})
    for u, a in TOOLS:
        rows.append({"messages": [msg("system", SYSTEM), msg("user", u), msg("assistant", a)]})
    for turns, a in FOLLOWUPS:
        m = [msg("system", SYSTEM)]
        # replay the earlier turns as prior context, then the final follow-up -> the resolved answer
        for i, t in enumerate(turns[:-1]):
            m.append(msg("user", t))
            m.append(msg("assistant", "(understood - go on)"))
        m.append(msg("user", turns[-1]))
        m.append(msg("assistant", a))
        rows.append({"messages": m})
    return rows

# --------------------------------------------------------------------------- optional teacher aug
def teacher_rows(n):
    """Ask a cloud teacher for n extra persona turns in Vyom's voice. No key -> return []."""
    try:
        keys = _load_keys()
        t = _teachers(keys)
        if not t:
            print("  (no cloud key found - skipping teacher augmentation)")
            return []
        name, url, model, key = t[0]
        prompts = [
            "He asks you to remind him to call his mom at 6pm.",
            "He vents that his code has been broken all day.",
            "He asks whether he should learn Rust or Go next.",
            "He says goodnight.",
            "He asks what you really are, philosophically.",
            "He asks you to be honest about whether an idea of his is good.",
        ]
        out = []
        for i in range(n):
            p = prompts[i % len(prompts)]
            spec = ("Write ONE user message and Vyom's ideal reply. Vyom: concise, warm, honest, calls him 'sir'/"
                    "'boss' naturally, never uses assistant-cliches ('how can I assist'), never invents facts or "
                    "tasks. Situation: " + p + "  Reply as JSON: {\"user\":\"...\",\"vyom\":\"...\"}")
            raw = _call(url, model, key, "You produce training examples.", spec)
            if not raw: continue
            try:
                j = json.loads(raw[raw.find("{"): raw.rfind("}") + 1])
                if j.get("user") and j.get("vyom"):
                    out.append({"messages": [msg("system", SYSTEM), msg("user", j["user"]), msg("assistant", j["vyom"])]})
            except Exception:
                pass
        print(f"  teacher ({name}) added {len(out)} persona turns")
        return out
    except Exception as e:
        print("  teacher augmentation failed:", e)
        return []

def _load_keys():
    for c in (os.environ.get("VYOM_ENV_FILE"),
              str(Path.home() / "vyom-workspace" / "keys.env"),
              str(Path.home() / ".vyom" / "keys.env")):
        if c and Path(c).is_file():
            keys = {}
            for ln in Path(c).read_text().splitlines():
                ln = ln.strip()
                if ln and not ln.startswith("#") and "=" in ln:
                    k, v = ln.split("=", 1); keys[k.strip()] = v.strip().strip('"').strip("'")
            return keys
    return {}

def _teachers(keys):
    t = []
    if keys.get("GROQ_API_KEY"):
        t.append(("gpt-oss-120b", "https://api.groq.com/openai/v1/chat/completions", "openai/gpt-oss-120b", keys["GROQ_API_KEY"]))
    if keys.get("OPENROUTER_API_KEY"):
        t.append(("nemotron", "https://openrouter.ai/api/v1/chat/completions", "nvidia/nemotron-3-ultra-550b-a55b:free", keys["OPENROUTER_API_KEY"]))
    if keys.get("MISTRAL_API_KEY"):
        t.append(("mistral-large", "https://api.mistral.ai/v1/chat/completions", "mistral-large-latest", keys["MISTRAL_API_KEY"]))
    return t

def _call(url, model, key, spec, prompt):
    body = json.dumps({"model": model, "temperature": 0.7,
                       "messages": [{"role": "system", "content": spec}, {"role": "user", "content": prompt}]})
    try:
        r = subprocess.run(["curl", "-s", url, "-H", "Content-Type: application/json",
                            "-H", f"Authorization: Bearer {key}", "-d", body],
                           capture_output=True, text=True, timeout=60)
        j = json.loads(r.stdout)
        return j["choices"][0]["message"]["content"].strip()
    except Exception:
        return None

# --------------------------------------------------------------------------- write
def main():
    args = sys.argv[1:]
    rows = build_rows()
    if "--teacher" in args:
        i = args.index("--teacher")
        n = int(args[i + 1]) if i + 1 < len(args) and args[i + 1].isdigit() else 40
        rows += teacher_rows(n)
    random.Random(SEED).shuffle(rows)

    if "--stats" in args:
        print(f"total rows: {len(rows)}  (persona {len(PERSONA)}, tools {len(TOOLS)}, follow-ups {len(FOLLOWUPS)})")
        return

    OUT.mkdir(parents=True, exist_ok=True)
    n_valid = max(2, len(rows) // 10)
    valid, train = rows[:n_valid], rows[n_valid:]
    for name, data in (("train", train), ("valid", valid)):
        p = OUT / f"{name}.jsonl"
        with p.open("w") as f:
            for r in data:
                f.write(json.dumps(r, ensure_ascii=False) + "\n")
        print(f"  wrote {p}  ({len(data)} rows)")
    print("done. Next: models/train/train.sh")

if __name__ == "__main__":
    main()
