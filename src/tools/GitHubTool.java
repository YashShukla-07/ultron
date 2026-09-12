import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * GitHub tools - close the PR / CI gap vs Claude Code by wrapping the {@code gh} CLI (which already holds the
 * user's auth), split by risk in the codebase's dotted convention:
 *
 *   - {@code gh.read} (SAFE)  - read-only: list/view PRs & issues, PR diff, and CI check status.
 *   - {@code gh.pr}   (WRITE) - mutating: open / comment on / merge / close a pull request. Gated.
 *
 * Everything runs through {@link Proc} (explicit argv, no shell = no injection) in the current repo, with an
 * honest "install gh / gh auth login" message instead of a stack trace when the CLI is missing or unauthed.
 */
public final class GitHubTool {

    private GitHubTool() {}

    private static ToolResult needGh() {
        return ToolResult.fail("the GitHub CLI 'gh' is not installed. Install it (brew install gh) and run "
                + "'gh auth login', then retry.");
    }

    /** gh.read - read-only GitHub queries. */
    public static final class Read implements Tool {
        public String name() { return "gh.read"; }
        public String description() {
            return "Read from GitHub via the gh CLI (current repo). Args: action (required) one of "
                 + "pr-list | pr-view | pr-diff | pr-checks | ci | issue-list | repo-view; number (PR/issue "
                 + "number, for pr-view/pr-diff/pr-checks); branch (for ci, defaults to current). "
                 + "pr-checks/ci show CI status. Read-only.";
        }
        public List<String> argNames() { return List.of("action", "number", "branch"); }
        public List<String> requiredArgs() { return List.of("action"); }
        public Risk risk() { return Risk.SAFE; }

        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            if (!Proc.has("gh")) return needGh();
            String action = Proc.str(args, "action");
            if (action == null) return ToolResult.fail("need 'action'");
            String number = Proc.str(args, "number");
            String branch = Proc.str(args, "branch");
            List<String> gh = new ArrayList<>(List.of("gh"));
            switch (action.toLowerCase()) {
                case "pr-list"    -> gh.addAll(List.of("pr", "list"));
                case "pr-view"    -> { gh.addAll(List.of("pr", "view")); if (number != null) gh.add(number); }
                case "pr-diff"    -> { gh.addAll(List.of("pr", "diff")); if (number != null) gh.add(number); }
                case "pr-checks", "ci" -> {
                    gh.addAll(List.of("pr", "checks"));
                    if (number != null) gh.add(number);
                    else if (branch != null) gh.add(branch);
                }
                case "issue-list" -> gh.addAll(List.of("issue", "list"));
                case "repo-view"  -> gh.addAll(List.of("repo", "view"));
                default -> { return ToolResult.fail("unknown action '" + action + "'. Use pr-list|pr-view|pr-diff|pr-checks|ci|issue-list|repo-view"); }
            }
            return Proc.run(gh, 60);
        }
    }

    /** gh.pr - mutating pull-request actions (gated). */
    public static final class Pr implements Tool {
        public String name() { return "gh.pr"; }
        public String description() {
            return "Act on a GitHub pull request via the gh CLI (current repo). Args: action (required) one of "
                 + "create | comment | merge | close | ready; title, body, base (for create); number (for "
                 + "comment/merge/close/ready); method (merge|squash|rebase, for merge, default squash). "
                 + "Mutates the remote - gated.";
        }
        public List<String> argNames() { return List.of("action", "title", "body", "base", "number", "method"); }
        public List<String> requiredArgs() { return List.of("action"); }
        public Risk risk() { return Risk.WRITE; }

        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            if (!Proc.has("gh")) return needGh();
            String action = Proc.str(args, "action");
            if (action == null) return ToolResult.fail("need 'action'");
            String number = Proc.str(args, "number");
            List<String> gh = new ArrayList<>(List.of("gh", "pr"));
            switch (action.toLowerCase()) {
                case "create" -> {
                    gh.add("create");
                    String title = Proc.str(args, "title");
                    String body  = Proc.str(args, "body");
                    String base  = Proc.str(args, "base");
                    if (title != null) { gh.add("--title"); gh.add(title); }
                    if (body != null)  { gh.add("--body");  gh.add(body); } else { gh.add("--body"); gh.add(""); }
                    if (base != null)  { gh.add("--base");  gh.add(base); }
                    if (title == null) return ToolResult.fail("create needs 'title'");
                }
                case "comment" -> {
                    gh.add("comment"); if (number != null) gh.add(number);
                    String body = Proc.str(args, "body");
                    if (body == null) return ToolResult.fail("comment needs 'body'");
                    gh.add("--body"); gh.add(body);
                }
                case "merge" -> {
                    gh.add("merge"); if (number != null) gh.add(number);
                    String method = Proc.str(args, "method");
                    gh.add("--" + (method == null ? "squash" : method.toLowerCase()));
                }
                case "close" -> { gh.add("close"); if (number != null) gh.add(number); }
                case "ready" -> { gh.add("ready"); if (number != null) gh.add(number); }
                default -> { return ToolResult.fail("unknown action '" + action + "'. Use create|comment|merge|close|ready"); }
            }
            return Proc.run(gh, 120);
        }
    }
}
