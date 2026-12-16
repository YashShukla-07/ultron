# Vyom: one task from request to result

This walkthrough shows the main user path in Vyom: enter a goal, review the plan, approve a change, see the result, and find the run record.

## Before you start

- Use a Mac with Apple Silicon and JDK 21 or newer.
- Install Ollama and pull the default local model from the README (`qwen2.5:7b`). Cloud API keys are optional.
- Build and launch the app with `./vyom`, or use `./package.sh` to package it as `Vyom.app`.

The first launch may take longer while Vyom builds or loads its model. You can type into the goal field; voice input is optional.

## Try a complete, low-risk file task

1. Choose a new folder name under Downloads, such as `vyom-walkthrough-01`. Check first that this folder does not already contain anything you need to keep.
2. Enter this goal in Vyom:

   > Create a folder named `vyom-walkthrough-01` in Downloads. Inside it, create `hello.txt` containing `Vyom completed the walkthrough.` Then read the file back and tell me what it says. Do not overwrite an existing file.

3. Vyom turns the request into tool steps and validates the plan before execution. Read the request and the displayed tool arguments so you know which path it intends to use.
4. Creating the folder and file changes your Downloads folder. Vyom asks for approval inline in the conversation unless you previously saved an **Always allow** grant for that tool. If needed, revoke grants in the `?` panel before the walkthrough. When asked, choose **Allow once** for each requested write, or **Deny** to stop that action. Don’t choose **Always allow** for this walkthrough.
5. Vyom runs the approved steps, reads the file, and returns the result in the conversation. Open the new folder in Downloads to confirm the output yourself.
6. Find the corresponding `.plan` and `.log` files under `runs/` in Vyom’s configured workspace. The plan records the proposed tools; the log records each step’s outcome.

If a plan targets another path, proposes an unexpected action, or asks to overwrite something, deny it and revise the request. A denied step is recorded as declined; it does not run.

## What this path demonstrates

`User goal → planner → plan validation → approval Gate → tool execution → journal → result`

- The planner translates plain language into named tool steps.
- The validator checks the plan before it runs.
- The Gate pauses for approval on actions that need it.
- The workflow engine runs the approved steps and records their results.
- The journal makes the plan and step outcomes inspectable afterward.

The app is a macOS AI-agent prototype exploring the broader VYOM AIOS idea. It is not a replacement operating system, and the wider AIOS/Brain vision is still in development.
