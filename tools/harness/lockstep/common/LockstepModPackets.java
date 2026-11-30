import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.BitSet;
import java.util.List;

/**
 * Version-3 and modded version-4 {@code k} lines: one per server-to-client packet whose id is not
 * in the game's vanilla non-custom packet table, in arrival order, written after that client's
 * {@code p} line: {@code k <client> <id hex> <channel> <bytes> <hash>}. Decodes ModLoaderMP
 * {@code Packet230ModLoader} (0xE6) as {@code modloadermp:<modId>/<packetType>} and Protocol 29
 * {@code Packet250CustomPayload} (0xFA) as {@code custom:<channel>}.
 */
final class LockstepModPackets {
  private static final BitSet VANILLA = new BitSet(256);
  private static final BitSet VANILLA_29 = new BitSet(256);

  static {
    for (int id : new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23,
        24, 25, 27, 28, 29, 30, 31, 32, 33, 34, 38, 39, 40, 50, 51, 52, 53, 54, 60, 61, 70, 71, 100, 101, 102, 103,
        104, 105, 106, 130, 131, 200, 255}) {
      VANILLA.set(id);
      VANILLA_29.set(id);
    }
    for (int id : new int[] {26, 35, 41, 42, 43, 107, 108, 132, 201, 202, 254})
      VANILLA_29.set(id);
  }

  private LockstepModPackets() {
  }

  static void record(int client, byte[] wire, List<String> lines) {
    record(client, wire, LockstepClient.PROTOCOL, lines);
  }

  static void record(int client, byte[] wire, int protocol, List<String> lines) {
    int id = wire[0] & 255;
    if ((protocol == LockstepClient.PROTOCOL_29 ? VANILLA_29 : VANILLA).get(id))
      return;
    String channel = channel(id, wire);
    lines.add("k " + client + " " + Integer.toHexString(id) + " " + channel + " " + wire.length + " "
        + HexDigest.hex(HexDigest.sha256().digest(wire)).substring(0, 16));
  }

  private static String channel(int id, byte[] wire) {
    if (id == 0xE6 && wire.length >= 9)
      return "modloadermp:" + ByteBuffer.wrap(wire, 1, 8).getInt() + "/" + ByteBuffer.wrap(wire, 5, 4).getInt();
    if (id == 0xFA && wire.length >= 3) {
      try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(wire, 1, wire.length - 1))) {
        return "custom:" + LockstepWire.readString(in).replace(' ', '_');
      } catch (IOException ignored) {
        return "custom:?";
      }
    }
    return "-";
  }
}
