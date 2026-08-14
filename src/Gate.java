import java.util.Scanner;

public class Gate {

    /** How approval is requested. The terminal uses stdin; the GUI supplies a dialog. */
    public interface Approver { boolean approve(Tool tool, Step step); }

    private final Scanner in;
    private Approver approver;   // null -> fall back to stdin (terminal)

    public Gate(Scanner in) {
        this.in = in;
    }

    /** Route approval prompts somewhere other than stdin (e.g. a GUI dialog). */
    public void setApprover(Approver a) { this.approver = a; }

    public boolean approve(Tool tool, Step step) {

        if (tool.risk() == Tool.Risk.SAFE) {
            return true;
        }

        // GUI (or any custom) approver takes over when set
        if (approver != null) {
            return approver.approve(tool, step);
        }

        // terminal fallback: ask on stdin
        System.out.println();
        System.out.println("  APPROVAL NEEDED");
        System.out.println("    tool: " + tool.name() + "  [" + tool.risk() + "]");
        System.out.println("    args: " + step.args());
        System.out.print("    allow? (y/n) ");

        if (!in.hasNextLine()) return false;
        String answer = in.nextLine().strip().toLowerCase();
        return answer.equals("y");
    }
}
