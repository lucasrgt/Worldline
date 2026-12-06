import java.util.Random;

/**
 * Probe block with a TileEntity: its TileEntity cycles the metadata every 10 ticks; using it
 * counts activations and announces them; broken by hand it drops two probe items, through the
 * three-argument 1.2.5 {@code idDropped} the bridge adapts to the Beta 1.7.3 signature.
 *
 * <p>Scheduled block ticks are not used: both eras cap scheduled ticks at 1000 per world tick, and
 * a fresh world's backlog of fluid ticks differs by era, so a scheduled tick's delay is not
 * comparable across eras. TileEntity ticks run every world tick in both.
 *
 * <p>1.2.5 server names: sz BlockContainer, na Material, ge World, qj TileEntity, ih EntityPlayer.
 */
public final class WorldlineBridgeProbeBlock extends sz {
    public WorldlineBridgeProbeBlock(int id) {
        super(id, na.d); // Material.wood: a bare hand harvests it
        c(0.2F); // setHardness
        a("worldlineBridgeProbe"); // setBlockName
    }

    @Override
    public qj a_() { // getBlockEntity
        return new WorldlineBridgeProbeTileEntity();
    }

    @Override
    public boolean a(ge world, int x, int y, int z, ih player) { // blockActivated
        qj entity = world.b(x, y, z); // getBlockTileEntity
        int count = 0;
        if (entity instanceof WorldlineBridgeProbeTileEntity) {
            count = ++((WorldlineBridgeProbeTileEntity) entity).activations;
        }
        mod_WorldlineBridgeProbe.send(player, "ACTIVATED:" + count + ":meta=" + world.c(x, y, z));
        return true;
    }

    @Override
    public int a(int meta, Random random, int fortune) { // idDropped (1.2.5 signature)
        return mod_WorldlineBridgeProbe.item.bP;
    }

    @Override
    public int a(Random random) { // quantityDropped
        return 2;
    }
}
