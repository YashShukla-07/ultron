import java.util.List;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

public class ClockTool implements Tool {

    public String name() {
        return "clock.now";
    }

  public String description() {
        return "Get the current date and time.";
    }

    public List<String> argNames() { return List.of(); }

    public Risk risk() {
         return Risk.SAFE;
    }
    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String now = LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        return ToolResult.ok(now);
    }
}
