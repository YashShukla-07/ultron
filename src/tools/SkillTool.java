import java.util.List;
import java.util.Map;

/**
 * Skill tools - expose {@link SkillLoader} to the planner as two SAFE, read-only tools:
 *
 *   - {@code skill.list} - see which authored capability packs exist (name + one-line description only).
 *   - {@code skill.load} - pull one skill's full instructions into the working context, to follow now.
 *
 * Both are SAFE: they only read instruction files. Whatever the loaded skill then tells Vyom to DO still
 * flows through the normal planner + Gate, so a skill can guide but never bypass approval.
 */
public final class SkillTool {

    private SkillTool() {}

    /** skill.list - the catalogue (cheap, progressive disclosure). */
    public static final class ListTool implements Tool {
        public String name() { return "skill.list"; }
        public String description() {
            return "List Vyom's authored Skills - reusable capability packs (a procedure or house style written "
                 + "by hand). Shows each skill's name and one-line description. Load a relevant one with "
                 + "skill.load before doing a task it covers.";
        }
        public List<String> argNames() { return List.of(); }
        public List<String> requiredArgs() { return List.of(); }
        public Risk risk() { return Risk.SAFE; }

        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            List<SkillLoader.Skill> skills = SkillLoader.all();
            if (skills.isEmpty())
                return ToolResult.ok("No skills yet. Add Markdown files with name/description frontmatter to "
                        + SkillLoader.dirs().get(0) + " to teach Vyom reusable procedures.");
            StringBuilder sb = new StringBuilder("Available skills:\n");
            for (SkillLoader.Skill s : skills) {
                sb.append("• ").append(s.name());
                if (!s.description().isBlank()) sb.append(" — ").append(s.description());
                sb.append('\n');
            }
            return ToolResult.ok(sb.toString().strip());
        }
    }

    /** skill.load - the full instructions for one skill. */
    public static final class LoadTool implements Tool {
        public String name() { return "skill.load"; }
        public String description() {
            return "Load one Skill's full instructions so you can follow them. Arg: name (required, from "
                 + "skill.list). Returns the skill's procedure/guidance text; then carry it out with the normal "
                 + "tools (each step still gated as usual).";
        }
        public List<String> argNames() { return List.of("name"); }
        public List<String> requiredArgs() { return List.of("name"); }
        public Risk risk() { return Risk.SAFE; }

        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            String name = Proc.str(args, "name");
            if (name == null) return ToolResult.fail("need 'name' (see skill.list)");
            SkillLoader.Skill s = SkillLoader.find(name);
            if (s == null) return ToolResult.fail("no skill named '" + name + "' (see skill.list)");
            StringBuilder sb = new StringBuilder("SKILL: ").append(s.name()).append('\n');
            if (!s.description().isBlank()) sb.append(s.description()).append("\n");
            sb.append("\n").append(s.body());
            return ToolResult.ok(sb.toString().strip());
        }
    }
}
