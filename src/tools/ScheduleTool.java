import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * schedule - manage the user-defined cron (see {@link Scheduler}). WRITE: adding a job creates a
 * standing rule that runs a shell command on a recurring schedule, so it goes through the Gate.
 */
public class ScheduleTool implements Tool {

    private static final DateTimeFormatter FMT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final Scheduler scheduler;
    public ScheduleTool(Scheduler scheduler) { this.scheduler = scheduler; }

    public String name() { return "schedule"; }

    public String description() {
        return "Schedule recurring/one-off tasks that run on their own — PROACTIVE Vyom. Args: op (add|list|remove). "
             + "For add: spec + (goal OR command). spec = 'every <n>m|h|d', 'daily HH:MM', 'once YYYY-MM-DD HH:MM', "
             + "or friendly 'hourly'/'every morning'/'nightly'/'every day at 8am'. goal = a natural-language task Vyom "
             + "runs and delivers (e.g. 'brief me on today's tech news', 'remind me to stretch') — prefer this; "
             + "command = a raw shell command instead. For remove: id (from list).";
    }

    public List<String> argNames() { return List.of("op", "spec", "goal", "command", "id"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() {
        return "set up a PROACTIVE recurring task Vyom runs by itself and delivers — a morning brief, an hourly check, a daily nudge (op=add | spec=… | goal=…)";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (add|list|remove)");

        switch (op.toLowerCase()) {
            case "add" -> {
                String spec = Proc.str(args, "spec");
                String goal = Proc.str(args, "goal");
                String cmd  = Proc.str(args, "command");
                if (spec == null) return ToolResult.fail("add needs 'spec'");
                if (goal == null && cmd == null) return ToolResult.fail("add needs a 'goal' (preferred) or a 'command'");
                String stored = goal != null ? Scheduler.GOAL_PREFIX + goal : cmd;
                Scheduler.Job j = scheduler.add(spec, stored);
                if (j == null) return ToolResult.fail("invalid spec: " + spec
                        + " (use 'every 30m', 'daily 09:00', 'hourly', 'every morning', or 'once 2026-09-14 14:00')");
                return ToolResult.ok("scheduled " + (goal != null ? "task \"" + goal + "\"" : "job " + j.id())
                        + " (" + j.spec() + ") — next run " + FMT.format(Instant.ofEpochMilli(j.nextRun())));
            }
            case "list" -> {
                List<Scheduler.Job> js = scheduler.list();
                if (js.isEmpty()) return ToolResult.ok("no scheduled jobs");
                StringBuilder sb = new StringBuilder();
                for (Scheduler.Job j : js)
                    sb.append(j.id()).append("  ").append(j.enabled() ? "on " : "off")
                      .append("  ").append(j.spec())
                      .append("  next ").append(FMT.format(Instant.ofEpochMilli(j.nextRun())))
                      .append("  $ ").append(j.command()).append('\n');
                return ToolResult.ok(sb.toString().strip());
            }
            case "remove" -> {
                String id = Proc.str(args, "id");
                if (id == null) return ToolResult.fail("remove needs 'id'");
                return scheduler.remove(id) ? ToolResult.ok("removed " + id)
                                            : ToolResult.fail("no job with id " + id);
            }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }
    }
}
