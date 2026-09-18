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
 * It listens on Telegram and, when explicitly enabled, incoming iMessage. iMessage access is opt-in because
 * macOS's chat database is private: {@code VYOM_IMESSAGE_WATCH=1} plus Full Disk Access are both required.
 * The poller is a single daemon thread, bounded and interrupt-clean; a channel being unavailable never stops
 * the other channel from working.
 */
public final class Doot {

    private final Sampark sampark;
    private final java.util.function.BiConsumer<String, String> onMessage;   // (fromLabel, text)
    private volatile boolean running;
    private Thread thread;
    private long tgOffset;
    private long imessageRowId;
    private boolean telegramEnabled;
    private boolean imessageEnabled;

    public Doot(Sampark sampark, java.util.function.BiConsumer<String, String> onMessage) {
        this.sampark = sampark;
        this.onMessage = onMessage;
    }

    public boolean active() { return running; }

    /** Start listening if a channel is configured; a no-op otherwise (and idempotent). */
    public synchronized void start() {
        if (running) return;
        telegramEnabled = Telegram.configured();
        imessageEnabled = false;
        if (telegramEnabled) tgOffset = loadTelegramOffset();

        // On a first opt-in we begin at the current newest row, so old private messages are never replayed.
        // On later starts the persisted cursor closes the gap between app launches without duplicate notices.
        if (Imessage.enabled()) {
            Long max = Imessage.maxRowId();
            if (max != null) {
                long saved = loadImessageOffset();
                imessageRowId = saved > 0 ? saved : max;
                if (saved <= 0) saveImessageOffset(imessageRowId);
                imessageEnabled = true;
            }
        }
        if (!telegramEnabled && !imessageEnabled) return;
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
                if (telegramEnabled) {
                    // Keep Telegram's normal efficient long-poll when it is the only source. When iMessage is
                    // also enabled, use a short poll so a local incoming message is surfaced promptly too.
                    int wait = imessageEnabled ? 5 : 20;
                    for (Telegram.Update u : Telegram.poll(tgOffset, wait)) {
                        tgOffset = u.updateId() + 1;         // advance past what we've seen (persisted, so no repeats)
                        saveTelegramOffset(tgOffset);
                        sampark.remember(u.from(), u.chatId(), "telegram");   // "reply …" now targets this chat
                        if (onMessage != null) onMessage.accept(u.from() + " · Telegram", u.text());
                    }
                }
                if (imessageEnabled) {
                    java.util.List<Imessage.Msg> messages = Imessage.since(imessageRowId);
                    // Null means Messages access became unavailable. Keep the watcher alive: permission can be
                    // restored while Vyom is open, and Telegram (if configured) must continue uninterrupted.
                    if (messages != null) for (Imessage.Msg m : messages) {
                        imessageRowId = Math.max(imessageRowId, m.rowId());
                        saveImessageOffset(imessageRowId);
                        String from = m.handle().isBlank() ? "someone" : m.handle();
                        sampark.remember(from, m.handle(), "imessage");
                        if (onMessage != null) onMessage.accept(from + " · iMessage", m.text());
                    }
                }
                if (!telegramEnabled) sleep(2000);  // avoid a busy loop when iMessage is the only enabled source
            } catch (Exception e) {
                Fault.note("doot: messaging poll", e);
                sleep(5000);   // back off on error so a flapping network doesn't spin
            }
        }
    }

    // last seen Telegram update_id + 1, persisted so a restart doesn't re-notify old messages
    private static Path telegramOffsetFile() { return Path.of(AppDirs.workspace(), "telegram.offset"); }
    // last read Messages database row id; only written after the user explicitly opted in to this source
    private static Path imessageOffsetFile() { return Path.of(AppDirs.workspace(), "imessage.offset"); }

    private static long loadTelegramOffset() { return loadOffset(telegramOffsetFile()); }
    private static long loadImessageOffset() { return loadOffset(imessageOffsetFile()); }
    private static long loadOffset(Path file) {
        try { return Long.parseLong(Files.readString(file).strip()); }
        catch (Exception e) { return 0; }
    }

    private static void saveTelegramOffset(long o) { saveOffset(telegramOffsetFile(), o); }
    private static void saveImessageOffset(long o) { saveOffset(imessageOffsetFile(), o); }
    private static void saveOffset(Path file, long offset) {
        try { AppDirs.writeAtomic(file, Long.toString(offset)); } catch (Exception ignore) {}
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
