package worldline.probe.ornithe.client;

import java.util.Random;
import net.minecraft.unmapped.C_42232651; // Entity (sn)
import net.minecraft.unmapped.C_64041439; // World (fd)
import net.minecraft.unmapped.C_74087615; // NbtCompound (nu)

/** Probe entity executing a deterministic seeded random walk on Calamus gen2 client. */
public final class ProbeWalkerEntity extends C_42232651 {
    public static final long DEFAULT_WALK_SEED = 0x574C50524F424501L;
    private static final int STEP_INTERVAL = 10;
    private long walkSeed = DEFAULT_WALK_SEED;
    private int walkSteps;
    private int stepTicks;
    private Random walkRandom;

    public ProbeWalkerEntity(C_64041439 world) {
        super(world);
        m_99917968(0.6F, 1.2F); // setSize
        reseed(DEFAULT_WALK_SEED, 0);
    }

    public ProbeWalkerEntity(C_64041439 world, double x, double y, double z) {
        this(world);
        m_70517412(x, y, z); // setPosition
    }

    @Override
    protected void m_19615596() {} // registerSyncedData

    @Override
    public void m_24884718() { // tick
        super.m_24884718();
        stepTicks++;
        if (stepTicks % STEP_INTERVAL == 0) {
            double dx = (walkRandom.nextInt(3) - 1) * 0.125D;
            double dz = (walkRandom.nextInt(3) - 1) * 0.125D;
            this.f_24826402 = dx; // velocityX
            this.f_35148123 = 0.0D; // velocityY
            this.f_21201587 = dz; // velocityZ
            m_15512507(this.f_24826402, this.f_35148123, this.f_21201587); // move
            walkSteps++;
        }
    }

    @Override
    protected void m_30953923(C_74087615 tag) { // readCustomNbt
        long seed = tag.m_97612750("walkSeed") ? tag.m_76179339("walkSeed") : DEFAULT_WALK_SEED;
        int steps = tag.m_35587574("walkSteps");
        stepTicks = tag.m_35587574("stepTicks");
        reseed(seed, steps);
    }

    @Override
    protected void m_61937125(C_74087615 tag) { // writeCustomNbt
        tag.m_94086206("walkSeed", walkSeed);
        tag.m_20318863("walkSteps", walkSteps);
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
