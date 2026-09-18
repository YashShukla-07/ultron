import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class Planner {

    public List<Step> plan(String goal) {

        String g = goal.toLowerCase();
        List<Step> steps = new ArrayList<>();

        if (g.contains("time") || g.contains("date")) {
            steps.add(new Step("clock.now", Map.of()));
        }

        if (g.contains("note") || g.contains("write")) {
            steps.add(new Step("fs.write", Map.of(
                    "path", "notes/planned.txt",
                    "content", goal + "\n")));
        }

        return steps;
    }
}
