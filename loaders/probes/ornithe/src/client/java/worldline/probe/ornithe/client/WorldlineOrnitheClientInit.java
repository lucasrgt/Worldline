package worldline.probe.ornithe.client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;

/** Client entrypoint, tick counter, 0xE7 packet loopback, and HUD chat reporter for Ornithe probe. */
public final class WorldlineOrnitheClientInit implements ClientModInitializer {
    private static boolean clientInitialized;
    private static int clientTicks;
    private static int loopbackCount;
    private static Minecraft lastClient;

    @Override
    public void onInitializeClient() {
        clientInitialized = true;
        System.out.println("WORLDLINE_ORNITHE_PROBE_CLIENT_INIT version="
                + WorldlineOrnitheClientProbe.VERSION);
    }

    public static void onClientTick(Minecraft mc) {
        lastClient = mc;
        if (mc != null && mc.f_26407825 != null) { // theWorld != null
            clientTicks++;
        }
    }

    public static void onProbeItemUse(int useCount) {
        ProbePacket tx = new ProbePacket(
                WorldlineOrnitheClientProbe.PROBE_BLOCK_ID,
                WorldlineOrnitheClientProbe.PROBE_ITEM_ID,
                WorldlineOrnitheClientProbe.PROBE_ENTITY_ID,
                useCount,
                "worldline:probe_event",
                "item_use");
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        tx.m_17566769(new DataOutputStream(raw));
        ProbePacket rx = new ProbePacket();
        rx.m_13296744(new DataInputStream(new ByteArrayInputStream(raw.toByteArray())));
        if (rx.blockId != tx.blockId || rx.itemId != tx.itemId || rx.entityId != tx.entityId
                || rx.sequence != tx.sequence || !rx.channel.equals(tx.channel)
                || !rx.eventName.equals(tx.eventName)) {
            throw new IllegalStateException("ProbePacket 0xE7 loopback mismatch");
        }
        rx.m_04853589(null);
        loopbackCount++;
        String msg = "worldline:ornithe_probe init=" + (clientInitialized ? 1 : 0)
                + " ticks=" + clientTicks + " use=" + useCount
                + " pkt=0xE7:" + loopbackCount + " bytes=" + raw.size();
        if (lastClient != null && lastClient.f_28235293 != null) { // ingameGUI
            lastClient.f_28235293.m_81906308(msg); // addChatMessage
        }
        System.out.println("WORLDLINE_ORNITHE_CLIENT_PROBE_EVENT " + msg);
    }
}
