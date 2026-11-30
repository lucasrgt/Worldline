import java.util.Random;
import net.minecraft.client.Minecraft;

/** First-party ModLoader + ModLoaderMP client probe for Beta 1.7.3. */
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
    private int clientTicks;
    private int packetsReceived;

    public mod_WorldlineProbe() {
        instance = this;
        probeBlock = new WorldlineProbeBlock(probeBlockId);
        ModLoader.RegisterBlock(probeBlock);
        ModLoader.AddName(probeBlock, "Worldline Probe Block");
        ModLoader.RegisterTileEntity(WorldlineProbeTileEntity.class, "WorldlineProbeTE");
        probeItem = new WorldlineProbeItem(probeItemId);
        ModLoader.AddName(probeItem, "Worldline Probe Item");
        ModLoader.RegisterEntityID(WorldlineProbeEntity.class, "WorldlineProbeWalker", probeEntityId);
        ModLoaderMp.RegisterNetClientHandlerEntity(WorldlineProbeEntity.class, probeEntityId);
        ModLoader.AddRecipe(new iz(probeItem, 1), new Object[] {
            " # ", "#X#", " # ", Character.valueOf('#'), uu.x, Character.valueOf('X'), gm.aA
        });
        ModLoader.SetInGameHook(this, true, false);
        System.out.println("WORLDLINE_MODLOADER_PROBE_REGISTERED side=client version=" + VERSION
                + " blockId=" + probeBlockId + " itemId=" + probeItemId
                + " entityId=" + probeEntityId + " packetId=0xE6 packetType=" + probePacketType
                + " oreYBase=" + probeOreYBase);
    }

    @Override
    public String Version() {
        return VERSION;
    }

    @Override
    public void GenerateSurface(fd world, Random random, int chunkX, int chunkZ) {
        int x = chunkX + 7;
        int z = chunkZ + 7;
        int offset = Math.floorMod(chunkX * 31 + chunkZ * 17, 16);
        int y = probeOreYBase + offset;
        if (world.a(x, y, z) == uu.u.bn) {
            world.c(x, y, z, probeBlock.bn);
        }
    }

    @Override
    public void HandlePacket(Packet230ModLoader packet) {
        if (packet == null) {
            return;
        }
        packetsReceived++;
        int count = packet.dataInt == null ? 0 : packet.dataInt.length;
        String eventName = (packet.dataString != null && packet.dataString.length > 1)
                ? packet.dataString[1] : "unknown";
        System.out.println("WORLDLINE_MODLOADER_PROBE_PACKET_RX side=client packetId=0xE6 type="
                + packet.packetType + " modId=" + packet.modId + " ints=" + count
                + " event=" + eventName + " count=" + packetsReceived);
    }

    @Override
    public boolean OnTickInGame(Minecraft client) {
        clientTicks++;
        return true;
    }

    public static void sendClientPing(int sequence) {
        if (instance == null) {
            return;
        }
        Packet230ModLoader packet = new Packet230ModLoader();
        packet.packetType = probePacketType;
        packet.dataInt = new int[] { probeBlockId, probeItemId, probeEntityId, sequence };
        packet.dataString = new String[] { "worldline:probe_ping", "client_use" };
        ModLoaderMp.SendPacket(instance, packet);
    }
}
