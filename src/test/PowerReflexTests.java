/**
 * Power-state interoception reflex (follow-up to the BRAIN-AUDIT fix pass — the live run exposed "am I charging?"
 * being routed to the agentic PLANNER, which proposed a `system_profiler` shell step while Jagat already held the
 * battery fresh). A power-STATE question is a live read of Vyom's OWN machine (Part 10 insula/interoception; §B.1),
 * so it is now answered by a model-free reflex in {@code VyomEngine.runInner} straight from {@code Jagat.battery} —
 * never the planner — mirroring the time/date and self-state reflexes.
 *
 * <p>Deterministic unit tests of the two pure pieces the reflex is built from: the routing gate
 * ({@code Jagat.isPowerStateQuestion}) and the answer builder ({@code Jagat.chargingAnswer}). No model, no hardware.
 */
public class PowerReflexTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void power_state_questions_route_to_the_reflex_not_the_planner() {
        // genuine current-state power questions → reflex (so they never reach the planner)
        check("power: 'am i charging?' is a power-state question", Jagat.isPowerStateQuestion("am i charging?"));
        check("power: 'is my laptop plugged in' is a power-state question", Jagat.isPowerStateQuestion("is my laptop plugged in"));
        check("power: 'what's my battery level' is a power-state question", Jagat.isPowerStateQuestion("what's my battery level"));
        check("power: 'how much battery do i have left' is a power-state question", Jagat.isPowerStateQuestion("how much battery do i have left"));

        // CONCEPTUAL questions that merely mention charging/batteries are NOT power-state — they want an explanation
        // and must fall through to normal answering (no false reflex firing).
        check("power: 'how does charging work' is NOT a power-state question (conceptual)", !Jagat.isPowerStateQuestion("how does charging work"));
        check("power: 'what is a battery made of' is NOT a power-state question", !Jagat.isPowerStateQuestion("what is a battery made of"));
        check("power: 'why do batteries degrade over time' is NOT a power-state question", !Jagat.isPowerStateQuestion("why do batteries degrade over time"));
        check("power: an unrelated lookup is NOT a power-state question", !Jagat.isPowerStateQuestion("what is the capital of france"));
    }

    public static void charging_answer_is_direct_and_honest() {
        check("power: a charging reading → a plugged-in answer with the %",
                "Yes — you're plugged in and charging, battery at 47%.".equals(Jagat.chargingAnswer("47% (charging)")));
        check("power: a plain reading → an on-battery answer with the %",
                "No — you're on battery, at 47%.".equals(Jagat.chargingAnswer("47%")));
        check("power: a 100% charged reading still reads as plugged in",
                Jagat.chargingAnswer("100% (charging)").startsWith("Yes") && Jagat.chargingAnswer("100% (charging)").contains("100%"));
        check("power: no reading (no battery / probe failed) → null, so the caller falls through to normal handling",
                Jagat.chargingAnswer(null) == null && Jagat.chargingAnswer("") == null);
    }
}
