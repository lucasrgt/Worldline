import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Protocol 14 decoder for world, container, sign, map, statistic, {@code 0xE6} ModLoaderMP,
 * {@code 0xFE} ServerListPing, and {@code 0xFF} KickDisconnect packets.
 */
final class WireDecoderWorld {
  private static final int MAX_MLMP_ARRAY = 65535;
  private static final int MAX_CHUNK_COMPRESSED = 2_000_000;
  private static final int MAX_EXPLOSION_RECORDS = 1_000_000;

  private WireDecoderWorld() {
  }

  static WireDecoder.Decoded decode(int id, DataInputStream in, WireDecoder.RecordingStream rec)
      throws IOException {
    switch (id) {
      case 0x32:
        return WireDecoder.Decoded.of("PreChunk", "cx=" + in.readInt() + " cz=" + in.readInt()
            + " load=" + (in.readUnsignedByte() != 0));
      case 0x33:
        return decodeMapChunk(in);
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
        return decodeExplosion(in);
      case 0x3D:
        return WireDecoder.Decoded.of("DoorChange", "effect=" + in.readInt() + " pos=("
            + in.readInt() + "," + in.readByte() + "," + in.readInt() + ") data=" + in.readInt());
      case 0x46:
        return WireDecoder.Decoded.of("Bed", "reason=" + in.readByte());
      case 0x47:
        return WireDecoder.Decoded.of("Weather", "entity=@E(" + in.readInt() + ") type="
            + in.readByte() + " pos=(" + in.readInt() + "," + in.readInt() + ","
            + in.readInt() + ")");
      case 0x64:
        return WireDecoder.Decoded.of("OpenWindow", "win=" + in.readByte() + " type="
            + in.readByte() + " title=" + WirePacket.escapeString(in.readUTF())
            + " slots=" + in.readByte());
      case 0x65:
        return WireDecoder.Decoded.of("CloseWindow", "win=" + in.readByte());
      case 0x66:
        return WireDecoder.Decoded.of("WindowClick", "win=" + in.readByte() + " slot="
            + in.readShort() + " btn=" + in.readByte() + " action=" + in.readShort()
            + " shift=" + in.readBoolean() + " item=" + readOptItem(in));
      case 0x67:
        return WireDecoder.Decoded.of("SetSlot",
            "win=" + in.readByte() + " slot=" + in.readShort() + " item=" + readOptItem(in));
      case 0x68:
        return decodeWindowItems(in);
      case 0x69:
        return WireDecoder.Decoded.of("UpdateProgressbar", "win=" + in.readByte()
            + " bar=" + in.readShort() + " val=" + in.readShort());
      case 0x6A:
        return WireDecoder.Decoded.of("Transaction", "win=" + in.readByte() + " action="
            + in.readShort() + " accepted=" + (in.readByte() != 0));
      case 0x82:
        return decodeSign(in);
      case 0x83: {
        short item = in.readShort(), map = in.readShort();
        int len = in.readUnsignedByte();
        byte[] data = new byte[len];
        in.readFully(data);
        return WireDecoder.Decoded.of("MapData", "item=" + item + " map=" + map + " len=" + len
            + " data_sha256=" + WireDecoder.sha256(data));
      }
      case 0xC8:
        return WireDecoder.Decoded.of("Statistic",
            "stat=" + in.readInt() + " delta=" + in.readByte());
      case 0xE6:
        return decodeModLoaderMp(in);
      case 0xFE:
        return decodeServerListPing(rec);
      case 0xFF:
        return WireDecoder.Decoded.of("KickDisconnect",
            "reason=" + WirePacket.escapeString(WireDecoder.readString16(in, 256)));
      default:
        throw new IOException("unhandled world packet " + WirePacket.hexId(id));
    }
  }

  private static WireDecoder.Decoded decodeSign(DataInputStream in) throws IOException {
    int x = in.readInt();
    short y = in.readShort();
    int z = in.readInt();
    StringBuilder sb = new StringBuilder();
    sb.append("pos=(").append(x).append(',').append(y).append(',').append(z).append(") lines=[");
    for (int i = 0; i < 4; i++) {
      if (i > 0) {
        sb.append(',');
      }
      sb.append(WirePacket.escapeString(WireDecoder.readString16(in, 15)));
    }
    return WireDecoder.Decoded.of("UpdateSign", sb.append(']').toString());
  }

  private static WireDecoder.Decoded decodeMapChunk(DataInputStream in) throws IOException {
    int x = in.readInt();
    short y = in.readShort();
    int z = in.readInt();
    int sx = in.readUnsignedByte() + 1, sy = in.readUnsignedByte() + 1;
    int sz = in.readUnsignedByte() + 1;
    int compLen = in.readInt();
    if (compLen < 0 || compLen > MAX_CHUNK_COMPRESSED) {
      throw new IOException("invalid MapChunk compressed size " + compLen);
    }
    byte[] compressed = new byte[compLen];
    in.readFully(compressed);
    byte[] inflated = inflate(compressed, sx * sy * sz * 5 / 2);
    String decompSha = WireDecoder.sha256(inflated);
    String fields = "pos=(" + x + "," + y + "," + z + ") size=(" + sx + "," + sy + "," + sz
        + ") decomp_len=" + inflated.length + " decomp_sha256=" + decompSha;
    return WireDecoder.Decoded.chunk("MapChunk", fields, x + "," + y + "," + z,
        decompSha, inflated.length);
  }

