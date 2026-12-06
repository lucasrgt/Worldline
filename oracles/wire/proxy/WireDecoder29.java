import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;

/**
 * Minecraft 1.2.5 Protocol 29 packet framer and core decoder for both {@code C2S} and {@code S2C}.
 * Covers all 68 vanilla Protocol 29 packet IDs (including {@code 0xFA} CustomPayload and
 * {@code 0xFE} ServerListPing) and flags unknown IDs and forbidden directions.
 */
public final class WireDecoder29 {
  private static final int MAX_NBT_GZIP = 65535;
  private static final int MAX_NBT_UNCOMP = 1_048_576;

  private WireDecoder29() {
  }

  public static WireDecoder.FramedPacket readNext(WireDecoder.RecordingStream rec,
      DataInputStream in, String dir, int dirSeq, int globalSeq) throws IOException {
    rec.resetCapture();
    int id = rec.read();
    if (id < 0) {
      return null;
    }
    boolean s2c = WireDecoder.S2C.equals(dir);
    if (!isAllowed(id, s2c)) {
      byte[] raw = rec.captured();
      String kind = isKnownId(id) ? "BAD_DIR_" + WirePacket.hexId(id)
          : "UNKNOWN_" + WirePacket.hexId(id);
      String detail = (isKnownId(id) ? "disallowed_direction" : "unknown_packet")
          + " id=" + WirePacket.hexId(id) + " dir=" + dir;
      WirePacket pkt = new WirePacket("", dir, dirSeq, globalSeq, id, kind, detail,
          WireDecoder.sha256(raw), raw.length, true, null, null, 0, 0L, false, 0);
      return new WireDecoder.FramedPacket(pkt, raw);
    }
    WireDecoder.Decoded decoded;
    if (id <= 0x13) {
      decoded = decodeCore(id, s2c, in);
    } else if (id < 0x32) {
      decoded = WireDecoder29Entities.decode(id, in);
    } else {
      decoded = WireDecoder29World.decode(id, in);
    }
    byte[] raw = rec.captured();
    WirePacket pkt = new WirePacket("", dir, dirSeq, globalSeq, id, decoded.name, decoded.fields,
        WireDecoder.sha256(raw), raw.length, false, decoded.chunkKey, decoded.chunkDecompSha,
        decoded.chunkDecompLen, decoded.timeValue, decoded.onGround, 0);
    return new WireDecoder.FramedPacket(pkt, raw);
  }

  private static WireDecoder.Decoded decodeCore(int id, boolean s2c, DataInputStream in)
      throws IOException {
    switch (id) {
      case 0x00:
        return WireDecoder.Decoded.of("KeepAlive", "id=" + in.readInt());
      case 0x01: {
        int a = in.readInt();
        String user = WireDecoder.readString16(in, 16);
        String levelType = WireDecoder.readString16(in, 16);
        int mode = in.readInt();
        int dim = in.readInt();
        byte diff = in.readByte();
        byte height = in.readByte();
        byte maxPlayers = in.readByte();
        String first = s2c ? "entity=@E(" + a + ")" : "proto=" + a;
        return WireDecoder.Decoded.of("Login", first + " user=" + WirePacket.escapeString(user)
            + " levelType=" + WirePacket.escapeString(levelType) + " mode=" + mode
            + " dim=" + dim + " diff=" + diff + " height=" + (height & 0xFF)
            + " maxPlayers=" + (maxPlayers & 0xFF));
      }
      case 0x02:
        return WireDecoder.Decoded.of("Handshake",
            "str=" + WirePacket.escapeString(WireDecoder.readString16(in, 64)));
      case 0x03: {
        int cap = s2c ? 32767 : 119;
        return WireDecoder.Decoded.of("Chat",
            "msg=" + WirePacket.escapeString(WireDecoder.readString16(in, cap)));
      }
      case 0x08:
        return WireDecoder.Decoded.of("UpdateHealth", "health=" + in.readShort()
            + " food=" + in.readShort() + " sat=" + in.readFloat());
      case 0x09: {
        int dim = in.readInt();
        byte diff = in.readByte();
        byte mode = in.readByte();
        short height = in.readShort();
        String levelType = WireDecoder.readString16(in, 16);
        return WireDecoder.Decoded.of("Respawn", "dim=" + dim + " diff=" + diff
            + " mode=" + mode + " height=" + height
            + " levelType=" + WirePacket.escapeString(levelType));
      }
      case 0x0F:
        return WireDecoder.Decoded.of("Place", "pos=(" + in.readInt() + ","
            + in.readUnsignedByte() + "," + in.readInt() + ") dir=" + in.readUnsignedByte()
            + " item=" + readItemStack(in));
      default:
        return WireDecoder.decodeCore(id, s2c, in);
    }
  }

