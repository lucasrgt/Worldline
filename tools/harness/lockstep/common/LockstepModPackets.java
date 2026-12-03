import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.util.BitSet;
import java.util.List;

/**
 * Version-3 and modded version-4 {@code k} lines and C2S {@code mpkt} custom payload encoding.
 *
 * <p>S2C {@code k} lines record one entry per server-to-client packet whose id is not in the
 * game's vanilla non-custom packet table, in arrival order, written after that client's {@code p}
 * line: {@code k <client> <id hex> <channel> <bytes> <hash>}, where bytes counts the whole wire
 * packet (id byte included) and hash is the first 16 hex digits of its SHA-256. The channel names
 * the loader's addressing: {@code modloadermp:<modId>/<packetType>} for ModLoaderMP's
 * Packet230ModLoader (0xE6, whose payload starts with those two ints), {@code stationapi:<type>}
 * for StationAPI's managed packets (0xFE, see {@link #stationApi}) with {@code /<identifier>} for a
 * MessagePacket, {@code custom:<channel>} for Protocol 29 {@code Packet250CustomPayload} (0xFA),
 * otherwise {@code -}.
 *
 * <p>C2S {@code mpkt <client> <channel> <hex-payload>} encodes a raw custom payload into the exact
 * same wire framing: {@code modloadermp:<modId>/<packetType>} (0xE6),
 * {@code stationapi:<rawId|namespace:path>[/<messageId>]} (0xFE), {@code custom:<channel>} (0xFA)
 * or {@code raw:<hexId>}.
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
    return id == 0xFE ? stationApi(wire) : "-";
  }

  /** Encodes {@code mpkt <client> <channel> <hex-payload>} into a full C2S wire packet. */
  static byte[] encode(String channel, String hexPayload, ClassLoader loader) {
    final byte[] payload = decodeHex(hexPayload);
    if (channel.startsWith("modloadermp:")) {
      String rest = channel.substring("modloadermp:".length());
      int slash = rest.indexOf('/');
      LockstepScript.require(slash > 0 && slash + 1 < rest.length() && rest.indexOf('/', slash + 1) < 0,
          "modloadermp channel must be modloadermp:<modId>/<packetType>: " + channel);
      final int modId = Integer.parseInt(rest.substring(0, slash));
      final int packetType = Integer.parseInt(rest.substring(slash + 1));
      return LockstepWire.packet(0xE6, new LockstepWire.Body() {
        @Override
        public void write(DataOutputStream out) throws IOException {
          out.writeInt(modId);
          out.writeInt(packetType);
          out.write(payload);
        }
      });
    }
    if (channel.startsWith("stationapi:")) {
      String rest = channel.substring("stationapi:".length());
      int slash = rest.indexOf('/');
      final String typeSpec = slash >= 0 ? rest.substring(0, slash) : rest;
      final String messageId = slash >= 0 ? rest.substring(slash + 1) : null;
      LockstepScript.require(!typeSpec.isEmpty() && (messageId == null || !messageId.isEmpty()),
          "malformed stationapi channel: " + channel);
      String lookup = messageId != null && typeSpec.equals("message") ? "stationapi:message" : typeSpec;
      final int rawId = resolveStationApiType(lookup, loader);
      return LockstepWire.packet(0xFE, new LockstepWire.Body() {
        @Override
        public void write(DataOutputStream out) throws IOException {
          out.writeInt(rawId);
          if (messageId != null)
            LockstepWire.string(out, messageId);
          out.write(payload);
        }
      });
    }
    if (channel.startsWith("custom:")) {
      final String name = channel.substring("custom:".length());
      LockstepScript.require(!name.isEmpty() && payload.length <= Short.MAX_VALUE,
          "malformed custom payload channel or length: " + channel);
      return LockstepWire.packet(0xFA, new LockstepWire.Body() {
        @Override
        public void write(DataOutputStream out) throws IOException {
          LockstepWire.string(out, name);
          out.writeShort(payload.length);
          out.write(payload);
        }
      });
    }
    if (channel.startsWith("raw:")) {
      int id = Integer.parseInt(channel.substring("raw:".length()), 16);
      LockstepScript.require(id >= 0 && id <= 255, "raw packet id out of range: " + channel);
      return LockstepWire.packet(id, new LockstepWire.Body() {
        @Override
        public void write(DataOutputStream out) throws IOException {
          out.write(payload);
        }
      });
    }
    throw new IllegalArgumentException("unsupported mpkt channel: " + channel);
  }

  private static int resolveStationApiType(String spec, ClassLoader loader) {
    if (spec.matches("-?\\d+"))
      return Integer.parseInt(spec);
    try {
      MethodHandles.Lookup lookup = MethodHandles.publicLookup();
      Class<?> holder = Class.forName(
          "net.modificationstation.stationapi.api.registry.PacketTypeRegistry", true, loader);
      Object registry = holder.getField("INSTANCE").get(null);
      Class<?> idType = Class.forName(
          "net.modificationstation.stationapi.api.util.Identifier", true, loader);
      Object identifier = lookup.findStatic(idType, "of", MethodType.methodType(idType, String.class))
          .invoke(spec);
      Class<?> regType = Class.forName(
          "net.modificationstation.stationapi.api.registry.Registry", true, loader);
      Object packetType = lookup.findVirtual(regType, "get", MethodType.methodType(Object.class, idType))
          .invoke(registry, identifier);
      LockstepScript.require(packetType != null, "unknown StationAPI packet type: " + spec);
      int rawId = (int) lookup.findVirtual(regType, "getRawId", MethodType.methodType(int.class, Object.class))
          .invoke(registry, packetType);
      LockstepScript.require(rawId >= 0, "unregistered StationAPI packet type: " + spec);
      return rawId;
    } catch (Throwable error) {
      if (error instanceof IllegalArgumentException)
        throw (IllegalArgumentException) error;
      throw new IllegalStateException("cannot resolve StationAPI packet type " + spec, error);
    }
  }

  private static byte[] decodeHex(String hex) {
    if (hex.equals("-"))
      return new byte[0];
    LockstepScript.require(hex.length() % 2 == 0, "mpkt hex payload must have even length: " + hex);
    byte[] out = new byte[hex.length() / 2];
    for (int index = 0; index < out.length; index++) {
      int hi = Character.digit(hex.charAt(index * 2), 16);
      int lo = Character.digit(hex.charAt(index * 2 + 1), 16);
      LockstepScript.require(hi >= 0 && lo >= 0, "invalid hex in mpkt payload: " + hex);
      out[index] = (byte) ((hi << 4) | lo);
    }
    return out;
  }
}
