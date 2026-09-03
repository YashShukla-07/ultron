import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class PluginTool implements Tool {

    private final String name, description, template;
    private final Risk risk;
    private final List<String> args;
    private final Backends backends;

    public PluginTool(String name, Risk risk, String description,
                      String template, List<String> args, Backends backends) {
        this.name = name;
        this.risk = risk;
        this.description = description;
        this.template = template;
        this.args = args;
        this.backends = backends;
    }

    public String name() { return name; }
    public String description() { return description; }
    public Risk risk() { return risk; }
    public List<String> argNames() { return args; }

    public ToolResult run(Map<String, Object> a) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String cmd = template;
        for (String arg : args) {
            Object v = a.get(arg);
            if (v == null) return ToolResult.fail("missing arg: " + arg);
            cmd = cmd.replace("{" + arg + "}", v.toString());
        }
        return backends.get("local").run(cmd);
    }

    public static PluginTool parse(String line, Backends backends) {
        line = line.strip();
        if (line.isEmpty() || line.startsWith("#")) return null;

        String[] parts = line.split("\\|");
        if (parts.length < 4) return null;

        String name = parts[0].strip();
        Risk risk;
        try { risk = Risk.valueOf(parts[1].strip().toUpperCase()); }
        catch (Exception e) { return null; }
        String desc = parts[2].strip();
        String template = parts[3].strip();

        List<String> args = new ArrayList<>();
        var m = java.util.regex.Pattern.compile("\\{(\\w+)\\}").matcher(template);
        while (m.find()) if (!args.contains(m.group(1))) args.add(m.group(1));

        return new PluginTool(name, risk, desc, template, args, backends);
    }
}