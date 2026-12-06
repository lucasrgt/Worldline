import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Forge 1.2.5 and 1.2.5-mod custom payload ({@code 0xFA}) reactions for LockstepClient: echoes the
 * Forge {@code PacketModList} login handshake with {@code has4096=true} and updates the client's
 * open window id from Forge {@code PacketOpenGUI} and EnderStorage {@code openChestGui}.
 */
final class LockstepForgeClient {
  static final int FORGE_LOGIN_MAGIC = 68066119;

  private LockstepForgeClient() {
  }

  static void onCustomPayload(LockstepClient client, DataInputStream in) throws IOException {
    String channel = LockstepWire.readString(in);
    int length = in.readShort() & 0xFFFF;
    byte[] data = new byte[length];
    in.readFully(data);
    if (length == 0)
      return;
    DataInputStream payload = new DataInputStream(new ByteArrayInputStream(data));
    int type = payload.readUnsignedByte();
    if (channel.equals("Forge")) {
      if (type == 2)
        replyModList(client, payload);
      else if (type == 5 && length >= 5)
        client.window = payload.readInt();
    } else if (channel.equals("EnderStorage") && type == 2 && length >= 2) {
      client.window = payload.readByte();
    }
  }

  private static void replyModList(LockstepClient client, DataInputStream payload) throws IOException {
    int count = payload.readInt();
    List<String> mods = new ArrayList<>(Math.max(0, count));
    for (int index = 0; index < count; index++) {
      payload.readInt();
      mods.add(payload.readUTF());
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeByte(2);
      out.writeInt(mods.size());
      for (String mod : mods)
        out.writeUTF(mod);
      out.writeBoolean(true);
    }
    byte[] reply = bytes.toByteArray();
    client.send(0xFA, out -> {
      LockstepWire.string(out, "Forge");
      out.writeShort(reply.length);
      out.write(reply);
    });
  }
}
