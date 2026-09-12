---
name: release-notes
description: Draft release notes from a git log in Yash's house style
---
When asked to write release notes for a range of commits:

1. Get the commits: `git log --oneline <from>..<to>` (or the last tag..HEAD if no range is given).
2. Group them into **Features**, **Fixes**, and **Chores/Internal** by reading each subject line.
3. Write one terse, user-facing bullet per meaningful change. Rules:
   - Lead with the user benefit, not the implementation.
   - No internal jargon, file names, or class names.
   - Merge trivial commits (typo fixes, formatting) into a single "polish" line or drop them.
4. Open with a one-sentence summary of the release's theme.
5. Keep it short — a reader should grasp the release in under 30 seconds.
