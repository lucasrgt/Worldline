import java.util.Locale;

/** Classifies RANDOM-TICK waits and attaches exact Beta 1.7.3 failure probabilities and 1e-9 bounds. */
final class RandomTickClassifier {
    static final String LOCKSTEP_FIX = "move to server-simulation lockstep, where Random is seeded";

    private RandomTickClassifier() { }

    static WaitRecord classify(WaitScanner.RawWait w) {
        String s = w.scenario(), ev = w.event().toLowerCase(Locale.ROOT);
        int ticks = w.numericBound() > 0 ? (int) w.numericBound() : 0;

        if (w.kind().equals("MUSHROOM_SPREAD")) {
            int windowTicks = ticks > 0 ? ticks : 92000;
            double pRow = RandomTickMath.anyHitFail(windowTicks, 181.0D * RandomTickMath.DRAW_PROB / 1800.0D);
            double pTwo = -Math.expm1(2.0D * Math.log1p(-pRow));
            long n9 = RandomTickMath.anyHitBound(181.0D * RandomTickMath.DRAW_PROB / 1800.0D);
            return rt(w, windowTicks + "x2", "client-ticks", "4-deck mushroom spread (181 pairs)", pTwo, n9,
                    LOCKSTEP_FIX + " (or " + n9 + " ticks/row for <1e-9)");
        }
        if (s.equals("m574-mushroom-spread-set") && w.kind().equals("WSA") && ev.contains("mushroom")) {
            double p = RandomTickMath.anyHitFail(ticks, 46.0D * RandomTickMath.DRAW_PROB / 1800.0D);
            long n9 = RandomTickMath.anyHitBound(46.0D * RandomTickMath.DRAW_PROB / 1800.0D);
            return rt(w, String.valueOf(ticks), "polls", "dark mushroom spread (46 pairs)", p, n9,
                    LOCKSTEP_FIX + " (or " + n9 + " ticks for <1e-9)");
        }
        if (s.equals("m577-wheat-light-halt-set") && w.kind().equals("WSA") && ev.contains("wheat")) {
            double p = RandomTickMath.wheatDryToWetFail(ticks, 3);
            long n9 = RandomTickMath.wheatDryToWetBound(3);
            return rt(w, String.valueOf(ticks), "polls", "3 lit wheat age 0->1 (dry->wet)", p, n9,
                    LOCKSTEP_FIX + " (or bound=" + n9 + " ticks, or pre-hydrate 3x3 wet farmland)");
        }
        if (s.equals("m571-redstone-ore-glow-set") && w.kind().equals("WSA")
                && w.method().equals("awaitWorld") && w.site().contains("awaitOre") && ev.contains("dark")) {
            int n = ticks > 0 ? ticks : 9600;
            double p = RandomTickMath.singleStageAllFail(n, 1, RandomTickMath.DRAW_PROB);
            long n9 = RandomTickMath.singleStageAllBound(1, RandomTickMath.DRAW_PROB);
            return rt(w, String.valueOf(n), "polls", "glowing redstone ore 74->73 fade", p, n9,
                    "bound=" + n + " ticks (<1e-9); or " + LOCKSTEP_FIX);
        }
        if (s.equals("m609-sapling-dark-halt-set") && w.kind().equals("WSA") && ev.contains("sapling")) {
            double p = RandomTickMath.anyHitFail(ticks, 7.0D * RandomTickMath.DRAW_PROB / 30.0D);
            long n9 = RandomTickMath.anyHitBound(7.0D * RandomTickMath.DRAW_PROB / 30.0D);
            return rt(w, String.valueOf(ticks), "polls", "7 lit saplings stage bit-8", p, n9,
                    LOCKSTEP_FIX + " (or " + n9 + " ticks for <1e-9)");
        }
        if (s.equals("m575-grass-die-cover-set") && w.kind().equals("WSA") && ev.contains("grass die")) {
            double p = RandomTickMath.singleStageAllFail(ticks, 1, RandomTickMath.DRAW_PROB / 4.0D);
            long n9 = RandomTickMath.singleStageAllBound(1, RandomTickMath.DRAW_PROB / 4.0D);
            return rt(w, String.valueOf(ticks), "polls", "covered grass die-off 2->3", p, n9,
                    "raise bound to " + n9 + " ticks (or add covered plots), or " + LOCKSTEP_FIX);
        }
        if (s.equals("m608-farmland-dry-set") && w.kind().equals("WSA") && ev.contains("farmland dry")) {
            double p = RandomTickMath.singleStageAllFail(ticks, 1, RandomTickMath.DRAW_PROB / 5.0D);
            long n9 = RandomTickMath.singleStageAllBound(1, RandomTickMath.DRAW_PROB / 5.0D);
            return rt(w, String.valueOf(ticks), "polls", "dry farmland 60:0->3:0", p, n9,
                    "raise bound to " + n9 + " ticks (or add dry plots), or " + LOCKSTEP_FIX);
        }
        if ((s.equals("m156-farmland-hydration") || s.equals("m179-wheat")
                || s.equals("m354-farmland-hydrate-set")) && w.kind().equals("WSA") && ev.contains("farmland")) {
            double p = RandomTickMath.anyHitFail(ticks, 4.0D * RandomTickMath.DRAW_PROB / 5.0D);
            long n9 = RandomTickMath.anyHitBound(4.0D * RandomTickMath.DRAW_PROB / 5.0D);
            return rt(w, String.valueOf(ticks), "polls", "4-plot farmland hydration 60:0->60:7", p, n9,
                    "requiresSelfNotify[60]=false omits Packet53 (100% awaitWorld fail); verify via relogin"
                    + " + bound=" + n9 + " ticks, or " + LOCKSTEP_FIX);
        }
        if (s.equals("m566-grass-spread-set") && w.kind().equals("WSA") && ev.contains("grass spread")) {
            double p = RandomTickMath.anyHitFail(ticks, 17.0D * RandomTickMath.DRAW_PROB / 45.0D);
            long n9 = RandomTickMath.anyHitBound(17.0D * RandomTickMath.DRAW_PROB / 45.0D);
            return rt(w, String.valueOf(ticks), "polls", "grass spread 3->2 (17 source-target pairs)", p, n9,
                    "raise bound to " + n9 + " ticks, or " + LOCKSTEP_FIX);
        }
        return classifyPlantsFireAndMelt(w, s, ev, ticks);
    }

