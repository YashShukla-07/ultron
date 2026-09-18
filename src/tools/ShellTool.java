import java.util.List;
import java.util.Map;

public class ShellTool implements Tool {

    private final Backends backends;

    public ShellTool(Backends backends) { this.backends = backends; }

    public String name() { return "shell.run"; }
    public String description() { return "Run a shell command. Optional 'where' selects a backend (default local). Use where=kali to run in Kali Linux over SSH."; }
    public List<String> argNames() { return List.of("command", "where"); }
    public List<String> requiredArgs() { return List.of("command"); }
    public Risk risk() { return Risk.DANGEROUS; }

    public ToolResult run(Map<String, Object> args) {
        Object command = args.get("command");
        if (command == null) return ToolResult.fail("missing arg: command");
        if (Abort.stopped()) return Abort.stoppedResult();

        String where = args.get("where") == null ? "local" : String.valueOf(args.get("where")).strip();
        if (where.isEmpty() || where.equals(".")) where = "local";
        Backend backend = backends.get(where);
        if (backend == null) return ToolResult.fail("unknown backend: " + where
                + " (try: local, docker, kali)");

        return backend.run(command.toString());
    }
}
