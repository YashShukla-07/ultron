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
        return "Manage recurring scheduled jobs. Args: op (add|list|remove). For add: spec and command. "
             + "spec is 'every <n>m|h|d' (e.g. 'every 30m'), 'daily HH:MM', or 'once YYYY-MM-DD HH:MM'; "
             + "command is a shell command run in the workspace. For remove: id (from list).";
    }

    public List<String> argNames() { return List.of("op", "spec", "command", "id"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (add|list|remove)");

        switch (op.toLowerCase()) {
            case "add" -> {
                String spec = Proc.str(args, "spec");
                String cmd  = Proc.str(args, "command");
                if (spec == null || cmd == null) return ToolResult.fail("add needs 'spec' and 'command'");
                Scheduler.Job j = scheduler.add(spec, cmd);
                if (j == null) return ToolResult.fail("invalid spec: " + spec
                        + " (use 'every 30m', 'daily 09:00', or 'once 2026-09-12 14:00')");
                return ToolResult.ok("scheduled job " + j.id() + " (" + j.spec()
                        + ") next run " + FMT.format(Instant.ofEpochMilli(j.nextRun())));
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