  private static byte[] inflate(byte[] compressed, int expected) throws IOException {
    Inflater inflater = new Inflater();
    inflater.setInput(compressed);
    ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(256, expected));
    byte[] buf = new byte[4096];
    try {
      while (!inflater.finished()) {
        int n = inflater.inflate(buf);
        if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
          break;
        }
        if (n > 0) {
          out.write(buf, 0, n);
        }
      }
      byte[] result = out.toByteArray();
      if (result.length != expected) {
        throw new IOException("MapChunk inflated length " + result.length + " != " + expected);
      }
      return result;
    } catch (DataFormatException error) {
      throw new IOException("MapChunk zlib inflate failed", error);
    } finally {
      inflater.end();
    }
  }

  private static WireDecoder.Decoded decodeMultiBlockChange(DataInputStream in) throws IOException {
    int cx = in.readInt(), cz = in.readInt(), size = in.readUnsignedShort();
    short[] coords = new short[size];
    for (int i = 0; i < size; i++) {
      coords[i] = in.readShort();
    }
    byte[] types = new byte[size], metas = new byte[size];
    in.readFully(types);
    in.readFully(metas);
    StringBuilder sb = new StringBuilder();
    sb.append("cx=").append(cx).append(" cz=").append(cz).append(" count=").append(size)
        .append(" changes=[");
    for (int i = 0; i < size; i++) {
      if (i > 0) {
        sb.append(',');
      }
      sb.append((coords[i] >> 12) & 15).append(':').append(coords[i] & 255).append(':')
          .append((coords[i] >> 8) & 15).append('=').append(types[i] & 0xFF).append(':')
          .append(metas[i] & 0xFF);
    }
    return WireDecoder.Decoded.of("MultiBlockChange", sb.append(']').toString());
  }

  private static WireDecoder.Decoded decodeExplosion(DataInputStream in) throws IOException {
    double x = in.readDouble(), y = in.readDouble(), z = in.readDouble();
    float radius = in.readFloat();
    int count = in.readInt();
    if (count < 0 || count > MAX_EXPLOSION_RECORDS) {
      throw new IOException("invalid Explosion count " + count);
    }
    byte[] offsets = new byte[Math.multiplyExact(count, 3)];
    in.readFully(offsets);
    return WireDecoder.Decoded.of("Explosion", "pos=(" + x + "," + y + "," + z + ") radius="
        + radius + " count=" + count + " records_sha256=" + WireDecoder.sha256(offsets));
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
      String item = readOptItem(in);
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

  private static WireDecoder.Decoded decodeModLoaderMp(DataInputStream in) throws IOException {
    int modId = in.readInt(), packetType = in.readInt();
    int nInt = readBoundedLen(in, "ModLoaderMP dataInt");
    for (int i = 0; i < nInt; i++) {
      in.readInt();
    }
    int nFloat = readBoundedLen(in, "ModLoaderMP dataFloat");
    for (int i = 0; i < nFloat; i++) {
      in.readFloat();
    }
    int nStr = readBoundedLen(in, "ModLoaderMP dataString");
    for (int i = 0; i < nStr; i++) {
      byte[] raw = new byte[readBoundedLen(in, "ModLoaderMP string")];
      in.readFully(raw);
    }
    return WireDecoder.Decoded.of("ModLoaderMP", "opaque modId=" + modId + " type=" + packetType
        + " ints=" + nInt + " floats=" + nFloat + " strings=" + nStr);
  }

  private static WireDecoder.Decoded decodeServerListPing(WireDecoder.RecordingStream rec)
      throws IOException {
    int avail = rec.available();
    if (avail > 0) {
      byte[] ext = new byte[Math.min(avail, 256)];
      return WireDecoder.Decoded.of("ServerListPing",
          "opaque ext_bytes=" + Math.max(0, rec.read(ext, 0, ext.length)));
    }
    return WireDecoder.Decoded.of("ServerListPing", "opaque");
  }

  private static int readBoundedLen(DataInputStream in, String label) throws IOException {
    int n = in.readInt();
    if (n < 0 || n > MAX_MLMP_ARRAY) {
      throw new IOException("invalid " + label + " length " + n);
    }
    return n;
  }

  static String readOptItem(DataInputStream in) throws IOException {
    short id = in.readShort();
    return id < 0 ? "empty" : id + ":" + in.readByte() + ":" + in.readShort();
  }
}
