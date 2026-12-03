import java.util.HashMap;
import java.util.Map;

/**
 * Exact Beta 1.7.3 random-tick, fire-schedule, and gameplay RNG failure probability calculations.
 *
 * <p>Constants are verified from Beta 1.7.3 dedicated server mechanics: {@code World.doRandomUpdateTicks}
 * executes 80 LCG draws per active chunk per server tick over a 16x128x16 = 32,768-block column
 * ({@code distHashCounter = distHashCounter * 3 + 1013904223}, shifted {@code >> 2}).
 */
final class RandomTickMath {
    static final int DRAWS_PER_CHUNK_TICK = 80;
    static final int CHUNK_COLUMN_BLOCKS = 16 * 128 * 16;
    static final double DRAW_PROB = 1.0D / CHUNK_COLUMN_BLOCKS;
    static final double P_RT = 1.0D - Math.pow(1.0D - DRAW_PROB, DRAWS_PER_CHUNK_TICK);
    static final double TARGET_FAILURE = 1.0E-9D;

    private RandomTickMath() { }

    /** Per-server-tick probability that a single event with conditional draw prob {@code q} fires. */
    static double perTickRate(double conditionalDrawProb) {
        return 1.0D - Math.pow(1.0D - conditionalDrawProb, DRAWS_PER_CHUNK_TICK);
    }

    /** Probability that at least one of {@code requiredBlocks} independent single-hit blocks fails in N ticks. */
    static double singleStageAllFail(int ticks, int requiredBlocks, double perDrawProb) {
        double pTick = perTickRate(perDrawProb);
        double singleFail = Math.pow(1.0D - pTick, ticks);
        if (requiredBlocks == 1) return singleFail;
        return -Math.expm1(requiredBlocks * Math.log1p(-singleFail));
    }

    /** Exact ticks needed so {@link #singleStageAllFail} is strictly below {@link #TARGET_FAILURE}. */
    static long singleStageAllBound(int requiredBlocks, double perDrawProb) {
        double pTick = perTickRate(perDrawProb);
        double singleTarget = 1.0D - Math.pow(1.0D - TARGET_FAILURE, 1.0D / requiredBlocks);
        return (long) Math.ceil(Math.log(singleTarget) / Math.log1p(-pTick));
    }

    /** Probability that NONE of {@code parallelUnits} fires in N ticks when each draw hits with {@code perDraw}. */
    static double anyHitFail(int ticks, double totalPerDrawProb) {
        double pTick = perTickRate(totalPerDrawProb);
        return Math.pow(1.0D - pTick, ticks);
    }

    static long anyHitBound(double totalPerDrawProb) {
        double pTick = perTickRate(totalPerDrawProb);
        return (long) Math.ceil(Math.log(TARGET_FAILURE) / Math.log1p(-pTick));
    }

    /**
     * Exact probability that a single plant needing {@code stages} random ticks fails within {@code ticks},
     * using {@code Binomial(80 * ticks, 1/32768) < stages} (sugar cane &amp; cactus require 16 stages).
     */
    static double multiStagePlantFail(int ticks, int stages) {
        long draws = (long) ticks * DRAWS_PER_CHUNK_TICK;
        double logQ = Math.log(DRAW_PROB);
        double log1mQ = Math.log1p(-DRAW_PROB);
        double sum = 0.0D;
        for (int k = 0; k < stages; k++) {
            double logTerm = logGamma(draws + 1L) - logGamma(k + 1L) - logGamma(draws - k + 1L)
                    + k * logQ + (draws - k) * log1mQ;
            sum += Math.exp(logTerm);
        }
        return Math.min(1.0D, sum);
    }

    static long multiStagePlantBound(int stages, int cactusPlants, int canePlants) {
        long lo = 1L, hi = 250_000L;
        while (lo < hi) {
            long mid = (lo + hi) >>> 1;
            double p1 = multiStagePlantFail((int) mid, stages);
            double fail = cactusPlants == 0
                    ? Math.pow(p1, canePlants)
                    : 1.0D - (1.0D - Math.pow(p1, cactusPlants)) * (1.0D - Math.pow(p1, canePlants));
            if (fail < TARGET_FAILURE) hi = mid;
            else lo = mid + 1L;
        }
        return lo;
    }

