import java.util.Random;

/**
 * First-party jar-mod probe (ModLoaderMP server). What it does depends on which copy of
 * WorldlineJarModShared loads: its version string (so its mod id), the block it places in each
 * populated chunk and the string of its login packet.
 */
public final class mod_WorldlineJarMod extends BaseModMp {
    @Override
    public String Version() {
        return "worldline-probe-jarmod-1.0.0 " + WorldlineJarModShared.copy();
    }

    @Override
    public void GenerateSurface(dj world, Random random, int chunkX, int chunkZ) {
        int x = chunkX + 3;
        int z = chunkZ + 11;
        int y = 40 + Math.floorMod(chunkX * 7 + chunkZ * 13, 8);
        if (world.a(x, y, z) == na.u.bn) {
            world.b(x, y, z, WorldlineJarModShared.block());
        }
    }

    @Override
    public void HandleLogin(dl player) {
        Packet230ModLoader packet = new Packet230ModLoader();
        packet.packetType = 7;
        packet.dataInt = new int[] {WorldlineJarModShared.block()};
        packet.dataString = new String[] {"worldline:jarmod", WorldlineJarModShared.copy()};
        ModLoaderMp.SendPacketTo(this, player, packet);
    }
}
