import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Beta 1.7.3 Protocol 14 packet framer and core decoder for both {@code C2S} and {@code S2C}.
 * Dispatches entity-range packets ({@code 0x14..0x28}) to {@link WireDecoderEntities} and
 * world/window/extension packets ({@code >= 0x32}) to {@link WireDecoderWorld}.
 */
public final class WireDecoder {
  static final String C2S = "C2S";
  static final String S2C = "S2C";

  private WireDecoder() {
  }

  public static final class FramedPacket {
    public final WirePacket packet;
    public final byte[] rawBytes;

    FramedPacket(WirePacket packet, byte[] rawBytes) {
      this.packet = packet;
      this.rawBytes = rawBytes;
    }
  }

  static final class RecordingStream extends FilterInputStream {
    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream(256);

    RecordingStream(InputStream in) {
      super(in);
    }

    void resetCapture() {
      buffer.reset();
    }

    byte[] captured() {
      return buffer.toByteArray();
    }

    @Override
    public int read() throws IOException {
      int b = super.read();
      if (b >= 0) {
        buffer.write(b);
      }
      return b;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
      int n = super.read(b, off, len);
      if (n > 0) {
        buffer.write(b, off, n);
      }
      return n;
    }
  }

  public static FramedPacket readNext(RecordingStream rec, DataInputStream in, String dir,
      int dirSeq, int globalSeq) throws IOException {
    rec.resetCapture();
    int id = rec.read();
    if (id < 0) {
      return null;
    }
    boolean s2c = S2C.equals(dir);
    if (!isAllowed(id, s2c)) {
      byte[] raw = rec.captured();
      String kind = isKnownId(id) ? "BAD_DIR_" + WirePacket.hexId(id)
          : "UNKNOWN_" + WirePacket.hexId(id);
      String detail = (isKnownId(id) ? "disallowed_direction" : "unknown_packet")
          + " id=" + WirePacket.hexId(id) + " dir=" + dir;
      WirePacket pkt = new WirePacket("", dir, dirSeq, globalSeq, id, kind, detail,
          sha256(raw), raw.length, true, null, null, 0, 0L, false, 0);
      return new FramedPacket(pkt, raw);
    }
    Decoded decoded;
    if (id <= 0x13) {
      decoded = decodeCore(id, s2c, in);
    } else if (id < 0x32) {
      decoded = WireDecoderEntities.decode(id, in);
    } else {
      decoded = WireDecoderWorld.decode(id, in, rec);
    }
    byte[] raw = rec.captured();
    String fields = decoded.fields;
    if (id == 0xE6 || id == 0xFE) {
      int payloadLen = Math.max(0, raw.length - 1);
      byte[] payload = new byte[payloadLen];
      System.arraycopy(raw, 1, payload, 0, payloadLen);
      fields = decoded.fields + " payload_len=" + payloadLen
          + " payload_sha256=" + sha256(payload);
    }
    WirePacket pkt = new WirePacket("", dir, dirSeq, globalSeq, id, decoded.name, fields,
        sha256(raw), raw.length, false, decoded.chunkKey, decoded.chunkDecompSha,
        decoded.chunkDecompLen, decoded.timeValue, decoded.onGround, 0);
    return new FramedPacket(pkt, raw);
  }

