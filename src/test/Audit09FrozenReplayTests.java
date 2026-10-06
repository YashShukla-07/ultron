import java.nio.file.Files;
import java.nio.file.Path;

/**
 * BRAIN-AUDIT finding #9 (MED) — <b>the frozen-replay guard was narrow</b>. {@code Jagat.embedsLiveValue} only
 * matched the Jagat ambient line or an {@code NN% (charging)} battery reading, so a DATE-DERIVED answer slipped
 * through: "how many days are left until christmas" is not {@code needsFresh} and not a live-state question, so it
 * is cacheable, and the answer "From today (YYYY-MM-DD) there are 82 days…" was NOT flagged — it would settle as a
 * reflex with a 365-day TTL and replay a stale countdown next year. Phase 0 AC#3 held only for the two formats.
 *
 * <p><b>Research.</b> §B.1 — P2; Part 08 "memory answers what WAS; only perception answers what IS." A value computed
 * from today's date is a perception of "now", not a settled fact.
 *
 * <p><b>The fix.</b> {@code embedsLiveValue} also catches TODAY's exact date in the answer and a "&lt;N&gt; day/week/
 * month/year(s)" figure next to a relative-time cue (left/until/ago/old/…) — a countdown, an elapsed span, an age.
 *
 * <p>A DETERMINISTIC INTEGRATION test through the REAL {@link Pratibha} learn → recall reflex path. The answers are
 * HIGH-confidence and the questions pass the question-side {@code cacheable} gate (reproducing exactly why the
 * answer-side guard is the one that must catch them), so before the fix they WOULD have frozen; after, they are
 * refused — while a genuinely stable fact still caches, proving the guard did not over-broaden.
 */
public class Audit09FrozenReplayTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void a09_date_derived_answers_are_never_frozen_as_a_reflex() throws Exception {
        Path dir = Files.createTempDirectory("vyom-a09");
        Pratibha p = new Pratibha(dir.resolve("pratibha"));
        String today = java.time.LocalDate.now().toString();

        // (1) a COUNTDOWN answer anchored on today's date — the finding's exact example.
        String qXmas = "how many days are left until christmas";
        String aXmas = "From today (" + today + ") there are 82 days until Christmas.";
        check("a09: the countdown question itself looks stable (passes the question-side cacheable gate)",
                Pratibha.stable(qXmas));
        check("a09 AFTER: the date-anchored countdown answer is flagged as a live value", Jagat.embedsLiveValue(aXmas));
        p.learn(qXmas, aXmas);
        check("a09 AFTER: the countdown answer is NOT settled as a reflex (recall stays null)", p.recall(qXmas) == null);

        // (2) an AGE answer computed from a birth year — the finding's second example.
        String qAge = "how old is someone born in 1990";
        String aAge = "Someone born in 1990 is 36 years old this year.";
        check("a09: the age question itself looks stable", Pratibha.stable(qAge));
        check("a09 AFTER: the '36 years old' answer is flagged as a time-relative value", Jagat.embedsLiveValue(aAge));
        p.learn(qAge, aAge);
        check("a09 AFTER: the age answer is NOT settled as a reflex", p.recall(qAge) == null);

        check("a09: neither date-derived answer was cached (the fast lane can't replay a stale 'now')", p.size() == 0);

        // (3) a GENUINELY STABLE fact still caches — the guard did not over-broaden (no false silence of the cache).
        String qCap = "what is the capital of france";
        String aCap = "Paris is the capital of France.";
        check("a09: a stable fact is NOT flagged as a live value", !Jagat.embedsLiveValue(aCap));
        p.learn(qCap, aCap);
        check("a09 CONTROL: a genuinely stable answer still settles as a reflex", aCap.equals(p.recall(qCap)));

        // (4) a stable fact that merely MENTIONS a span without a relative cue is still cacheable.
        String qWeek = "how many days are in a week";
        String aWeek = "There are 7 days in a week.";
        check("a09: a fixed span with no relative-time cue is NOT flagged", !Jagat.embedsLiveValue(aWeek));
    }
}
