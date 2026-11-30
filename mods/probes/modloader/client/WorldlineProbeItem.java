/** Probe item with deterministic right-click use on b1.7.3 client. */
public final class WorldlineProbeItem extends gm {
    private int useCount;

    public WorldlineProbeItem(int shiftedItemId) {
        super(shiftedItemId - 256);
        d(1);
        a("worldlineProbeItem");
    }

    @Override
    public iz a(iz stack, fd world, gs player) {
        useCount++;
        stack.b((stack.i() + 1) & 0x7FFF);
        int bx = (int) Math.floor(player.aM);
        int by = (int) Math.floor(player.aN) - 1;
        int bz = (int) Math.floor(player.aO);
        if (world.a(bx, by, bz) == mod_WorldlineProbe.probeBlockId) {
            world.c(bx, by, bz, mod_WorldlineProbe.probeBlockId,
                    WorldlineProbeBlock.SCHEDULED_DELAY);
        }
        if (world.B) {
            mod_WorldlineProbe.sendClientPing(useCount);
        }
        return stack;
    }

    public int useCount() {
        return useCount;
    }
}
