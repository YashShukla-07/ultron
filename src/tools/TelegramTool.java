import java.util.List;
import java.util.Map;

/**
 * telegram — send a message through your Telegram bot. WRITE, so the first send hits the Gate (and you can
 * "Always allow" it to make the messaging agent fully hands-free). The recipient is a Telegram chat id, which
 * you normally don't type: Sampark uses this to REPLY to whoever last messaged the bot (their chat id is
 * remembered by {@link Doot}), so "reply I'll be there" just works.
 */
public class TelegramTool implements Tool {

    public String name() { return "telegram"; }

    public String description() {
        return "Send a Telegram message via your bot. Args: to (the chat id), text. Needs TELEGRAM_BOT_TOKEN in "
             + "keys.env. Used to reply to whoever messaged the bot; you rarely type the chat id yourself.";
    }

    public List<String> argNames() { return List.of("op", "to", "text"); }
    public List<String> requiredArgs() { return List.of("to", "text"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() { return "send a Telegram message to a chat id via the bot (reply on Telegram)"; }

    public ToolResult run(Map<String, Object> a) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String to = Proc.str(a, "to");
        String text = Proc.str(a, "text");
        if (to == null) return ToolResult.fail("telegram needs 'to' (a chat id)");
        if (text == null) return ToolResult.fail("telegram needs 'text'");
        String err = Telegram.send(to, text);
        return err == null ? ToolResult.ok("Sent on Telegram.") : ToolResult.fail(err);
    }
}
