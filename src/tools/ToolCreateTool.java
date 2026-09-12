import java.util.List;
import java.util.Map;

/**
 * tool.create - lets Vyom AUTHOR a new tool for himself at runtime and use it immediately (JARVIS-ROADMAP,
 * "self-authored tools"). The new capability is a {@link SelfTool}: a single safe command with escaped args,
 * validated by every check in that class. DANGEROUS, so the user approves at the Gate before any new tool
 * comes into existence - and because a self-tool is clamped to at least WRITE, every LATER use is gated too.
 *
 *   op=create  name= risk= description= command=   -> validate, persist, and register it live
 *   op=list                                          -> the self-authored tools that exist
 *   op=remove  name=                                 -> retire one (unregister + drop from disk)
 *
 * A command template uses {arg} placeholders, e.g. command=grep -c {word} {path}. Only the allowlisted
 * read-only utilities in SelfTool.SAFE_CMDS may be used; see SelfTool for the full safety contract.
 */
public class ToolCreateTool implements Tool {

    private final Registry registry;
    private final Backends backends;

    public ToolCreateTool(Registry registry, Backends backends) {
        this.registry = registry;
        this.backends = backends;
    }

    public String name() { return "tool.create"; }
    public String description() {
        return "Author a new tool for yourself at runtime. Args: op (create|list|remove). For create: name "
             + "(plain lowercase id), risk (write|dangerous), description, command (a single allowlisted "
             + "command using {arg} placeholders, e.g. 'grep -c {word} {path}'). Only safe read-only "
             + "utilities are permitted; the command is validated and every use is gated.";
    }
    public List<String> argNames() { return List.of("op", "name", "risk", "description", "command"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.DANGEROUS; }

    public ToolResult run(Map<String, Object> a) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(a, "op");
        if (op == null) return ToolResult.fail("need 'op' (create|list|remove)");

        switch (op.toLowerCase()) {
            case "list" -> {
                List<SelfTool> tools = SelfToolLoader.load(backends);
                if (tools.isEmpty()) return ToolResult.ok("no self-authored tools yet");
                StringBuilder sb = new StringBuilder();
                for (SelfTool t : tools)
                    sb.append(t.name()).append(" [").append(t.risk()).append("] - ")
                      .append(t.description()).append("\n    ").append(t.template()).append('\n');
                return ToolResult.ok(sb.toString().strip());
            }
            case "remove" -> {
                String name = Proc.str(a, "name");
                if (name == null) return ToolResult.fail("remove needs 'name'");
                try {
                    boolean gone = SelfToolLoader.remove(name);
                    if (!gone) return ToolResult.fail("no self-tool named '" + name + "'");
                    registry.unregister(name);
                    return ToolResult.ok("removed self-tool: " + name);
                } catch (Exception e) { return ToolResult.fail("could not remove: " + e.getMessage()); }
            }
            case "create" -> {
                String name = Proc.str(a, "name");
                String riskStr = Proc.str(a, "risk");
                String desc = Proc.str(a, "description");
                String command = Proc.str(a, "command");

                // full safety validation FIRST - return the exact reason on any failure
                String problem = SelfTool.validate(name, riskStr, desc, command);
                if (problem != null) return ToolResult.fail("refused: " + problem);

                // never shadow an existing tool (built-in or another self-tool)
                if (registry.get(name) != null)
                    return ToolResult.fail("refused: a tool named '" + name + "' already exists - remove it first");

                SelfTool tool = SelfTool.build(name, riskStr, desc, command, backends);
                if (tool == null) return ToolResult.fail("refused: the tool failed validation (too many args, or invalid)");

                try {
                    SelfToolLoader.append(tool);
                } catch (Exception e) { return ToolResult.fail("could not save the tool: " + e.getMessage()); }
                registry.register(tool);   // usable immediately, this session
                return ToolResult.ok("created self-tool '" + tool.name() + "' [" + tool.risk() + "] - "
                    + tool.argNames() + "; every use is gated. Command: " + tool.template());
            }
            default -> { return ToolResult.fail("unknown op: " + op + " (use create|list|remove)"); }
        }
    }
}
