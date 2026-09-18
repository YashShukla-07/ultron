import java.util.List;
import java.util.Map;

/**
 * self.dataset - grow Vyom's OFFLINE training dataset from his own proven successes. It asks {@link Sadhana} to
 * mine {@link PlanCache}'s winning goal -> plan pairs into new, deduplicated, quality-gated fine-tuning examples
 * and append them to {@code models/train/data/train.jsonl}. It only prepares DATA - it never trains (that stays a
 * separate, opt-in, compute-heavy step). SAFE: it reads a learned store and writes one file inside Vyom's own
 * boundary, no world action and no compute.
 */
public class TrainDataTool implements Tool {

    private final Sadhana sadhana;

    public TrainDataTool(Sadhana sadhana) { this.sadhana = sadhana; }

    public String name() { return "self.dataset"; }
    public String description() {
        return "Grow Vyom's offline training dataset from his OWN proven successful plans (goal -> plan pairs that "
             + "have actually worked). Appends new, deduped, quality-gated examples to the training data. This only "
             + "prepares data - it does NOT train a model.";
    }
    public List<String> argNames() { return List.of(); }
    public Risk risk() { return Risk.SAFE; }   // reads PlanCache + writes a data file inside the boundary; no compute
    public String planHint() { return "grow/update Vyom's own offline training dataset from his proven plans (prepares data only, never trains)"; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        if (!sadhana.pipelinePresent())
            return ToolResult.ok("The training pipeline folder (models/train/data) isn't present here, so there's "
                    + "nothing to write to. It lives in the project checkout, where retraining is done.");
        int n = sadhana.export();
        return ToolResult.ok(n == 0
            ? "No new training examples to add - the dataset already covers Vyom's proven plans."
            : "Added " + n + " new example" + (n == 1 ? "" : "s") + " from proven plans to the offline training "
              + "dataset. Run models/train/train.sh when you want to retrain his offline model.");
    }
}
