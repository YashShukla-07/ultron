import java.util.Scanner;

public class Gate {

    private final Scanner in;

    public Gate(Scanner in) {
        this.in = in;
    }

    public boolean approve(Tool tool, Step step) {

        if (tool.risk() == Tool.Risk.SAFE) {
            return true;
        }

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