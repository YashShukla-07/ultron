import java.util.List;
import java.util.Map;

/**
 * MCP tools - expose the {@link McpClient} to the planner as two dotted tools, following the codebase's
 * split-by-risk convention (like crypto.encrypt / crypto.decrypt):
 *
 *   - {@code mcp.list}  (SAFE)  - discover configured MCP servers and the tools each advertises.
 *   - {@code mcp.call}  (WRITE) - invoke one of those tools; gated, because an MCP tool can do anything
 *                                 (write files, hit a network service, mutate a database).
 *
 * This is what lets Vyom borrow the entire MCP ecosystem without a bespoke Java Tool per integration.
 */
public final class McpTool {

    private McpTool() {}

    /** mcp.list - enumerate configured servers and their tools. */
    public static final class ListTool implements Tool {
        public String name() { return "mcp.list"; }
        public String description() {
            return "List Model Context Protocol (MCP) servers configured in mcp.json and the tools each one "
                 + "offers. Use this first to discover external tools (filesystem, GitHub, Slack, databases, "
                 + "etc.) before calling mcp.call. Optional arg: server (limit to one server's tools).";
        }
        public List<String> argNames() { return List.of("server"); }
        public List<String> requiredArgs() { return List.of(); }
        public Risk risk() { return Risk.SAFE; }

        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            var servers = McpClient.configuredServers();
            if (servers.isEmpty())
                return ToolResult.ok("No MCP servers configured. Create " + McpClient.configPath()
                        + " with an \"mcpServers\" map (Claude Desktop / Cursor format) to add external tools.");
            String only = Proc.str(args, "server");
            StringBuilder sb = new StringBuilder();
            for (var spec : servers.values()) {
                if (only != null && !only.equalsIgnoreCase(spec.name())) continue;
                sb.append("• ").append(spec.name()).append("  (").append(spec.command());
                if (!spec.args().isEmpty()) sb.append(' ').append(String.join(" ", spec.args()));
                sb.append(")\n");
                try {
                    McpClient c = McpClient.connect(spec.name());
                    if (c.tools().isEmpty()) sb.append("    (no tools advertised)\n");
                    for (McpClient.McpToolInfo t : c.tools()) {
                        sb.append("    - ").append(t.name());
                        if (t.description() != null && !t.description().isBlank())
                            sb.append("  ").append(firstLine(t.description()));
                        sb.append('\n');
                    }
                } catch (Exception e) {
                    sb.append("    (unavailable: ").append(e.getMessage()).append(")\n");
                }
            }
            if (only != null && sb.length() == 0)
                return ToolResult.fail("no MCP server named '" + only + "' (see mcp.list with no args)");
            return ToolResult.ok(sb.toString().strip());
        }
    }

    /** mcp.call - invoke a tool on a configured server. */
    public static final class CallTool implements Tool {
        public String name() { return "mcp.call"; }
        public String description() {
            return "Call a tool on an MCP server (discover them with mcp.list first). Args: server (required), "
                 + "tool (required, the tool name from mcp.list), args (optional, a JSON object of the tool's "
                 + "arguments, e.g. {\"path\":\"/tmp\"}). Returns the tool's text output.";
        }
        public List<String> argNames() { return List.of("server", "tool", "args"); }
        public List<String> requiredArgs() { return List.of("server", "tool"); }
        public Risk risk() { return Risk.WRITE; }   // an MCP tool can mutate anything -> gated

        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            String server = Proc.str(args, "server");
            String tool = Proc.str(args, "tool");
            if (server == null) return ToolResult.fail("need 'server' (see mcp.list)");
            if (tool == null) return ToolResult.fail("need 'tool' (see mcp.list)");
            String argsJson = Proc.str(args, "args");
            try {
                McpClient c = McpClient.connect(server);
                String out = c.call(tool, argsJson);
                if (out != null && out.startsWith("ERROR:")) return ToolResult.fail(out.substring(6).strip());
                return ToolResult.ok(out == null || out.isBlank() ? "(no output)" : out);
            } catch (Exception e) {
                return ToolResult.fail("mcp.call failed: " + e.getMessage());
            }
        }
    }

    private static String firstLine(String s) {
        int nl = s.indexOf('\n');
        String line = nl >= 0 ? s.substring(0, nl) : s;
        return line.length() > 100 ? line.substring(0, 100) + "…" : line;
    }
}
