import java.util.ArrayList;
import java.util.List;

public class Validator {

    private final Registry registry;

    public Validator(Registry registry) { this.registry = registry; }

    public List<String> check(List<Step> steps) {
        List<String> problems = new ArrayList<>();
        int n = 0;
        for (Step step : steps) {
            n++;
            Tool tool = registry.get(step.tool());
            if (tool == null) {
                problems.add("step " + n + ": unknown tool '" + step.tool() + "'");
                continue;
            }
            List<String> allowed = tool.argNames();
            List<String> required = tool.requiredArgs();
            for (String given : step.args().keySet())
                if (!allowed.contains(given))
                    problems.add("step " + n + " (" + tool.name() + "): unexpected argument '" + given + "'");
            for (String need : required)
                if (!step.args().containsKey(need))
                    problems.add("step " + n + " (" + tool.name() + "): missing argument '" + need + "'");
        }
        return problems;
    }
}
