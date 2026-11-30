package worldline.probe.ornithe;

import java.util.Random;
import net.minecraft.unmapped.C_42232651; // Entity (lq)
import net.minecraft.unmapped.C_64041439; // World (dj)
import net.minecraft.unmapped.C_74087615; // NbtCompound (iq)

/** Probe entity executing a deterministic seeded random walk on Calamus gen2. */
public final class ProbeWalkerEntity extends C_42232651 {
    public static final long DEFAULT_WALK_SEED = 0x574C50524F424501L;
    private static final int STEP_INTERVAL = 10;
    private long walkSeed = DEFAULT_WALK_SEED;
    private int walkSteps;
    private int stepTicks;
    private Random walkRandom;

    public ProbeWalkerEntity(C_64041439 world) {
        super(world);
        m_99917968(0.6F, 1.2F); // setSize (b)
        reseed(DEFAULT_WALK_SEED, 0);
    }

    public ProbeWalkerEntity(C_64041439 world, double x, double y, double z) {
        this(world);
        m_70517412(x, y, z); // setPosition (c)
    }

    @Override
    protected void m_19615596() {} // registerSyncedData (b)

    @Override
    public void m_24884718() { // tick (m_)
        super.m_24884718();
        stepTicks++;
        if (stepTicks % STEP_INTERVAL == 0) {
            double dx = (walkRandom.nextInt(3) - 1) * 0.125D;
            double dz = (walkRandom.nextInt(3) - 1) * 0.125D;
            this.f_24826402 = dx; // velocityX (aS)
            this.f_35148123 = 0.0D; // velocityY (aT)
            this.f_21201587 = dz; // velocityZ (aU)
            m_15512507(this.f_24826402, this.f_35148123, this.f_21201587); // move (a)
            walkSteps++;
        }
    }

    @Override
    protected void m_30953923(C_74087615 tag) { // readCustomNbt (a)
        long seed = tag.m_97612750("walkSeed") ? tag.m_76179339("walkSeed") : DEFAULT_WALK_SEED;
        int steps = tag.m_35587574("walkSteps");
        stepTicks = tag.m_35587574("stepTicks");
        reseed(seed, steps);
    }

    @Override
    protected void m_61937125(C_74087615 tag) { // writeCustomNbt (b)
        tag.m_94086206("walkSeed", walkSeed); // putLong
        tag.m_20318863("walkSteps", walkSteps); // putInt
        tag.m_20318863("stepTicks", stepTicks);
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