    /**
     * Exact coupled 2-state Markov chain for wheat starting on isolated dry farmland with water within 4 blocks:
     * farmland hydrates with {@code nextInt(5)==0}; wheat ages 0-&gt;1 with {@code nextInt(50)==0} while dry
     * ({@code growthRate=2}) and {@code nextInt(25)==0} once hydrated ({@code growthRate=4}).
     */
    static double wheatDryToWetFail(int ticks, int litPlots) {
        double pHyd = perTickRate(DRAW_PROB / 5.0D);
        double pDry = perTickRate(DRAW_PROB / 50.0D);
        double pWet = perTickRate(DRAW_PROB / 25.0D);
        double dry = 1.0D, wet = 0.0D;
        for (int t = 0; t < ticks; t++) {
            double nextDry = dry * (1.0D - pDry) * (1.0D - pHyd);
            double nextWet = wet * (1.0D - pWet) + dry * (1.0D - pDry) * pHyd;
            dry = nextDry;
            wet = nextWet;
        }
        return Math.pow(dry + wet, litPlots);
    }

    static long wheatDryToWetBound(int litPlots) {
        double pHyd = perTickRate(DRAW_PROB / 5.0D);
        double pDry = perTickRate(DRAW_PROB / 50.0D);
        double pWet = perTickRate(DRAW_PROB / 25.0D);
        double dry = 1.0D, wet = 0.0D;
        for (long t = 1L; t <= 400_000L; t++) {
            double nextDry = dry * (1.0D - pDry) * (1.0D - pHyd);
            double nextWet = wet * (1.0D - pWet) + dry * (1.0D - pDry) * pHyd;
            dry = nextDry;
            wet = nextWet;
            if (Math.pow(dry + wet, litPlots) < TARGET_FAILURE) return t;
        }
        return 400_000L;
    }

    /** Exact Markov chain for netherrack fire consuming adjacent wool (Block.cloth: catch=60, encourage=30). */
    static double[] fireWoolMarkov(int ticks) {
        Map<Integer, Double> dist = new HashMap<>();
        dist.put(packFire(0, 0, -1, -1), 1.0D);
        int targetSteps = Math.max(1, ticks / 40);
        double failAtBound = 1.0D;
        long boundTicks = 0L;
        for (int step = 1; step <= Math.max(200, targetSteps); step++) {
            Map<Integer, Double> next = new HashMap<>();
            for (Map.Entry<Integer, Double> e : dist.entrySet()) {
                double prob = e.getValue();
                if (prob < 1.0E-18D) continue;
                int key = e.getKey();
                int sa = (key >>> 16) & 31, top = (key >>> 15) & 1;
                int s1 = ((key >>> 8) & 31) - 1, s2 = (key & 31) - 1;
                double surv = prob * 0.80D * (top == 1 ? 0.76D : 1.0D);
                double pIgn = (((30 + 40) / (sa + 30)) + 1) / 100.0D;
                int[] saVals = {sa, Math.min(15, sa + 1)};
                double[] saProbs = {2.0D / 3.0D, 1.0D / 3.0D};
                int[] topVals = top == 1 ? new int[] {1} : new int[] {0, 1};
                double[] topProbs = top == 1 ? new double[] {1.0D} : new double[] {1.0D - pIgn, pIgn};
                int[] s1v = sideAges(s1, sa); double[] s1p = sideProbs(s1, pIgn);
                int[] s2v = sideAges(s2, sa); double[] s2p = sideProbs(s2, pIgn);
                for (int i = 0; i < saVals.length; i++) {
                    for (int j = 0; j < topVals.length; j++) {
                        for (int k = 0; k < s1v.length; k++) {
                            for (int m = 0; m < s2v.length; m++) {
                                int a = Math.min(s1v[k], s2v[m]), b = Math.max(s1v[k], s2v[m]);
                                int nk = packFire(saVals[i], topVals[j], a, b);
                                next.merge(nk, surv * saProbs[i] * topProbs[j] * s1p[k] * s2p[m], Double::sum);
                            }
                        }
                    }
                }
            }
            dist = next;
            double total = 0.0D;
            for (double v : dist.values()) total += v;
            if (step == targetSteps) failAtBound = total;
            if (boundTicks == 0L && total < TARGET_FAILURE) boundTicks = step * 40L;
            if (step >= targetSteps && boundTicks > 0L) break;
        }
        return new double[] {failAtBound, boundTicks};
    }

