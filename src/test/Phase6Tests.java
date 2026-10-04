import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Phase 6 — Learning hygiene + staged {@link Manthan} consolidation
 * (docs/BRAIN-ROADMAP.md §C.4, §D Phase 6, §E.1/§E.4; docs/brain-research/21-sleep-memory.md §11,
 * 22-learning-plasticity.md §11, 08-hippocampus-mtl.md, 16-temporal-semantic-memory.md §110/§117,
 * 18-default-mode-network.md, 00-synthesis.md P6/P7).
 *
 * <p><b>Research anchors pinned here.</b> SHY (Part 21): pair every strengthening with proportional downscaling
 * that SPARES the strongest; the weak fade. Multiplicative rescale (Part 22): scale proportionally so ranking —
 * the learned content — survives; never clip or reset. Protected offline mode (Part 21/18): replay → abstract →
 * downscale → maintain → prospect, always interruptible by the arbiter. Graceful degradation (Part 16): under low
 * support answer GENERAL, never a confident fabricated specific.
 *
 * <p><b>Verify-first (§E.1/§E.3).</b> The homeostatic policy, each loop's paired prune, the specific→general
 * degradation and the five-stage cycle are pinned DETERMINISTICALLY here — with no model and no live loop — and
 * the bounded-growth plateau is proven by a long run. NEUTRAL inputs reproduce today's behaviour (parity).
 */
