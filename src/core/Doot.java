import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Doot ("messenger / envoy") — Vyom's background messaging agent.
 *
 * It watches your inbound channels and, the moment a new message arrives, does two things:
 *   1. NOTIFIES you (a transcript line + a macOS banner), via the sink the UI wires in.
 *   2. Updates {@link Sampark}'s reply-context, so a bare "reply I'll be there" goes straight back to that
 *      person on that channel — no platform, no chat id to type.
 *
 * Today it listens on Telegram (the one channel that supports fully hands-free send AND receive with no OS
 * permission). It only runs when a channel is configured — no {@code TELEGRAM_BOT_TOKEN} means no thread at
 * all. The poller is a single daemon thread, bounded and interrupt-clean, and every failure is logged (never
 * fatal). More channels (iMessage via chat.db, …) slot in as additional watchers here.
 */
public final class Doot {

    private final Sampark sampark;
    private final java.util.function.BiConsumer<String, String> onMessage;   // (fromLabel, text)
    private volatile boolean running;
    private Thread thread;
    private long tgOffset;

    public Doot(Sampark sampark, java.util.function.BiConsumer<String, String> onMessage) {
        this.sampark = sampark;
        this.onMessage = onMessage;
    }

    public boolean active() { return running; }

    /** Start listening if a channel is configured; a no-op otherwise (and idempotent). */
    public synchronized void start() {
        if (running || !Telegram.configured()) return;
        tgOffset = loadOffset();
        running = true;
        thread = new Thread(this::loop, "doot-messaging");
        thread.setDaemon(true);
        thread.start();
    }

    public synchronized void stop() {
        running = false;
        if (thread != null) thread.interrupt();
    }

    private void loop() {
        while (running) {
            try {
                for (Telegram.Update u : Telegram.poll(tgOffset, 20)) {
                    tgOffset = u.updateId() + 1;         // advance past what we've seen (persisted, so no repeats)
                    saveOffset(tgOffset);
                    sampark.remember(u.from(), u.chatId(), "telegram");   // "reply …" now targets this chat
                    if (onMessage != null) onMessage.accept(u.from() + " · Telegram", u.text());
                }
            } catch (Exception e) {
                Fault.note("doot: telegram poll", e);
                sleep(5000);   // back off on error so a flapping network doesn't spin
            }
        }
    }

    // last seen Telegram update_id + 1, persisted so a restart doesn't re-notify old messages
    private static Path offsetFile() { return Path.of(AppDirs.workspace(), "telegram.offset"); }

    private static long loadOffset() {
        try { return Long.parseLong(Files.readString(offsetFile()).strip()); }
        catch (Exception e) { return 0; }
    }

    private static void saveOffset(long o) {
        try { Files.writeString(offsetFile(), Long.toString(o)); } catch (Exception ignore) {}
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