    /** Exact Markov chain for m413 plank bottleneck (abilityToCatchFire=20, encourage=5, top fire). */
    static double[] firePlankSpreadMarkov(int ticks) {
        double noTop = 1.0D, hasTop = 0.0D, failAtBound = 1.0D;
        int targetSteps = Math.max(1, ticks / 40);
        long boundTicks = 0L;
        for (int step = 1; step <= 400; step++) {
            double ntSurv = noTop * (14.0D / 15.0D);
            double htSurv = hasTop * (14.0D / 15.0D) * (1.0D - 0.08D);
            noTop = ntSurv * 0.98D;
            hasTop = htSurv + ntSurv * 0.02D;
            double total = noTop + hasTop;
            if (step == targetSteps) failAtBound = total;
            if (boundTicks == 0L && total < TARGET_FAILURE) boundTicks = step * 40L;
            if (step >= targetSteps && boundTicks > 0L) break;
        }
        return new double[] {failAtBound, boundTicks};
    }

    /** Exact failure probability for m594 plank-fire expiration (2 fires burning planks at 53/375 per 40t). */
    static double[] firePlankExpire(int ticks) {
        double burnPerStep = 53.0D / 375.0D;
        int steps = Math.max(1, ticks / 40);
        double fail = Math.pow(1.0D - burnPerStep, steps)
                * (1.0D + 0.20D * burnPerStep / (1.0D - burnPerStep));
        long boundTicks = 0L;
        for (int u = 1; u <= 400; u++) {
            double f = Math.pow(1.0D - burnPerStep, u) * (1.0D + 0.20D * burnPerStep / (1.0D - burnPerStep));
            if (f < TARGET_FAILURE) { boundTicks = u * 40L; break; }
        }
        return new double[] {fail, boundTicks};
    }

    /** Exact EntityFish bite probability at {@code waterTicks} (nextInt(500)==0, catchable=10+nextInt(30)). */
    static double fishingCatchFail(int waterTicks, int casts) {
        double[] dist = new double[40];
        dist[0] = 1.0D;
        for (int t = 0; t < waterTicks; t++) {
            double[] next = new double[40];
            next[0] += dist[0] * (499.0D / 500.0D);
            double bite = dist[0] / (500.0D * 30.0D);
            for (int k = 10; k < 40; k++) next[k] += bite;
            for (int k = 1; k < 40; k++) next[k - 1] += dist[k];
            dist = next;
        }
        double pCatch = 1.0D - dist[0];
        return Math.pow(1.0D - pCatch, casts);
    }

    private static int packFire(int sa, int top, int s1, int s2) {
        return (sa << 16) | (top << 15) | ((s1 + 1) << 8) | (s2 + 1);
    }

    private static int[] sideAges(int s, int sa) {
        if (s == -1) return new int[] {-1, Math.min(15, sa), Math.min(15, sa + 1)};
        if (s == 15) return new int[] {-1, 15};
        return new int[] {s, Math.min(15, s + 1)};
    }

    private static double[] sideProbs(int s, double pIgn) {
        if (s == -1) return new double[] {1.0D - pIgn, pIgn * 0.8D, pIgn * 0.2D};
        if (s == 15) return new double[] {0.25D, 0.75D * 0.80D};
        return new double[] {(2.0D / 3.0D) * 0.80D, (1.0D / 3.0D) * 0.80D};
    }

    /** Lanczos log-gamma for exact binomial tail sums without overflow. */
    private static double logGamma(double x) {
        double[] c = {76.18009172947146D, -86.50532032941677D, 24.01409824083091D,
                -1.231739572450155D, 0.1208650973866179E-2D, -0.5395239384953E-5D};
        double y = x, tmp = x + 5.5D;
        tmp -= (x + 0.5D) * Math.log(tmp);
        double ser = 1.000000000190015D;
        for (double coeff : c) { y += 1.0D; ser += coeff / y; }
        return -tmp + Math.log(2.5066282746310005D * ser / x);
    }
}
