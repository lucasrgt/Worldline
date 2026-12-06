import java.util.Random;

/** Probe block with random tick, scheduled tick, and TileEntity on b1.7.3 server. */
public final class WorldlineProbeBlock extends lb {
    public static final int SCHEDULED_DELAY = 10;

    public WorldlineProbeBlock(int blockId) {
        super(blockId, hj.e);
        a(true);
        c(1.5F);
        a("worldlineProbeBlock");
    }

    @Override
    public int c() {
        return SCHEDULED_DELAY;
    }

    @Override
    public void c(dj world, int x, int y, int z) {
        super.c(world, x, y, z);
        world.c(x, y, z, this.bn, c());
    }

    @Override
    public void a(dj world, int x, int y, int z, Random random) {
        int nextMeta = (world.c(x, y, z) + 1) & 15;
        world.c(x, y, z, nextMeta);
        jh entity = world.b(x, y, z);
        if (entity instanceof WorldlineProbeTileEntity) {
            ((WorldlineProbeTileEntity) entity).recordBlockPulse();
        }
        world.c(x, y, z, this.bn, c());
    }

    @Override
    protected jh a_() {
        return new WorldlineProbeTileEntity();
    }
}
