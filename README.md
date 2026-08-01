# Ultron

A local AI agent. A goal in plain English becomes a plan, the plan is validated,
risky steps need approval, and every run is journaled so it can resume.

Java 21, no external libraries. The model runs locally via Ollama.

## Running it

Terminal tab 1 — start the model server and leave it running:

ollama serve


Terminal tab 2 — compile and run:

cd ~/ALPHAP/ultron
javac -d out src/*.java
java -cp out Main


Type a goal at the `goal>` prompt. `tools` lists the tools, `quit` exits.

## Tools

| name | risk | arguments |
|---|---|---|
| clock.now | SAFE | none |
| fs.read | SAFE | path |
| fs.list | SAFE | path |
| fs.write | WRITE | path, content |
| shell.run | DANGEROUS | command |

SAFE runs without asking. WRITE and DANGEROUS stop at the approval gate,
which shows the resolved arguments before anything happens.

## Where things live

Everything is under `~/ultron-workspace/` — files the tools create, and
run logs in `runs/`. The file tools cannot write outside this folder.

## How it fits together

Main → AiPlanner → Validator → Engine → Gate → Registry → Tool → Journal

- **Planner** asks the model for steps. It never runs anything.
- **Validator** rejects the whole plan if a tool or argument name is wrong.
- **Engine** runs steps in order, stops on the first failure.
- **Gate** asks before anything not SAFE.
- **Journal** records each step so a stopped run can resume.

Steps can use `${n}` to reference the output of step n.

## Known gaps

- No `resume` command yet, though the journals exist.
- Model is `qwen2.5:7b`, hardcoded in `Ai.java`.
- A literal `\n` in content always becomes a line break.
- No UI.