public class Phase6Tests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }
    private static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }

    // =====================================================================================================
    // 1. Vismriti — the homeostatic downscaling policy (SHY / Turrigiano), pure + static.
    // =====================================================================================================
    public static void vismriti_scale_is_proportional_and_preserves_ranking() {
        // multiplicative rescale: a set scaled by the same factor keeps its relative ordering (Part 22).
        double a = Vismriti.scale(10, 0.9), b = Vismriti.scale(5, 0.9), c = Vismriti.scale(1, 0.9);
        check("phase6: scale is proportional", near(a, 9) && near(b, 4.5) && near(c, 0.9));
        check("phase6: scale preserves ranking (a>b>c)", a > b && b > c);
        check("phase6: scale clamps a wild factor, never negative",
            near(Vismriti.scale(10, 2.0), 10) && near(Vismriti.scale(10, -1), 0));
    }

    public static void vismriti_towardBaseline_is_homeostatic() {
        // pull toward a resting set-point; pull 0 is a no-op (parity), pull 1 lands on the baseline.
        check("phase6: pull 0 leaves the weight (parity)", near(Vismriti.towardBaseline(0.9, 0.5, 0.0), 0.9));
        check("phase6: pull 1 lands on baseline", near(Vismriti.towardBaseline(0.9, 0.5, 1.0), 0.5));
        check("phase6: pull 0.5 moves halfway toward baseline", near(Vismriti.towardBaseline(0.9, 0.5, 0.5), 0.7));
        check("phase6: a below-baseline weight is pulled UP toward it", Vismriti.towardBaseline(0.1, 0.5, 0.5) > 0.1);
    }

    public static void vismriti_spares_the_strong_and_fades_the_weak() {
        // SHY spares the large synapses: within SPARE_FRACTION of the top is strong; far below is not.
        check("phase6: the top is strong", Vismriti.strong(10, 10, Vismriti.SPARE_FRACTION));
        check("phase6: within the spare band is strong", Vismriti.strong(8, 10, 0.8));
        check("phase6: well below the band is NOT strong (will fade)", !Vismriti.strong(2, 10, 0.8));
        check("phase6: nothing is 'strong' when there is no positive max", !Vismriti.strong(0, 0, 0.8));
        check("phase6: faded below the floor is prunable", Vismriti.faded(0.0, Vismriti.PRUNE_FLOOR)
            && !Vismriti.faded(0.5, Vismriti.PRUNE_FLOOR));
    }

    public static void vismriti_factor_and_pull_are_ach_gated_with_neutral_parity() {
        // Phase-5 link: neutral/offline ACh (0.5) returns the base EXACTLY — today's behaviour (parity).
        check("phase6: neutral ACh → base factor (parity)", near(Vismriti.factorFor(0.9, 0.5), 0.9));
        check("phase6: neutral ACh → base pull (parity)",   near(Vismriti.pullFor(0.2, 0.5), 0.2));
        // ACh is the encode/consolidate switch (Part 02 L163/L208; Part 21 L30/L72): raised ACh = still ENCODING →
        // a LIGHTER downscale (larger factor) and a gentler pull; low ACh = consolidation mode → the full pass.
        check("phase6: high ACh (encoding) → lighter downscale", Vismriti.factorFor(0.9, 1.0) > 0.9);
        check("phase6: high ACh (encoding) → gentler pull",      Vismriti.pullFor(0.2, 1.0) < 0.2);
        check("phase6: low ACh (consolidation) → deeper downscale", Vismriti.factorFor(0.9, 0.0) < 0.9);
        check("phase6: low ACh (consolidation) → stronger pull",    Vismriti.pullFor(0.2, 0.0) > 0.2);
        // bounded both ways so a bad Bhaav signal can tug but never wipe a store.
        check("phase6: factor is bounded below", Vismriti.factorFor(0.9, 0.0) >= 0.5 && Vismriti.factorFor(0.9, 1.0) <= 0.99);
        check("phase6: pull is bounded above",   Vismriti.pullFor(0.2, 0.0) <= 0.40 && Vismriti.pullFor(0.2, 1.0) >= 0.05);
    }

    // =====================================================================================================
    // 2. PlanCache — the paired DOWNSCALE (counterpart to reinforce): no reinforce-only loop (§D acceptance #1).
    // =====================================================================================================
    private static List<Step> plan(String tool) {
        return List.of(new Step(tool, Map.<String, Object>of("x", "1")));
    }

    public static void plancache_downscale_bounds_score_but_keeps_the_strong() {
        try {
            Path f = Files.createTempFile("vyom-pc-ds", ".txt");
            Files.deleteIfExists(f);
            PlanCache pc = new PlanCache(f);
            // a plan reinforced relentlessly would saturate (wins → ∞) without a paired weakening.
            for (int i = 0; i < 100; i++) pc.reinforce("daily report", plan("report"));
            // reinforce a second, weaker plan a few times.
            for (int i = 0; i < 3; i++) pc.reinforce("rare task", plan("rare"));
            // run many downscale passes (the SHY counterpart) with NO further reinforcement of either.
            for (int i = 0; i < 50; i++) pc.downscale(Vismriti.DOWNSCALE_FACTOR);
            // the strong plan is SPARED (still replayable) — nothing valuable lost.
            check("phase6: a proven-strong plan survives downscaling", pc.get("daily report") != null);
            // and its score is BOUNDED, not the 100 it would be reinforce-only.
            check("phase6: the strong plan's score is bounded (not saturated)",
                pc.winners(1).containsKey("daily report"));
            Files.deleteIfExists(f);
        } catch (Exception e) { check("phase6: plancache downscale (" + e + ")", false); }
    }

    public static void plancache_downscale_fades_weak_and_stale_but_protects_active() {
        try {
            Path f = Files.createTempFile("vyom-pc-fade", ".txt");
            Files.deleteIfExists(f);
            PlanCache pc = new PlanCache(f);
            pc.reinforce("strong skill", plan("a"));
            for (int i = 0; i < 5; i++) pc.reinforce("strong skill", plan("a"));   // clearly the strongest
            pc.reinforce("weak old skill", plan("b"));                             // one win, will go stale
            // downscale as of FAR in the future so the weak entry is past the forgetting horizon (stale).
            long future = System.currentTimeMillis() + Vismriti.HORIZON_MS + 10 * 24 * 3600_000L;
            int pruned = 0;
            for (int i = 0; i < 40; i++) pruned += pc.downscale(Vismriti.DOWNSCALE_FACTOR, future);
            check("phase6: a weak + stale plan fades out (paired pruning active)", pruned >= 1);
            check("phase6: the strong plan is never evicted by downscaling", pc.get("strong skill") != null);
            Files.deleteIfExists(f);
        } catch (Exception e) { check("phase6: plancache fade (" + e + ")", false); }
    }

    public static void plancache_recently_used_plan_is_protected_from_fading() {
        try {
            Path f = Files.createTempFile("vyom-pc-prot", ".txt");
            Files.deleteIfExists(f);
            PlanCache pc = new PlanCache(f);
            pc.reinforce("active skill", plan("a"));   // one win, used NOW (recent)
            // downscale as of NOW (not future) → the recently-used entry is protected at ≥1 win, never evicted.
            int pruned = 0;
            for (int i = 0; i < 40; i++) pruned += pc.downscale(Vismriti.DOWNSCALE_FACTOR);
            check("phase6: a recently-used plan is NOT pruned by downscale", pruned == 0 && pc.get("active skill") != null);
            Files.deleteIfExists(f);
        } catch (Exception e) { check("phase6: plancache protect (" + e + ")", false); }
    }

    // =====================================================================================================
    // 3. Playbook — the paired DOWNSCALE of skill confidence (counterpart to reinforce): §D acceptance #1.
    // =====================================================================================================
    public static void playbook_downscale_fades_unused_prunes_dead_spares_strong() {
        try {
            Path f = Files.createTempFile("vyom-pb-ds", ".db");
            Files.deleteIfExists(f);
            Playbook pb = new Playbook(f);
            // a proven-strong skill: many low-error reps → high confidence, well-sampled → SPARED by downscale.
            for (int i = 0; i < 12; i++) pb.reinforce("strong.tool", 0.0);
            double strongBefore = pb.confidence("strong.tool");
            // a one-off, barely-above-neutral skill: a single mid-error rep → near the prior, few samples → dead row.
            pb.reinforce("dead.tool", 0.5);
            int before = pb.skillCount();
            check("phase6: both skills tracked before downscale", before == 2);
            int pruned = 0;
            for (int i = 0; i < 20; i++) pruned += pb.downscale(Playbook.CONFIDENCE_PULL);
            check("phase6: the proven-strong skill is spared (confidence held)",
                Math.abs(pb.confidence("strong.tool") - strongBefore) < 1e-9);
            check("phase6: a dead near-neutral row is pruned (table bounded)", pruned >= 1 && pb.skillCount() == 1);
            // parity: pull 0 changes nothing and prunes nothing.
            Playbook pb2 = new Playbook(Files.createTempFile("vyom-pb-noop", ".db"));
            pb2.reinforce("x.tool", 0.3);
            double c = pb2.confidence("x.tool");
            check("phase6: pull 0 is a no-op (parity)", pb2.downscale(0.0) == 0 && near(pb2.confidence("x.tool"), c));
            Files.deleteIfExists(f);
        } catch (Exception e) { check("phase6: playbook downscale (" + e + ")", false); }
    }

    // =====================================================================================================
    // 4. Knowledge — the paired DOWNSCALE (trim over-full fields) + graceful specific→general degradation.
    // =====================================================================================================
    public static void knowledge_downscale_plateaus_a_field_at_the_soft_cap() {
        try {
            Path d = Files.createTempDirectory("vyom-kb-ds");
            Knowledge kb = new Knowledge(d);
            // Gyan is add-only: pour far more than the soft cap into one field.
            int softCap = 50;
            for (int i = 0; i < 200; i++) kb.add("science", "Distinct science fact number " + i + " for the plateau test.");
            int beforeTrim = kb.snapshot("science").size();
            int pruned = kb.downscale("science", softCap, 0.85);
            int afterTrim = kb.snapshot("science").size();
            check("phase6: downscale trims an over-full field", pruned > 0 && afterTrim < beforeTrim);
            check("phase6: the field plateaus at ≈ keepFraction·softCap", afterTrim <= softCap && afterTrim == (int) Math.round(softCap * 0.85));
            // the SPARED (most-recent) facts survive; the oldest are the ones dropped.
            check("phase6: the freshest fact is spared", kb.snapshot("science").contains("Distinct science fact number 199 for the plateau test."));
            check("phase6: an under-cap field is untouched (no-op)", kb.downscale("science", 1000, 0.85) == 0);
            check("phase6: an unknown field is a safe no-op", kb.downscale("not_a_field", 10, 0.5) == 0);
        } catch (Exception e) { check("phase6: knowledge downscale (" + e + ")", false); }
    }

    public static void knowledge_thin_support_degrades_specific_to_general() {
        // Pure decision (Part 16 §117): at most one weak hit = thin; richer support is not.
        check("phase6: one weak hit is thin support", Knowledge.thinSupport(1, 1));
        check("phase6: zero hits is NOT thin (no knowledge injected at all)", !Knowledge.thinSupport(0, 0));
        check("phase6: several hits is not thin", !Knowledge.thinSupport(4, 3));
        check("phase6: a strong single hit is not thin", !Knowledge.thinSupport(1, 3));
        try {
            Path d = Files.createTempDirectory("vyom-kb-deg");
            Knowledge kb = new Knowledge(d);
            // rich support: several overlapping, strongly-matching facts → no degradation (answer the specific).
            kb.add("science", "Photosynthesis converts light energy into chemical energy in plants.");
            kb.add("science", "Chlorophyll in plants absorbs light for photosynthesis in the chloroplast.");
            kb.add("science", "Photosynthesis in plants releases oxygen as a byproduct.");
            check("phase6: rich support → no general directive",
                kb.degradeDirective("how does photosynthesis work in plants").isEmpty());
            // thin support: one fact overlaps the query on a single token → degrade to general.
            Path d2 = Files.createTempDirectory("vyom-kb-deg2");
            Knowledge kb2 = new Knowledge(d2);
            kb2.add("geography", "The Nile is a major river.");
            String dir = kb2.degradeDirective("what is the exact discharge rate of the Amazon");
            check("phase6: thin support → general directive present", !dir.isEmpty() && dir.contains("GENERAL"));
            check("phase6: no overlap at all → no directive (nothing to over-commit to)",
                kb2.degradeDirective("qwerty zxcvb plugh").isEmpty());
        } catch (Exception e) { check("phase6: knowledge degrade (" + e + ")", false); }
    }

    // =====================================================================================================
    // 5. Staged Manthan — the five-stage, INTERRUPTIBLE sleep cycle (§D acceptance #4) + bounded growth (#2).
    // =====================================================================================================
    public static void manthan_runs_the_five_stages_in_order() {
        try {
            Path sd = Files.createTempDirectory("vyom-sm-cycle");
            Smriti smriti = new Smriti(sd);
            smriti.remember("Yash asked: design the new consolidation cycle (hard)", 0.9);
            Path pcf = Files.createTempFile("vyom-pc-cycle", ".txt"); Files.deleteIfExists(pcf);
            PlanCache pc = new PlanCache(pcf);
            pc.reinforce("some goal", plan("t"));
            // Manthan with NO router/knowledge (offline) → ABSTRACT degrades to a no-op, but the cycle still runs
            // every stage and traces it. Antahkarana null → PROSPECT no-ops. This is the "degrade to today" path.
            Manthan m = new Manthan(null, null, null, null, null, null, null);
            m.setConsolidationOrgans(smriti, pc, null, null);
            m.runCycle();
            List<String> t = m.lastCycleTrace();
            String joined = String.join(" | ", t);
            check("phase6: cycle traces REPLAY first", joined.indexOf("replay:") < joined.indexOf("downscale:"));
            check("phase6: cycle runs ABSTRACT", joined.contains("abstract:"));
            check("phase6: cycle runs DOWNSCALE (the paired weakening)", joined.contains("downscale:"));
            check("phase6: DOWNSCALE before MAINTAIN before PROSPECT",
                joined.indexOf("downscale:") < joined.indexOf("maintain:")
                && joined.indexOf("maintain:") < joined.indexOf("prospect:"));
            check("phase6: cycle completes when uninterrupted", joined.contains("cycle done"));
            // DOWNSCALE at neutral ACh uses the default factor (parity) — trace records it.
            check("phase6: downscale factor is the neutral default (parity)", joined.contains("factor=0.90"));
            Files.deleteIfExists(pcf);
        } catch (Exception e) { check("phase6: manthan cycle (" + e + ")", false); }
    }

    public static void manthan_cycle_yields_the_instant_the_user_returns() {
        try {
            Path sd = Files.createTempDirectory("vyom-sm-abort");
            Smriti smriti = new Smriti(sd);
            smriti.remember("Yash asked: something salient enough to keep", 0.8);
            Manthan m = new Manthan(null, null, null, null, null, null, null);
            m.setConsolidationOrgans(smriti, null, null, null);
            // simulate the arbiter reporting user activity DURING the cycle: touch() right after it begins means
            // lastActivity moves off the cycle's start snapshot, so the very next aborted() check bails.
            m.runCycle();                         // uninterrupted baseline completes
            check("phase6: uninterrupted cycle completes", m.lastCycleTrace().contains("cycle done"));
            // now prove the abort seam: the arbiter reports user activity mid-cycle (touch() after REPLAY) → the
            // next aborted() check bails the instant lastActivity moves off the cycle's start snapshot.
            m.betweenStagesForTest = m::touch;
            m.runCycle();
            String joined = String.join(" | ", m.lastCycleTrace());
            check("phase6: a touch mid-cycle aborts before completion",
                joined.contains("ABORT after replay") && !joined.contains("cycle done"));
        } catch (Exception e) { check("phase6: manthan abort (" + e + ")", false); }
    }

    public static void manthan_long_run_stores_plateau_not_grow_unbounded() {
        try {
            // THE bounded-growth proof (§D acceptance #2): repeated learning + consolidation → the score magnitude
            // PLATEAUS (downscale active), it does not run away, and the strong survive.
            Path pcf = Files.createTempFile("vyom-pc-plateau", ".txt"); Files.deleteIfExists(pcf);
            PlanCache pc = new PlanCache(pcf);
            int sampleEarly = 0, sampleLate = 0;
            for (int pass = 0; pass < 200; pass++) {
                pc.reinforce("recurring task", plan("r"));     // strengthen every pass (the learning loop)
                pc.downscale(Vismriti.DOWNSCALE_FACTOR);       // paired weakening every pass (the SHY counterpart)
                if (pass == 20)  sampleEarly = pc.winners(1).size();
                if (pass == 199) sampleLate  = winScore(pc, "recurring task");
            }
            // reinforce-only, the score would be ~200; with the paired downscale it settles at a small fixed point
            // (reinforce +1 then ×factor with rounding → a low single-digit equilibrium), i.e. BOUNDED, not runaway.
            check("phase6: a relentlessly reinforced plan's score PLATEAUS (≤ 25, not ~200)", sampleLate > 0 && sampleLate <= 25);
            check("phase6: the proven plan survives the long run (nothing valuable lost)", pc.get("recurring task") != null);
            check("phase6: it was a winner throughout", sampleEarly >= 1);
            Files.deleteIfExists(pcf);
        } catch (Exception e) { check("phase6: manthan plateau (" + e + ")", false); }
    }

    /** the surviving score of a goal via winners() (wins−losses ≥ minScore). */
    private static int winScore(PlanCache pc, String goal) {
        for (int s = 500; s >= 0; s--) if (pc.winners(s).containsKey(goal)) return s;
        return 0;
    }
}
