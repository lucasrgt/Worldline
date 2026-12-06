import java.io.DataInputStream;
import java.io.IOException;

/**
 * Protocol 29 decoder for Anvil chunks, packed multi-block changes, containers with conditional
 * GZIP NBT items, tile entity data, player info/abilities, {@code 0xFA} CustomPayload, and
 * {@code 0xFE} ServerListPing ({@code 0x32..0xFF}).
 */
final class WireDecoder29World {
  private static final int MAX_CHUNK_COMPRESSED = 2_000_000;
  private static final int MAX_MULTI_BYTES = 1_048_576;

  private WireDecoder29World() {
  }

  static WireDecoder.Decoded decode(int id, DataInputStream in) throws IOException {
    switch (id) {
      case 0x32:
        return WireDecoder.Decoded.of("PreChunk", "cx=" + in.readInt() + " cz=" + in.readInt()
            + " load=" + (in.readUnsignedByte() != 0));
      case 0x33:
        return decodeAnvilChunk(in);
      case 0x34:
        return decodeMultiBlockChange(in);
      case 0x35:
        return WireDecoder.Decoded.of("BlockChange", "pos=(" + in.readInt() + ","
            + in.readUnsignedByte() + "," + in.readInt() + ") block="
            + in.readUnsignedByte() + ":" + in.readUnsignedByte());
      case 0x36:
        return WireDecoder.Decoded.of("PlayNoteBlock", "pos=(" + in.readInt() + ","
            + in.readShort() + "," + in.readInt() + ") inst=" + in.readUnsignedByte()
            + " pitch=" + in.readUnsignedByte());
      case 0x3C:
        return WireDecoderWorld.decodeExplosion(in);
      case 0x3D:
        return WireDecoder.Decoded.of("DoorChange", "effect=" + in.readInt() + " pos=("
            + in.readInt() + "," + in.readUnsignedByte() + "," + in.readInt()
            + ") data=" + in.readInt());
      case 0x46:
        return WireDecoder.Decoded.of("Bed",
            "reason=" + in.readByte() + " gameMode=" + in.readByte());
      case 0x47:
        return WireDecoder.Decoded.of("Weather", "entity=@E(" + in.readInt() + ") type="
            + in.readByte() + " pos=(" + in.readInt() + "," + in.readInt() + ","
            + in.readInt() + ")");
      case 0x64:
        return WireDecoder.Decoded.of("OpenWindow", "win=" + in.readUnsignedByte() + " type="
            + in.readUnsignedByte() + " title="
            + WirePacket.escapeString(WireDecoder.readString16(in, 32))
            + " slots=" + in.readUnsignedByte());
      case 0x65:
        return WireDecoder.Decoded.of("CloseWindow", "win=" + in.readByte());
      case 0x66:
        return WireDecoder.Decoded.of("WindowClick", "win=" + in.readByte() + " slot="
            + in.readShort() + " btn=" + in.readByte() + " action=" + in.readShort()
            + " shift=" + in.readBoolean() + " item=" + WireDecoder29.readItemStack(in));
      case 0x67:
        return WireDecoder.Decoded.of("SetSlot", "win=" + in.readByte() + " slot="
            + in.readShort() + " item=" + WireDecoder29.readItemStack(in));
      case 0x68:
        return decodeWindowItems(in);
      case 0x69:
        return WireDecoder.Decoded.of("UpdateProgressbar", "win=" + in.readByte()
            + " bar=" + in.readShort() + " val=" + in.readShort());
      case 0x6A:
        return WireDecoder.Decoded.of("Transaction", "win=" + in.readByte() + " action="
            + in.readShort() + " accepted=" + (in.readByte() != 0));
      case 0x6B:
        return WireDecoder.Decoded.of("CreativeSetSlot",
            "slot=" + in.readShort() + " item=" + WireDecoder29.readItemStack(in));
      case 0x6C:
        return WireDecoder.Decoded.of("EnchantItem",
            "win=" + in.readByte() + " index=" + in.readByte());
      case 0x82:
        return WireDecoderWorld.decodeSign(in);
      case 0x83: {
        short item = in.readShort(), map = in.readShort();
        int len = in.readUnsignedByte();
        byte[] data = new byte[len];
        in.readFully(data);
        return WireDecoder.Decoded.of("MapData", "item=" + item + " map=" + map + " len=" + len
            + " data_sha256=" + WireDecoder.sha256(data));
      }
      case 0x84:
        return WireDecoder.Decoded.of("TileEntityData", "pos=(" + in.readInt() + ","
            + in.readShort() + "," + in.readInt() + ") action=" + in.readByte()
            + " c1=" + in.readInt() + " c2=" + in.readInt() + " c3=" + in.readInt());
      case 0xC8:
        return WireDecoder.Decoded.of("Statistic",
            "stat=" + in.readInt() + " delta=" + in.readByte());
      case 0xC9:
        return WireDecoder.Decoded.of("PlayerInfo",
            "name=" + WirePacket.escapeString(WireDecoder.readString16(in, 16))
            + " online=" + (in.readByte() != 0) + " ping=" + in.readShort());
      case 0xCA:
        return WireDecoder.Decoded.of("PlayerAbilities", "invuln=" + in.readBoolean()
            + " flying=" + in.readBoolean() + " allowFly=" + in.readBoolean()
            + " creative=" + in.readBoolean());
      case 0xFA:
        return decodeCustomPayload(in);
      case 0xFE:
        return WireDecoder.Decoded.of("ServerListPing", "-");
      case 0xFF:
        return WireDecoder.Decoded.of("KickDisconnect",
            "reason=" + WirePacket.escapeString(WireDecoder.readString16(in, 256)));
      default:
        throw new IOException("unhandled Protocol 29 world packet " + WirePacket.hexId(id));
    }
  }

