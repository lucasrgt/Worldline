package worldline.probe.stationapi;

import java.util.Random;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.World;
import net.modificationstation.stationapi.api.server.entity.EntitySpawnDataProvider;
import net.modificationstation.stationapi.api.server.entity.HasTrackingParameters;
import net.modificationstation.stationapi.api.util.Identifier;

/** Probe entity executing a deterministic seeded random walk for StationAPI. */
@HasTrackingParameters(trackingDistance = 64, updatePeriod = 5)
public final class ProbeWalkerEntity extends Entity implements EntitySpawnDataProvider {
    public static final long DEFAULT_WALK_SEED = 0x574C50524F424501L;
    private static final int STEP_INTERVAL = 10;
    private long walkSeed = DEFAULT_WALK_SEED;
    private int walkSteps;
    private int stepTicks;
    private Random walkRandom;

    public ProbeWalkerEntity(World world) {
        super(world);
        setBoundingBoxSpacing(0.6F, 1.2F);
        reseed(DEFAULT_WALK_SEED, 0);
    }

    public ProbeWalkerEntity(World world, double x, double y, double z) {
        this(world);
        setPosition(x, y, z);
    }

    @Override
    protected void initDataTracker() {}

    @Override
    public void tick() {
        super.tick();
        stepTicks++;
        if (stepTicks % STEP_INTERVAL == 0) {
            double dx = (walkRandom.nextInt(3) - 1) * 0.125D;
            double dz = (walkRandom.nextInt(3) - 1) * 0.125D;
            velocityX = dx;
            velocityY = 0.0D;
            velocityZ = dz;
            move(velocityX, velocityY, velocityZ);
            walkSteps++;
        }
    }

    @Override
    protected void readNbt(NbtCompound nbt) {
        long seed = nbt.contains("walkSeed") ? nbt.getLong("walkSeed") : DEFAULT_WALK_SEED;
        int steps = nbt.getInt("walkSteps");
        stepTicks = nbt.getInt("stepTicks");
        reseed(seed, steps);
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        nbt.putLong("walkSeed", walkSeed);
        nbt.putInt("walkSteps", walkSteps);
        nbt.putInt("stepTicks", stepTicks);
    }

    @Override
    public Identifier getHandlerIdentifier() {
        return WorldlineProbeMod.ENTITY_ID;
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
