import java.util.Scanner;

/**
 * VyomLearn - the HEADLESS background-learning daemon. Vyom's mind (Gyan gathering, Manthan consolidation,
 * Antahkarana mulling, Kaal) already runs inside {@link VyomCore}; this entry point builds that core with NO
 * GUI and keeps it alive, so Vyom keeps learning even when the app window is closed - constantly, until it is
 * toggled off or the Mac logs out / shuts down.
 *
 * There is no user activity in this process, so the daemons are always "idle" and gather/consolidate at full
 * pace. It is launched (and kept running across the whole login session) by a macOS LaunchAgent that
 * {@link BackgroundLearning} installs when the toggle is turned on; it self-exits cleanly the moment the toggle
 * is turned off. Answering questions still happens in the real app - this process only LEARNS.
 */
public final class VyomLearn {

    private VyomLearn() {}

    // Poll cadence. Must stay comfortably BELOW the mind daemons' idle windows (Manthan 45s, Antahkarana 60s):
    // while the GUI app is up we keep our own daemons deferred by feeding them a fresh "user is active" touch
    // every cycle, so 30s < 45s guarantees the deferral never lapses between touches.
    private static final long POLL_MS = 30_000;   // check the toggle this often so an OFF stops it promptly

    public static void main(String[] args) throws Exception {
        if (!BackgroundLearning.enabled()) {
            System.out.println("Vyom background learning is OFF - nothing to do.");
            return;
        }
        System.out.println("Vyom background learning: starting the mind headless (no GUI)…");
        VyomCore core = new VyomCore(new Scanner(""), name -> {});   // constructor starts the mind's daemons

        Lifecycle.atExit("mind (headless learner)", Lifecycle.Kind.MIND, new Runnable() { public void run() {
            try { core.mastak.stop(); } catch (Throwable ignore) {}
        } });

        // Stay alive for the whole login session; poll the toggle so turning it OFF stops learning promptly.
        while (BackgroundLearning.enabled()) {
            // Stand down while the GUI app is running: ITS mind daemons do the learning then (and already pause
            // during a task via mastak.touch()), so learning must not run in both processes at once. We keep OUR
            // daemons deferred by feeding them the very same "user is active" touch the app uses. When the app is
            // closed the touches stop, our daemons see idle, and background learning resumes here - which is this
            // process's whole reason to exist. Net: exactly one mind learns, and never during an active task.
            if (Presence.appAlive()) core.mastak.touch();
            try { Thread.sleep(POLL_MS); } catch (InterruptedException e) { break; }
        }
        System.out.println("Vyom background learning: toggled off - stopping.");
        try { core.mastak.stop(); } catch (Throwable ignore) {}
        System.exit(0);
    }
}
