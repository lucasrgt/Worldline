import java.util.Random;

/** Probe block with random tick, scheduled tick, and TileEntity on b1.7.3 client. */
public final class WorldlineProbeBlock extends rw {
    public static final int SCHEDULED_DELAY = 10;

    public WorldlineProbeBlock(int blockId) {
        super(blockId, ln.e);
        b(true);
        c(1.5F);
        a("worldlineProbeBlock");
    }

    @Override
    public int e() {
        return SCHEDULED_DELAY;
    }

    @Override
    public void c(fd world, int x, int y, int z) {
        super.c(world, x, y, z);
        world.c(x, y, z, this.bn, e());
    }

    @Override
    public void a(fd world, int x, int y, int z, Random random) {
        int nextMeta = (world.e(x, y, z) + 1) & 15;
        world.d(x, y, z, nextMeta);
        ow entity = world.b(x, y, z);
        if (entity instanceof WorldlineProbeTileEntity) {
            ((WorldlineProbeTileEntity) entity).recordBlockPulse();
        }
        world.c(x, y, z, this.bn, e());
    }

    @Override
    protected ow a_() {
        return new WorldlineProbeTileEntity();
    }
}
