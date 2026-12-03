package worldline.probe.ornithe.client;

import net.fabricmc.api.ModInitializer;
import net.minecraft.unmapped.C_64041439; // World (fd)
import net.minecraft.unmapped.C_70737137; // CraftingManager (hk)
import net.minecraft.unmapped.C_71827890; // BlockItem (ck)
import net.minecraft.unmapped.C_81592558; // Block (uu)
import net.minecraft.unmapped.C_88708284; // ItemStack (iz)
import net.minecraft.unmapped.C_98888256; // Item (gm)
import worldline.probe.ornithe.client.mixin.BlockEntityInvoker;
import worldline.probe.ornithe.client.mixin.CraftingManagerInvoker;
import worldline.probe.ornithe.client.mixin.EntitiesInvoker;
import worldline.probe.ornithe.client.mixin.PacketInvoker;

/** First-party Ornithe client probe registering block, item, tile entity, entity, recipe, and packet. */
public final class WorldlineOrnitheClientProbe implements ModInitializer {
    public static final String VERSION = "1.0.0";
    public static final int PROBE_BLOCK_ID = 210;
    public static final int PROBE_ITEM_ID = 12010;
    public static final int PROBE_ENTITY_ID = 110;
    public static final int PROBE_PACKET_ID = 0xE7;
    public static final int ORE_Y_BASE = 32;

    public static ProbeBlock probeBlock;
    public static ProbeItem probeItem;

    @Override
    public void onInitialize() {
        probeBlock = new ProbeBlock(PROBE_BLOCK_ID);
        new C_71827890(PROBE_BLOCK_ID - 256); // register BlockItem in Item.BY_ID[210]
        BlockEntityInvoker.worldline_register(ProbeTileEntity.class, "WorldlineProbeTE");
        probeItem = new ProbeItem(PROBE_ITEM_ID);
        EntitiesInvoker.worldline_register(
                ProbeWalkerEntity.class, "WorldlineProbeWalker", PROBE_ENTITY_ID);
        ((CraftingManagerInvoker) (Object) C_70737137.m_32081319()).worldline_registerShaped(
                new C_88708284(probeItem, 1),
                " # ", "#X#", " # ",
                Character.valueOf('#'), C_81592558.f_17981199, // Block.COBBLESTONE
                Character.valueOf('X'), C_98888256.f_52656331); // Item.REDSTONE
        PacketInvoker.worldline_register(PROBE_PACKET_ID, true, false, ProbePacket.class);
        System.out.println("WORLDLINE_ORNITHE_CLIENT_PROBE_REGISTERED version=" + VERSION
                + " blockId=" + PROBE_BLOCK_ID + " itemId=" + PROBE_ITEM_ID
                + " entityId=" + PROBE_ENTITY_ID + " packetId=0xE7 oreYBase=" + ORE_Y_BASE);
    }

    /** Deterministic single-block worldgen placement into stone, matching server and StationAPI probes. */
    public static void decorateChunk(C_64041439 world, int chunkX, int chunkZ) {
        if (probeBlock == null) {
            return;
        }
        int baseX = chunkX * 16;
        int baseZ = chunkZ * 16;
        int x = baseX + 7;
        int z = baseZ + 7;
        int offset = Math.floorMod(baseX * 31 + baseZ * 17, 16);
        int y = ORE_Y_BASE + offset;
        if (world.m_33234383(x, y, z) == C_81592558.f_38442324.f_84602679) { // getBlock == Block.STONE.id
            world.m_09487374(x, y, z, probeBlock.f_84602679); // setBlockQuietly
        }
    }
}