  static Decoded decodeCore(int id, boolean s2c, DataInputStream in) throws IOException {
    switch (id) {
      case 0x00:
        return Decoded.of("KeepAlive", "-");
      case 0x01: {
        int a = in.readInt();
        String user = readString16(in, 16);
        long seed = in.readLong();
        byte dim = in.readByte();
        String first = s2c ? "entity=@E(" + a + ")" : "proto=" + a;
        return Decoded.of("Login", first + " user=" + WirePacket.escapeString(user)
            + " seed=" + seed + " dim=" + dim);
      }
      case 0x02:
        return Decoded.of("Handshake", "str=" + WirePacket.escapeString(readString16(in, 32)));
      case 0x03:
        return Decoded.of("Chat", "msg=" + WirePacket.escapeString(readString16(in, 119)));
      case 0x04: {
        long time = in.readLong();
        return Decoded.time("UpdateTime", "time=" + time, time);
      }
      case 0x05:
        return Decoded.of("PlayerInventory", "entity=@E(" + in.readInt() + ") slot="
            + in.readShort() + " item=" + in.readShort() + ":" + in.readShort());
      case 0x06:
        return Decoded.of("SpawnPosition",
            "x=" + in.readInt() + " y=" + in.readInt() + " z=" + in.readInt());
      case 0x07:
        return Decoded.of("UseEntity", "user=@E(" + in.readInt() + ") target=@E("
            + in.readInt() + ") leftClick=" + in.readByte());
      case 0x08:
        return Decoded.of("UpdateHealth", "health=" + in.readShort());
      case 0x09:
        return Decoded.of("Respawn", "dim=" + in.readByte());
      case 0x0A: {
        boolean g = in.readUnsignedByte() != 0;
        return Decoded.flying("Flying", "onGround=" + g, g);
      }
      case 0x0B:
        return Decoded.of("PlayerPosition", "x=" + in.readDouble() + " y=" + in.readDouble()
            + " stance=" + in.readDouble() + " z=" + in.readDouble()
            + " onGround=" + (in.readUnsignedByte() != 0));
      case 0x0C:
        return Decoded.of("PlayerLook", "yaw=" + in.readFloat() + " pitch=" + in.readFloat()
            + " onGround=" + (in.readUnsignedByte() != 0));
      case 0x0D: {
        double x = in.readDouble(), a = in.readDouble(), b = in.readDouble(), z = in.readDouble();
        float yaw = in.readFloat(), pitch = in.readFloat();
        boolean g = in.readUnsignedByte() != 0;
        String ys = s2c ? "stance=" + a + " y=" + b : "y=" + a + " stance=" + b;
        return Decoded.of("PlayerLookMove", "x=" + x + " " + ys + " z=" + z
            + " yaw=" + yaw + " pitch=" + pitch + " onGround=" + g);
      }
      case 0x0E:
        return Decoded.of("BlockDig", "status=" + in.readUnsignedByte() + " pos=(" + in.readInt()
            + "," + in.readUnsignedByte() + "," + in.readInt() + ") face=" + in.readUnsignedByte());
      case 0x0F:
        return Decoded.of("Place", "pos=(" + in.readInt() + "," + in.readUnsignedByte() + ","
            + in.readInt() + ") dir=" + in.readUnsignedByte() + " item="
            + WireDecoderWorld.readOptItem(in));
      case 0x10:
        return Decoded.of("BlockItemSwitch", "slot=" + in.readShort());
      case 0x11:
        return Decoded.of("Sleep", "entity=@E(" + in.readInt() + ") mode=" + in.readByte()
            + " pos=(" + in.readInt() + "," + in.readByte() + "," + in.readInt() + ")");
      case 0x12:
        return Decoded.of("Animation", "entity=@E(" + in.readInt() + ") anim=" + in.readByte());
      case 0x13:
        return Decoded.of("EntityAction",
            "entity=@E(" + in.readInt() + ") action=" + in.readByte());
      default:
        throw new IOException("unhandled core packet " + WirePacket.hexId(id));
    }
  }

  static String readString16(DataInputStream in, int maxLen) throws IOException {
    short len = in.readShort();
    if (len < 0 || len > maxLen) {
      throw new IOException("invalid UTF-16 string length " + len + " (max " + maxLen + ")");
    }
    StringBuilder sb = new StringBuilder(len);
    for (int i = 0; i < len; i++) {
      sb.append(in.readChar());
    }
    return sb.toString();
  }

  static String sha256(byte[] data) throws IOException {
    try {
      return HexDigest.sha256Hex(data);
    } catch (Exception error) {
      throw new IOException("SHA-256 failed", error);
    }
  }

  static boolean isKnownId(int id) {
    return isAllowed(id, true) || isAllowed(id, false);
  }

  static boolean isAllowed(int id, boolean s2c) {
    switch (id) {
      case 0x00: case 0x01: case 0x02: case 0x03: case 0x09: case 0x0A: case 0x0B:
      case 0x0C: case 0x0D: case 0x12: case 0x65: case 0x6A: case 0x82: case 0xE6:
      case 0xFF:
        return true;
      case 0x04: case 0x05: case 0x06: case 0x08: case 0x11: case 0x14: case 0x15:
      case 0x16: case 0x17: case 0x18: case 0x19: case 0x1C: case 0x1D: case 0x1E:
      case 0x1F: case 0x20: case 0x21: case 0x22: case 0x26: case 0x27: case 0x28:
      case 0x32: case 0x33: case 0x34: case 0x35: case 0x36: case 0x3C: case 0x3D:
      case 0x46: case 0x47: case 0x64: case 0x67: case 0x68: case 0x69: case 0x83:
      case 0xC8:
        return s2c;
      case 0x07: case 0x0E: case 0x0F: case 0x10: case 0x13: case 0x1B: case 0x66:
      case 0xFE:
        return !s2c;
      default:
        return false;
    }
  }

  static final class Decoded {
    final String name;
    final String fields;
    final String chunkKey;
    final String chunkDecompSha;
    final int chunkDecompLen;
    final long timeValue;
    final boolean onGround;

    private Decoded(String name, String fields, String chunkKey, String chunkDecompSha,
        int chunkDecompLen, long timeValue, boolean onGround) {
      this.name = name;
      this.fields = fields;
      this.chunkKey = chunkKey;
      this.chunkDecompSha = chunkDecompSha;
      this.chunkDecompLen = chunkDecompLen;
      this.timeValue = timeValue;
      this.onGround = onGround;
    }

    static Decoded of(String name, String fields) {
      return new Decoded(name, fields, null, null, 0, 0L, false);
    }

    static Decoded time(String name, String fields, long timeValue) {
      return new Decoded(name, fields, null, null, 0, timeValue, false);
    }

    static Decoded flying(String name, String fields, boolean onGround) {
      return new Decoded(name, fields, null, null, 0, 0L, onGround);
    }

    static Decoded chunk(String name, String fields, String key, String decompSha, int decompLen) {
      return new Decoded(name, fields, key, decompSha, decompLen, 0L, false);
    }
  }
}
