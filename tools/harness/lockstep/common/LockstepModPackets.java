import java.nio.ByteBuffer;
import java.util.BitSet;
import java.util.List;

/**
 * Version-3 {@code k} lines: one per server-to-client packet whose id is not in the Beta 1.7.3
 * packet table, in the order the client received it, written after that client's {@code p} line:
 * {@code k <client> <id hex> <channel> <bytes> <hash>}, where bytes counts the whole wire packet
 * (id byte included) and hash is the first 16 hex digits of its SHA-256. The channel names the
 * loader's addressing: {@code modloadermp:<modId>/<packetType>} for ModLoaderMP's Packet230ModLoader
 * (0xE6, whose payload starts with those two ints), {@code stationapi:<type>} for StationAPI's
 * managed packets (0xFE, see {@link #stationApi}) with {@code /<identifier>} for a MessagePacket,
 * otherwise {@code -}.
 */
final class LockstepModPackets {
  /** Ids of Packet.addIdClassMapping in the official server JAR's Packet static initializer. */
  private static final BitSet VANILLA = new BitSet(256);

  static {
    for (int id : new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23,
        24, 25, 27, 28, 29, 30, 31, 32, 33, 34, 38, 39, 40, 50, 51, 52, 53, 54, 60, 61, 70, 71, 100, 101, 102, 103,
        104, 105, 106, 130, 131, 200, 255})
      VANILLA.set(id);
  }

  private LockstepModPackets() {
  }

  /**
   * StationAPI's managed packets share id 0xFE: an int raw id of the packet type in StationAPI's
   * PacketTypeRegistry, then the packet. A MessagePacket's body starts with its identifier as a
   * Beta string (a short length, then that many UTF-16 chars).
   */
  private static String stationApi(byte[] wire) {
    if (wire.length < 5)
      return "-";
    ByteBuffer buffer = ByteBuffer.wrap(wire, 1, wire.length - 1);
    String channel = "stationapi:" + buffer.getInt();
    if (buffer.remaining() < 2)
      return channel;
    int length = buffer.getShort();
    if (length < 1 || length > 128 || buffer.remaining() < 2 * length)
      return channel;
    StringBuilder identifier = new StringBuilder();
    for (int index = 0; index < length; index++)
      identifier.append(buffer.getChar());
    return identifier.toString().matches("[a-z0-9_.-]+:[a-z0-9_./-]+") ? channel + "/" + identifier : channel;
  }

  static void record(int client, byte[] wire, List<String> lines) {
    int id = wire[0] & 255;
    if (VANILLA.get(id))
      return;
    String channel = id == 0xE6 && wire.length >= 9
        ? "modloadermp:" + ByteBuffer.wrap(wire, 1, 8).getInt() + "/" + ByteBuffer.wrap(wire, 5, 4).getInt()
        : id == 0xFE ? stationApi(wire) : "-";
    lines.add("k " + client + " " + Integer.toHexString(id) + " " + channel + " " + wire.length + " "
        + HexDigest.hex(HexDigest.sha256().digest(wire)).substring(0, 16));
  }
}