    private static WaitRecord classifyPlantsFireAndMelt(WaitScanner.RawWait w, String s, String ev, int ticks) {
        if (s.equals("m159-sugar-cane") && w.kind().equals("WSA") && w.method().equals("awaitBlockOrNull")) {
            double p = RandomTickMath.multiStagePlantFail(ticks, 16);
            long n9 = RandomTickMath.multiStagePlantBound(16, 0, 1);
            return rt(w, String.valueOf(ticks), "polls", "1 sugar cane 16-stage growth", p, n9,
                    "raise bound to " + n9 + " ticks (or plant >=3 canes), or " + LOCKSTEP_FIX);
        }
        if ((s.equals("m305-plant-growth") || s.equals("m384-cactus-sugar-set"))
                && w.kind().equals("WSA") && ev.contains("cactus")) {
            double p1 = RandomTickMath.multiStagePlantFail(ticks, 16);
            double p = 1.0D - (1.0D - p1 * p1) * (1.0D - p1 * p1 * p1);
            long n9 = RandomTickMath.multiStagePlantBound(16, 2, 3);
            return rt(w, String.valueOf(ticks), "polls", "2 cactus + 3 cane 16-stage growth", p, n9,
                    "raise bound to " + n9 + " ticks, or " + LOCKSTEP_FIX);
        }
        if (s.equals("m343-fire-family-set") && w.kind().equals("WSA")
                && w.method().equals("awaitWorld") && ev.contains("wool consumption")) {
            double[] res = RandomTickMath.fireWoolMarkov(ticks + 48);
            return rt(w, String.valueOf(ticks), "polls", "netherrack fire wool consumption",
                    res[0], (long) res[1], "bound=" + ticks + " ticks (<1e-9); or " + LOCKSTEP_FIX);
        }
        if (s.equals("m152-fire-wool-consumption") && w.kind().equals("SUSTAIN") && ticks >= 1000) {
            double[] res = RandomTickMath.fireWoolMarkov(ticks + 8);
            return rt(w, String.valueOf(ticks), "client-ticks", "netherrack fire wool consumption",
                    res[0], (long) res[1], "poll awaitBlock instead of fixed sustainTicks(" + ticks
                    + ") with bound=" + (long) res[1] + " ticks, or " + LOCKSTEP_FIX);
        }
        if (s.equals("m594-netherrack-fire-persist-set") && w.kind().equals("WSA")
                && w.method().equals("awaitWorld") && ev.contains("plank fire")) {
            double[] res = RandomTickMath.firePlankExpire(ticks + 48);
            return rt(w, String.valueOf(ticks), "polls", "plank fire expiry",
                    res[0], (long) res[1], "bound=" + ticks + " ticks (<1e-9); or " + LOCKSTEP_FIX);
        }
        if (s.equals("m413-fire-spread-set") && w.kind().equals("WSA") && ev.contains("fire spread")) {
            double[] res = RandomTickMath.firePlankSpreadMarkov(ticks);
            return rt(w, String.valueOf(ticks), "polls", "fire spread to plank+leaf+wool",
                    res[0], (long) res[1], "raise bound to " + (long) res[1] + " ticks, or " + LOCKSTEP_FIX);
        }
        if (s.equals("m606-fire-spread-wood-set") && w.kind().equals("WSA") && ev.contains("fire spread")) {
            double pStep = 1.0D - Math.pow(0.98D, 8);
            double p = Math.pow(1.0D - pStep, Math.max(1, ticks / 40));
            long n9 = (long) Math.ceil(Math.log(RandomTickMath.TARGET_FAILURE) / Math.log1p(-pStep)) * 40L;
            return rt(w, String.valueOf(ticks), "polls", "fire spread to 8-wood ring", p, n9,
                    "bound=" + ticks + " ticks already <1e-9 (needs " + n9 + "); or " + LOCKSTEP_FIX);
        }
        if ((s.equals("m308-fragile-set") || s.equals("m610-ice-melt-light-set"))
                && w.kind().equals("WSA") && ev.contains("melt")) {
            double p = RandomTickMath.singleStageAllFail(ticks, 1, RandomTickMath.DRAW_PROB);
            long n9 = RandomTickMath.singleStageAllBound(1, RandomTickMath.DRAW_PROB);
            return rt(w, String.valueOf(ticks), "polls", "torch-adjacent ice melt 79->water", p, n9,
                    "raise bound to " + n9 + " ticks, or " + LOCKSTEP_FIX);
        }
        if (s.equals("m386-ice-snow-melt-set") && w.kind().equals("WSA") && ev.contains("melt")) {
            double p = RandomTickMath.singleStageAllFail(ticks, 2, RandomTickMath.DRAW_PROB);
            long n9 = RandomTickMath.singleStageAllBound(2, RandomTickMath.DRAW_PROB);
            return rt(w, String.valueOf(ticks), "polls", "ice 79 + snow 78 random-tick melt", p, n9,
                    "raise bound to " + n9 + " ticks, or " + LOCKSTEP_FIX);
        }
        if (s.equals("m385-leaf-decay-set") && w.kind().equals("WSA") && ev.contains("leaf decay")) {
            double p = RandomTickMath.singleStageAllFail(ticks, 3, RandomTickMath.DRAW_PROB);
            long n9 = RandomTickMath.singleStageAllBound(3, RandomTickMath.DRAW_PROB);
            return rt(w, String.valueOf(ticks), "polls", "3 unsupported leaves decay", p, n9,
                    "raise bound to " + n9 + " ticks, or " + LOCKSTEP_FIX);
        }
        if (s.equals("m665-leaf-support-distance") && w.kind().equals("WSA")
                && w.method().equals("awaitBlock") && ticks > 0) {
            double p = RandomTickMath.singleStageAllFail(ticks, 1, RandomTickMath.DRAW_PROB);
            long n9 = RandomTickMath.singleStageAllBound(1, RandomTickMath.DRAW_PROB);
            return rt(w, String.valueOf(ticks), "polls", "far leaf decay at distance 5", p, n9,
                    "bound=" + ticks + " ticks (<1e-9); or " + LOCKSTEP_FIX);
        }
        if (s.equals("m339-sapling-growth-set") && w.kind().equals("WSA")
                && w.context().contains("random-tick sapling")) {
            double p2Stage = twoStageSaplingFail(ticks);
            long n9 = twoStageSaplingBound();
            return rt(w, String.valueOf(ticks), "polls",
                    "fallback natural sapling growth if 48 bonemeal fail (2 stages)",
                    p2Stage, n9, "fallback-only (bonemeal succeeds first); if reached needs "
                    + n9 + " ticks or " + LOCKSTEP_FIX);
        }
        return null;
    }