  /**
   * Reads a Protocol 29 {@code ItemStack} with conditional GZIP-compressed NBT for the 49
   * vanilla Minecraft 1.2.5 damageable item IDs ({@code Item.isDamageable() || func_46003_i()}).
   */
  static String readItemStack(DataInputStream in) throws IOException {
    short id = in.readShort();
    if (id < 0) {
      return "empty";
    }
    byte count = in.readByte();
    short dmg = in.readShort();
    String base = id + ":" + count + ":" + dmg;
    if (!isDamageableItem(id)) {
      return base;
    }
    short nbtLen = in.readShort();
    if (nbtLen < 0) {
      return base;
    }
    if (nbtLen > MAX_NBT_GZIP) {
      throw new IOException("invalid ItemStack NBT length " + nbtLen);
    }
    byte[] gz = new byte[nbtLen];
    in.readFully(gz);
    byte[] rawNbt = nbtLen == 0 ? new byte[0] : gunzip(gz);
    return base + ":nbt(len=" + rawNbt.length + ",sha256=" + WireDecoder.sha256(rawNbt) + ")";
  }

  /** Exact 49 damageable item IDs verified from official 1.2.5 {@code Item} class ({@code id}). */
  static boolean isDamageableItem(int id) {
    return (id >= 256 && id <= 259) || id == 261 || (id >= 267 && id <= 279)
        || (id >= 283 && id <= 286) || (id >= 290 && id <= 294)
        || (id >= 298 && id <= 317) || id == 346 || id == 359;
  }

  private static byte[] gunzip(byte[] gz) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, gz.length * 2));
    byte[] buf = new byte[1024];
    try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
      int n;
      while ((n = in.read(buf)) > 0) {
        if (out.size() + n > MAX_NBT_UNCOMP) {
          throw new IOException("decompressed ItemStack NBT exceeds limit");
        }
        out.write(buf, 0, n);
      }
    }
    return out.toByteArray();
  }

  static boolean isKnownId(int id) {
    return isAllowed(id, true) || isAllowed(id, false);
  }

  static boolean isAllowed(int id, boolean s2c) {
    switch (id) {
      case 0x00: case 0x01: case 0x02: case 0x03: case 0x09: case 0x0A: case 0x0B:
      case 0x0C: case 0x0D: case 0x12: case 0x65: case 0x6A: case 0x6B: case 0x82:
      case 0xCA: case 0xFA: case 0xFF:
        return true;
      case 0x04: case 0x05: case 0x06: case 0x08: case 0x11: case 0x14: case 0x15:
      case 0x16: case 0x17: case 0x18: case 0x19: case 0x1A: case 0x1C: case 0x1D:
      case 0x1E: case 0x1F: case 0x20: case 0x21: case 0x22: case 0x23: case 0x26:
      case 0x27: case 0x28: case 0x29: case 0x2A: case 0x2B: case 0x32: case 0x33:
      case 0x34: case 0x35: case 0x36: case 0x3C: case 0x3D: case 0x46: case 0x47:
      case 0x64: case 0x67: case 0x68: case 0x69: case 0x83: case 0x84: case 0xC8:
      case 0xC9:
        return s2c;
      case 0x07: case 0x0E: case 0x0F: case 0x10: case 0x13: case 0x66: case 0x6C:
      case 0xFE:
        return !s2c;
      default:
        return false;
    }
  }
}
