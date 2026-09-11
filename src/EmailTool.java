import java.util.List;
import java.util.Map;

/**
 * email.send - compose and send a message through the user's configured Mail.app account via
 * AppleScript. Fills the "no email" gap. WRITE and outbound: sending a message on the user's behalf
 * always goes through the Gate for approval. By default the draft is sent; set send=false to leave it
 * open in Mail for the user to review and send manually (safer default for unattended runs).
 */
public class EmailTool implements Tool {

    public String name() { return "email.send"; }

    public String description() {
        return "Send an email via the macOS Mail app. Args: to (recipient address, required), subject, "
             + "body, optional cc, and send ('true' to send immediately, 'false' to just open a draft for "
             + "review - default true). Uses whichever account Mail is signed into.";
    }

    public List<String> argNames() { return List.of("to", "subject", "body", "cc", "send"); }
    public List<String> requiredArgs() { return List.of("to"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String to = Proc.str(args, "to");
        if (to == null) return ToolResult.fail("need 'to' (recipient address)");
        String subject = Proc.str(args, "subject"); if (subject == null) subject = "";
        String body = Proc.str(args, "body"); if (body == null) body = "";
        String cc = Proc.str(args, "cc");
        String sendArg = Proc.str(args, "send");
        boolean send = sendArg == null || sendArg.equalsIgnoreCase("true");

        StringBuilder s = new StringBuilder();
        s.append("tell application \"Mail\"\n");
        s.append("  set m to make new outgoing message with properties {subject:").append(Osa.quote(subject))
         .append(", content:").append(Osa.quote(body)).append(", visible:true}\n");
        s.append("  tell m\n");
        s.append("    make new to recipient at end of to recipients with properties {address:")
         .append(Osa.quote(to)).append("}\n");
        if (cc != null) s.append("    make new cc recipient at end of cc recipients with properties {address:")
                         .append(Osa.quote(cc)).append("}\n");
        s.append("  end tell\n");
        if (send) s.append("  send m\n");
        s.append("end tell\n");
        s.append("return ").append(send ? "\"sent\"" : "\"draft opened\"");

        ToolResult r = Osa.run(s.toString(), 30);
        if (!r.ok()) return r;
        return ToolResult.ok((send ? "email sent to " : "draft opened for ") + to);
    }
}