    private static WaitRecord rt(WaitScanner.RawWait w, String bound, String unit, String event,
                                 double failProb, long bound1e9, String fix) {
        return new WaitRecord(w.scenario(), w.site(), bound, unit, event,
                WaitRecord.WaitClass.RANDOM_TICK, failProb, WaitRecord.formatProbability(failProb),
                bound1e9, fix, false);
    }

    private static double twoStageSaplingFail(int ticks) {
        double p = RandomTickMath.perTickRate(RandomTickMath.DRAW_PROB / 30.0D);
        double s0 = 1.0D, s1 = 0.0D;
        for (int t = 0; t < ticks; t++) {
            double ns0 = s0 * (1.0D - p);
            double ns1 = s1 * (1.0D - p) + s0 * p;
            s0 = ns0; s1 = ns1;
        }
        return s0 + s1;
    }

    private static long twoStageSaplingBound() {
        double p = RandomTickMath.perTickRate(RandomTickMath.DRAW_PROB / 30.0D);
        double s0 = 1.0D, s1 = 0.0D;
        for (long t = 1L; t <= 500_000L; t++) {
            double ns0 = s0 * (1.0D - p);
            double ns1 = s1 * (1.0D - p) + s0 * p;
            s0 = ns0; s1 = ns1;
            if (s0 + s1 < RandomTickMath.TARGET_FAILURE) return t;
        }
        return 500_000L;
    }
}
