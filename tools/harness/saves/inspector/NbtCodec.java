import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Binary NBT decoding, lossless wire verification, level.dat normalization, and GZIP/SHA-256. */
final class NbtCodec {
  private static final char[] HEX = "0123456789abcdef".toCharArray();

  private NbtCodec() {
  }

  static NbtModel.NamedTag parseAndVerify(byte[] uncompressed) throws IOException {
    ByteArrayInputStream raw = new ByteArrayInputStream(uncompressed);
    DataInputStream in = new DataInputStream(raw);
    byte rootType = in.readByte();
    if (rootType != NbtModel.TAG_COMPOUND) {
      throw new IOException("expected root TAG_Compound (10), got " + rootType);
    }
    String rootName = in.readUTF();
    NbtModel.CompoundTag root = readCompound(in);
    if (raw.available() != 0) {
      throw new IOException("trailing bytes after NBT root: " + raw.available());
    }
    NbtModel.NamedTag parsed = new NbtModel.NamedTag(rootName, root);
    if (!Arrays.equals(uncompressed, parsed.encode(false))) {
      throw new IOException("lossless NBT wire verification failed");
    }
    return parsed;
  }

  private static NbtModel.Tag readPayload(byte type, DataInput in) throws IOException {
    switch (type) {
      case NbtModel.TAG_BYTE:
        return new NbtModel.ByteTag(in.readByte());
      case NbtModel.TAG_SHORT:
        return new NbtModel.ShortTag(in.readShort());
      case NbtModel.TAG_INT:
        return new NbtModel.IntTag(in.readInt());
      case NbtModel.TAG_LONG:
        return new NbtModel.LongTag(in.readLong());
      case NbtModel.TAG_FLOAT:
        return new NbtModel.FloatTag(in.readInt());
      case NbtModel.TAG_DOUBLE:
        return new NbtModel.DoubleTag(in.readLong());
      case NbtModel.TAG_BYTE_ARRAY: {
        int length = in.readInt();
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new NbtModel.ByteArrayTag(bytes);
      }
      case NbtModel.TAG_INT_ARRAY: {
        int length = in.readInt();
        int[] ints = new int[length];
        for (int index = 0; index < length; index++) {
          ints[index] = in.readInt();
        }
        return new NbtModel.IntArrayTag(ints);
      }
      case NbtModel.TAG_STRING:
        return new NbtModel.StringTag(in.readUTF());
      case NbtModel.TAG_LIST: {
        byte elemType = in.readByte();
        int count = in.readInt();
        List<NbtModel.Tag> items = new ArrayList<NbtModel.Tag>(count);
        for (int index = 0; index < count; index++) {
          items.add(readPayload(elemType, in));
        }
        return new NbtModel.ListTag(elemType, items);
      }
      case NbtModel.TAG_COMPOUND:
        return readCompound(in);
      default:
        throw new IOException("unknown NBT tag type: " + type);
    }
  }

  private static NbtModel.CompoundTag readCompound(DataInput in) throws IOException {
    LinkedHashMap<String, NbtModel.Tag> map = new LinkedHashMap<String, NbtModel.Tag>();
    while (true) {
      byte type = in.readByte();
      if (type == NbtModel.TAG_END) {
        return new NbtModel.CompoundTag(map);
      }
      String key = in.readUTF();
      map.put(key, readPayload(type, in));
    }
  }

  static NbtModel.NamedTag normalizeLevelDat(NbtModel.NamedTag root) throws IOException {
    NbtModel.CompoundTag outer = (NbtModel.CompoundTag) root.value();
    NbtModel.Tag dataTag = outer.get("Data");
    if (!(dataTag instanceof NbtModel.CompoundTag)) {
      throw new IOException("level.dat missing Data compound");
    }
    NbtModel.CompoundTag data = (NbtModel.CompoundTag) dataTag;
    NbtModel.Tag lpTag = data.get("LastPlayed");
    if (!(lpTag instanceof NbtModel.LongTag) || ((NbtModel.LongTag) lpTag).value() <= 0L) {
      throw new IOException("level.dat Data.LastPlayed must be positive TAG_Long");
    }
    LinkedHashMap<String, NbtModel.Tag> normalizedData =
        new LinkedHashMap<String, NbtModel.Tag>(data.entries());
    normalizedData.put("LastPlayed", new NbtModel.LongTag(0L));
    LinkedHashMap<String, NbtModel.Tag> normalizedOuter =
        new LinkedHashMap<String, NbtModel.Tag>(outer.entries());
    normalizedOuter.put("Data", new NbtModel.CompoundTag(normalizedData));
    return new NbtModel.NamedTag(root.name(), new NbtModel.CompoundTag(normalizedOuter));
  }

  static byte[] gunzip(byte[] gz) throws IOException {
    if (gz.length < 10 || (gz[0] & 0xFF) != 0x1F || (gz[1] & 0xFF) != 0x8B || gz[2] != 8) {
      throw new IOException("invalid GZIP header");
    }
    try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
      return readAll(in);
    }
  }

  static byte[] gzip(byte[] raw) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
      gz.write(raw);
    }
    return out.toByteArray();
  }

  static byte[] readAll(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buf = new byte[8192];
    int n;
    while ((n = in.read(buf)) >= 0) {
      out.write(buf, 0, n);
    }
    return out.toByteArray();
  }

  static boolean isGzip(byte[] bytes) {
    return bytes.length >= 2 && (bytes[0] & 0xFF) == 0x1F && (bytes[1] & 0xFF) == 0x8B;
  }

  static String sha256Hex(byte[] bytes) {
    try {
      return hex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }

  static String hex(byte[] bytes) {
    char[] out = new char[bytes.length * 2];
    for (int i = 0; i < bytes.length; i++) {
      int v = bytes[i] & 0xFF;
      out[i * 2] = HEX[v >>> 4];
      out[i * 2 + 1] = HEX[v & 0x0F];
    }
    return new String(out);
  }
}
