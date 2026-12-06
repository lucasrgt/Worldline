package worldline.probe.ornithe;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.unmapped.C_03562565; // Packet (gt)
import net.minecraft.unmapped.C_10918870; // PacketHandler (me)

/** Deterministic custom server-to-client packet (0xE7) for the Ornithe probe. */
public final class ProbePacket extends C_03562565 {
    public int blockId;
    public int itemId;
    public int entityId;
    public int sequence;
    public String channel = "";
    public String eventName = "";

    public ProbePacket() {}

    public ProbePacket(int blockId, int itemId, int entityId, int sequence,
            String channel, String eventName) {
        this.blockId = blockId;
        this.itemId = itemId;
        this.entityId = entityId;
        this.sequence = sequence;
        this.channel = channel;
        this.eventName = eventName;
    }

    @Override
    public void m_13296744(DataInputStream in) { // read (official JAR strips throws IOException)
        try {
            blockId = in.readInt();
            itemId = in.readInt();
            entityId = in.readInt();
            sequence = in.readInt();
            channel = m_86150294(in, 64); // readString
            eventName = m_86150294(in, 64);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    @Override
    public void m_17566769(DataOutputStream out) { // write (official JAR strips throws IOException)
        try {
            out.writeInt(blockId);
            out.writeInt(itemId);
            out.writeInt(entityId);
            out.writeInt(sequence);
            m_80888813(channel, out); // writeString
            m_80888813(eventName, out);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    @Override
    public void m_04853589(C_10918870 handler) {} // handle

    @Override
    public int m_85604015() { // getSize
        return 16 + 2 + channel.length() * 2 + 2 + eventName.length() * 2;
    }
}
