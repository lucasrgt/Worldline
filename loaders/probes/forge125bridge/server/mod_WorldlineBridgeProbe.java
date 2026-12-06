import java.nio.charset.StandardCharsets;

/**
 * First-party Forge 1.2.5 server probe for the cross-era bridge: one block with a TileEntity and
 * scheduled ticks, one item, one entity, one shaped recipe, one custom-payload channel and one
 * Forge event hook (item pickup). Every reply carries only era-independent values (counts, ids,
 * metadata), so the same scenario can be compared on 1.2.5 and on Beta 1.7.3 through the bridge.
 *
 * <p>1.2.5 server names: ih EntityPlayer, gi EntityPlayerMP, ja EntityItem, kp ItemStack,
 * gl Packet250CustomPayload, vz Block, jb CraftingManager, nz InventoryCrafting.
 */
public final class mod_WorldlineBridgeProbe extends forge.NetworkMod implements forge.IPickupHandler {
    public static final String VERSION = "worldline-probe-forge-125-bridge-1.0.0";
    public static final String CHANNEL = "WL:BRIDGE";
    public static final int BLOCK_ID = 212;
    public static final int ITEM_ID = 4012;
    public static final int ENTITY_ID = 201;

    public static WorldlineBridgeProbeBlock block;
    public static WorldlineBridgeProbeItem item;
    private static int pickups;

    @Override
    public String getVersion() {
        return VERSION;
    }

    @Override
    public void load() {
        block = new WorldlineBridgeProbeBlock(BLOCK_ID);
        ModLoader.registerBlock(block);
        ModLoader.registerTileEntity(WorldlineBridgeProbeTileEntity.class, "WorldlineBridgeProbeTE");
        item = new WorldlineBridgeProbeItem(ITEM_ID);
        ModLoader.registerEntityID(WorldlineBridgeProbeEntity.class, "WorldlineBridgeProbeEntity",
                ENTITY_ID);
        // Two dirt side by side make two probe items.
        ModLoader.addRecipe(new kp(item, 2), new Object[] {"##", Character.valueOf('#'), vz.v});
        forge.MinecraftForge.registerPickupHandler(this);
        ModLoader.registerPacketChannel(this, CHANNEL);
    }

    /** Forge event hook: every pickup by a player is announced, and the probe item is let through. */
    @Override
    public boolean onItemPickup(ih player, ja entity) {
        kp stack = entity.a;
        pickups++;
        send(player, "PICKUP:" + stack.c + ":" + stack.a + ":" + stack.h() + ":n=" + pickups);
        return true;
    }

    @Override
    public void onPacket250Received(ih player, gl packet) {
        if (!CHANNEL.equals(packet.a)) {
            return;
        }
        String message = new String(packet.c, StandardCharsets.UTF_8);
        if (message.equals("CRAFT")) {
            nz grid = new nz(new WorldlineBridgeProbeMenu(), 3, 3);
            grid.a(0, new kp(vz.v, 1));
            grid.a(1, new kp(vz.v, 1));
            kp result = jb.a().a(grid);
            send(player, result == null ? "CRAFTED:none"
                    : "CRAFTED:" + result.c + ":" + result.a + ":" + result.h());
        } else if (message.startsWith("ECHO:")) {
            send(player, "ECHOED:" + message.substring(5));
        }
    }

    /** Sends one custom payload on the probe channel to a player. */
    static void send(ih player, String text) {
        if (!(player instanceof gi)) {
            return;
        }
        byte[] payload = text.getBytes(StandardCharsets.UTF_8);
        gl packet = new gl();
        packet.a = CHANNEL;
        packet.c = payload;
        packet.b = payload.length;
        ((gi) player).a.b(packet);
    }
}