  private static WireDecoder.Decoded decodeAnvilChunk(DataInputStream in) throws IOException {
    int cx = in.readInt();
    int cz = in.readInt();
    boolean init = in.readBoolean();
    int primaryMask = in.readUnsignedShort();
    int addMask = in.readUnsignedShort();
    int compLen = in.readInt();
    int unused = in.readInt();
    if (compLen < 0 || compLen > MAX_CHUNK_COMPRESSED) {
      throw new IOException("invalid Anvil MapChunk compressed size " + compLen);
    }
    byte[] compressed = new byte[compLen];
    in.readFully(compressed);
    int sections = Integer.bitCount(primaryMask);
    int addSections = Integer.bitCount(addMask);
    int expected = 2048 * (5 * sections + addSections) + (init ? 256 : 0);
    byte[] inflated = WireDecoderWorld.inflate(compressed, expected);
    String decompSha = WireDecoder.sha256(inflated);
    String fields = "cx=" + cx + " cz=" + cz + " init=" + init
        + " pmask=" + String.format("0x%04X", primaryMask)
        + " amask=" + String.format("0x%04X", addMask)
        + " unused=" + unused + " decomp_len=" + inflated.length
        + " decomp_sha256=" + decompSha;
    String key = String.format("%010d,%010d,%d,%04X,%04X",
        cx + 1_000_000_000, cz + 1_000_000_000, init ? 1 : 0, primaryMask, addMask);
    return WireDecoder.Decoded.chunk("MapChunk", fields, key, decompSha, inflated.length);
  }

  private static WireDecoder.Decoded decodeMultiBlockChange(DataInputStream in) throws IOException {
    int cx = in.readInt();
    int cz = in.readInt();
    int count = in.readUnsignedShort();
    int dataLen = in.readInt();
    if (dataLen < 0 || dataLen > MAX_MULTI_BYTES || (dataLen > 0 && dataLen != count * 4)) {
      throw new IOException("invalid 1.2.5 MultiBlockChange len=" + dataLen + " count=" + count);
    }
    byte[] data = new byte[dataLen];
    if (dataLen > 0) {
      in.readFully(data);
    }
    StringBuilder sb = new StringBuilder();
    sb.append("cx=").append(cx).append(" cz=").append(cz).append(" count=").append(count)
        .append(" changes=[");
    int records = dataLen / 4;
    for (int i = 0; i < records; i++) {
      if (i > 0) {
        sb.append(',');
      }
      int off = i * 4;
      int coord = ((data[off] & 0xFF) << 8) | (data[off + 1] & 0xFF);
      int blockData = ((data[off + 2] & 0xFF) << 8) | (data[off + 3] & 0xFF);
      sb.append((coord >> 12) & 15).append(':').append(coord & 255).append(':')
          .append((coord >> 8) & 15).append('=').append((blockData >> 4) & 0xFFF)
          .append(':').append(blockData & 15);
    }
    return WireDecoder.Decoded.of("MultiBlockChange", sb.append(']').toString());
  }

  private static WireDecoder.Decoded decodeWindowItems(DataInputStream in) throws IOException {
    byte wid = in.readByte();
    short count = in.readShort();
    if (count < 0 || count > 256) {
      throw new IOException("invalid WindowItems count " + count);
    }
    StringBuilder sb = new StringBuilder();
    sb.append("win=").append(wid).append(" count=").append(count).append(" nonEmpty=[");
    boolean first = true;
    for (int i = 0; i < count; i++) {
      String item = WireDecoder29.readItemStack(in);
      if (!"empty".equals(item)) {
        if (!first) {
          sb.append(',');
        }
        first = false;
        sb.append(i).append('=').append(item);
      }
    }
    return WireDecoder.Decoded.of("WindowItems", sb.append(']').toString());
  }

  private static WireDecoder.Decoded decodeCustomPayload(DataInputStream in) throws IOException {
    String channel = WireDecoder.readString16(in, 16);
    short len = in.readShort();
    byte[] payload = new byte[0];
    if (len > 0 && len < 32767) {
      payload = new byte[len];
      in.readFully(payload);
    }
    return WireDecoder.Decoded.of("CustomPayload",
        "channel=" + WirePacket.escapeString(channel) + " len=" + len
        + " payload_sha256=" + WireDecoder.sha256(payload));
  }
}
