/** Probe item with deterministic right-click use on b1.7.3 server. */
public final class WorldlineProbeItem extends ej {
    private int useCount;

    public WorldlineProbeItem(int shiftedItemId) {
        super(shiftedItemId - 256);
        c(1);
        a("worldlineProbeItem");
    }

    @Override
    public fy a(fy stack, dj world, em player) {
        useCount++;
        stack.b((stack.h() + 1) & 0x7FFF);
        int bx = (int) Math.floor(player.aP);
        int by = (int) Math.floor(player.aQ) - 1;
        int bz = (int) Math.floor(player.aR);
        if (world.a(bx, by, bz) == mod_WorldlineProbe.probeBlockId) {
            world.c(bx, by, bz, mod_WorldlineProbe.probeBlockId,
                    WorldlineProbeBlock.SCHEDULED_DELAY);
        }
        if (player instanceof dl) {
            mod_WorldlineProbe.sendProbePacket((dl) player, useCount, "item_use");
        }
        return stack;
    }

    public int useCount() {
        return useCount;
    }
}
