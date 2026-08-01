cd ~/ALPHAP/ultron && cat > ULTRON-MATRIX.md <<'ENDOFMATRIX'
# Ultron — Module Responsibility Matrix

The constitution. Every module has one job, a list of what it may call, and a
list of what it must never call. A new feature has to fit an existing row, or it
needs a new row agreed before any code is written.

Rule of thumb: calls point downward. A module may call the ones below it.
It must never reach up, and it must never reach sideways into a peer's internals.

## Current modules (the 17 files you built)

| Module | Its one job | May call | Must never call |
|---|---|---|---|
| Main | Read a goal, run the loop, wire everything at startup | Planner, Validator, WorkflowEngine, Registry | A Tool directly. Ollama directly. |
| AiPlanner | Turn a goal into a list of steps. Nothing else. | Ai, Registry | A Tool. The Engine. The Gate. The filesystem. |
| Ai | Send text to the model, return the reply | the model endpoint only | Anything about tools, steps, or plans |
| Validator | Reject a whole plan if any tool/arg is wrong, before execution | Registry | A Tool. The model. The Engine. |
| WorkflowEngine | Run approved steps in order, chain ${n}, stop on failure | Registry, Gate, Journal, Tool.run | The Planner. The model. |
| Gate | Ask the user before anything not SAFE, showing resolved values | the user | A Tool. The Engine's internals. |
| Registry | Map a name to a tool; list the catalog | nothing | Everything. It only answers. |
| Journal | Record every step; report which are done for resume | the filesystem (runs/ only) | A Tool. The model. The Registry. |
| Tool (contract) | Define what every tool exposes: name, description, risk, argNames, run | interface | interface |
| Each Tool | Do one concrete action, return a ToolResult | its own resource, inside its sandbox | Another Tool. The Registry. The Engine. |
| ToolResult / Step | Carry data between modules | plain data | plain data |

## The three rules that keep it honest

1. The model only ever produces a plan. Reached exactly once, by the Planner.
2. Nothing runs an unvalidated, unapproved step. The path to Tool.run goes through Validator, then Gate, every time.
3. A Tool cannot escape its sandbox. The boundary lives in the Tool's own code, not the prompt and not the Gate.

## Where the document's proposed modules would slot in — LATER

| Future module | Its one job | Would sit | Build it when |
|---|---|---|---|
| ExecutionManager | Decide where a tool runs: local / Docker / VM / remote | between Engine and Tool | You add the Docker (Kali) lab. This IS that feature. |
| Memory | Hold preferences, projects, facts across sessions | beside Journal, read by Planner | You want it to remember something |
| AiRouter | Pick which model serves a request | between Planner and Ai | You add a second model |
| ContextManager | Gather goal + memory + environment for the Planner | between Main and Planner | Memory exists and the Planner needs more than a bare goal |
| EventBus | Let modules announce events without calling each other | beside Engine | You have a UI that must react to runs |
| Service Layer | Long-running daemons: speech, vision, telemetry | beside the Engine | Any of those services exists |
| Plugin System | Load third-party tools at runtime (ideally MCP) | extends the Registry | You want tools you didn't write |

## How to use this document

Before building any feature, find its row. Row exists -> build it as the row says, never calling upward. No row -> add the row first (name, one job, calls-down, never-calls), then write code. If you can't state its one job in a sentence, it isn't ready.
