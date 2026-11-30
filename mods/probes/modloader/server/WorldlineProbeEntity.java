import java.util.Random;

/** Probe entity executing a deterministic seeded random walk on b1.7.3 server. */
public final class WorldlineProbeEntity extends lq {
    public static final long DEFAULT_WALK_SEED = 0x574C50524F424501L;
    private static final int STEP_INTERVAL = 10;
    private long walkSeed = DEFAULT_WALK_SEED;
    private int walkSteps;
    private int stepTicks;
    private Random walkRandom;

    public WorldlineProbeEntity(dj world) {
        super(world);
        b(0.6F, 1.2F);
        reseed(DEFAULT_WALK_SEED, 0);
    }

    public WorldlineProbeEntity(dj world, double x, double y, double z) {
        this(world);
        c(x, y, z);
    }

    @Override
    protected void b() {}

    @Override
    public void m_() {
        super.m_();
        stepTicks++;
        if (stepTicks % STEP_INTERVAL == 0) {
            double dx = (walkRandom.nextInt(3) - 1) * 0.125D;
            double dz = (walkRandom.nextInt(3) - 1) * 0.125D;
            this.aS = dx;
            this.aT = 0.0D;
            this.aU = dz;
            a(this.aS, this.aT, this.aU);
            walkSteps++;
        }
    }

    @Override
    protected void a(iq tag) {
        long seed = tag.b("walkSeed") ? tag.f("walkSeed") : DEFAULT_WALK_SEED;
        int steps = tag.e("walkSteps");
        stepTicks = tag.e("stepTicks");
        reseed(seed, steps);
    }

    @Override
    protected void b(iq tag) {
        tag.a("walkSeed", walkSeed);
        tag.a("walkSteps", walkSteps);
        tag.a("stepTicks", stepTicks);
    }

    private void reseed(long seed, int steps) {
        walkSeed = seed;
        walkSteps = steps;
        walkRandom = new Random(seed);
        for (int index = 0; index < steps; index++) {
            walkRandom.nextInt(3);
            walkRandom.nextInt(3);
        }
    }
}
