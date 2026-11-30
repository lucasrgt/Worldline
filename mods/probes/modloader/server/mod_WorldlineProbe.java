import java.util.Random;
import net.minecraft.server.MinecraftServer;

/** First-party ModLoaderMP server probe exercising core Beta 1.7.3 mod surfaces. */
public final class mod_WorldlineProbe extends BaseModMp {
    public static final String VERSION = "worldline-probe-modloader-1.0.0";

    @MLProp(name = "probeBlockId", min = 128, max = 255)
    public static int probeBlockId = 210;
    @MLProp(name = "probeItemId", min = 256, max = 31999)
    public static int probeItemId = 12010;
    @MLProp(name = "probeEntityId", min = 1, max = 127)
    public static int probeEntityId = 110;
    @MLProp(name = "probePacketType", min = 1, max = 255)
    public static int probePacketType = 1;
    @MLProp(name = "probeOreYBase", min = 8, max = 64)
    public static int probeOreYBase = 32;

    public static WorldlineProbeBlock probeBlock;
    public static WorldlineProbeItem probeItem;
    private static mod_WorldlineProbe instance;
    private int serverTicks;
    private int packetsSent;

    public mod_WorldlineProbe() {
        instance = this;
        probeBlock = new WorldlineProbeBlock(probeBlockId);
        ModLoader.RegisterBlock(probeBlock);
        ModLoader.RegisterTileEntity(WorldlineProbeTileEntity.class, "WorldlineProbeTE");
        probeItem = new WorldlineProbeItem(probeItemId);
        ModLoader.RegisterEntityID(WorldlineProbeEntity.class, "WorldlineProbeWalker", probeEntityId);
        ModLoaderMp.RegisterEntityTracker(WorldlineProbeEntity.class, 64, 5);
        ModLoaderMp.RegisterEntityTrackerEntry(WorldlineProbeEntity.class, probeEntityId);
        ModLoader.AddRecipe(new fy(probeItem, 1), new Object[] {
            " # ", "#X#", " # ", Character.valueOf('#'), na.x, Character.valueOf('X'), ej.aA
        });
        ModLoader.SetInGameHook(this, true, false);
        System.out.println("WORLDLINE_MODLOADER_PROBE_REGISTERED side=server version=" + VERSION
                + " blockId=" + probeBlockId + " itemId=" + probeItemId
                + " entityId=" + probeEntityId + " packetId=0xE6 packetType=" + probePacketType
                + " oreYBase=" + probeOreYBase);
    }

    @Override
    public String Version() {
        return VERSION;
    }

    @Override
    public void GenerateSurface(dj world, Random random, int chunkX, int chunkZ) {
        int x = chunkX + 7;
        int z = chunkZ + 7;
        int offset = Math.floorMod(chunkX * 31 + chunkZ * 17, 16);
        int y = probeOreYBase + offset;
        if (world.a(x, y, z) == na.u.bn) {
            world.b(x, y, z, probeBlock.bn);
        }
    }

    @Override
    public void HandleLogin(dl player) {
        sendProbePacket(player, serverTicks, "login");
    }

    @Override
    public void HandlePacket(Packet230ModLoader packet, dl player) {
        if (packet == null) {
            return;
        }
        System.out.println("WORLDLINE_MODLOADER_PROBE_PACKET_RX side=server packetId=0xE6 type="
                + packet.packetType + " modId=" + packet.modId);
    }

    @Override
    public void OnTickInGame(MinecraftServer server) {
        serverTicks++;
    }

    public static void sendProbePacket(dl player, int sequence, String eventName) {
        if (instance == null || player == null) {
            return;
        }
        Packet230ModLoader packet = new Packet230ModLoader();
        packet.packetType = probePacketType;
        packet.dataInt = new int[] { probeBlockId, probeItemId, probeEntityId, sequence };
        packet.dataFloat = new float[] { 1.0F };
        packet.dataString = new String[] { "worldline:probe_event", eventName };
        ModLoaderMp.SendPacketTo(instance, player, packet);
        instance.packetsSent++;
        System.out.println("WORLDLINE_MODLOADER_PROBE_PACKET_TX side=server packetId=0xE6 type="
                + probePacketType + " event=" + eventName + " count=" + instance.packetsSent);
    }
}
