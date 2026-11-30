package worldline.probe.ornithe;

import net.fabricmc.api.DedicatedServerModInitializer;
import net.minecraft.unmapped.C_49202226; // ServerPlayerEntity (dl)

/** Dedicated-server Ornithe entrypoint and 0xE7 probe packet sender. */
public final class WorldlineOrnitheServerProbe implements DedicatedServerModInitializer {
    private static boolean initialized;
    private static int packetsSent;

    @Override
    public void onInitializeServer() {
        initialized = true;
        System.out.println("WORLDLINE_ORNITHE_PROBE_SERVER_INIT version=" + WorldlineOrnitheProbe.VERSION);
    }

    public static boolean isInitialized() {
        return initialized;
    }

    public static void onPlayerLogin(C_49202226 player) {
        sendProbePacket(player, 0, "login");
    }

    public static void sendProbePacket(C_49202226 player, int sequence, String eventName) {
        if (player == null || player.f_70275341 == null) {
            return;
        }
        ProbePacket packet = new ProbePacket(
                WorldlineOrnitheProbe.PROBE_BLOCK_ID,
                WorldlineOrnitheProbe.PROBE_ITEM_ID,
                WorldlineOrnitheProbe.PROBE_ENTITY_ID,
                sequence,
                "worldline:probe_event",
                eventName);
        player.f_70275341.m_61088315(packet); // networkHandler.sendPacket
        packetsSent++;
        System.out.println("WORLDLINE_ORNITHE_PROBE_PACKET_TX packetId=0xE7 event=" + eventName
                + " count=" + packetsSent);
    }
}
