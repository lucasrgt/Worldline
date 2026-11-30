import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Binary NBT decoding, lossless wire verification, level.dat normalization, and GZIP/SHA-256. */
final class NbtCodec {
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
    return switch (type) {
      case NbtModel.TAG_BYTE -> new NbtModel.ByteTag(in.readByte());
      case NbtModel.TAG_SHORT -> new NbtModel.ShortTag(in.readShort());
      case NbtModel.TAG_INT -> new NbtModel.IntTag(in.readInt());
      case NbtModel.TAG_LONG -> new NbtModel.LongTag(in.readLong());
      case NbtModel.TAG_FLOAT -> new NbtModel.FloatTag(in.readInt());
      case NbtModel.TAG_DOUBLE -> new NbtModel.DoubleTag(in.readLong());
      case NbtModel.TAG_BYTE_ARRAY -> {
        int length = in.readInt();
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        yield new NbtModel.ByteArrayTag(bytes);
      }
      case NbtModel.TAG_STRING -> new NbtModel.StringTag(in.readUTF());
      case NbtModel.TAG_LIST -> {
        byte elemType = in.readByte();
        int count = in.readInt();
        List<NbtModel.Tag> items = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
          items.add(readPayload(elemType, in));
        }
        yield new NbtModel.ListTag(elemType, items);
      }
      case NbtModel.TAG_COMPOUND -> readCompound(in);
      default -> throw new IOException("unknown Beta 1.7.3 NBT tag type: " + type);
    };
  }

  private static NbtModel.CompoundTag readCompound(DataInput in) throws IOException {
    LinkedHashMap<String, NbtModel.Tag> map = new LinkedHashMap<>();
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
    if (!(outer.get("Data") instanceof NbtModel.CompoundTag data)) {
      throw new IOException("level.dat missing Data compound");
    }
    if (!(data.get("LastPlayed") instanceof NbtModel.LongTag lp) || lp.value() <= 0L) {
      throw new IOException("level.dat Data.LastPlayed must be positive TAG_Long");
    }
    LinkedHashMap<String, NbtModel.Tag> normalizedData = new LinkedHashMap<>(data.entries());
    normalizedData.put("LastPlayed", new NbtModel.LongTag(0L));
    LinkedHashMap<String, NbtModel.Tag> normalizedOuter = new LinkedHashMap<>(outer.entries());
    normalizedOuter.put("Data", new NbtModel.CompoundTag(normalizedData));
    return new NbtModel.NamedTag(root.name(), new NbtModel.CompoundTag(normalizedOuter));
  }

  static byte[] gunzip(byte[] gz) throws IOException {
    if (gz.length < 10 || (gz[0] & 0xFF) != 0x1F || (gz[1] & 0xFF) != 0x8B || gz[2] != 8) {
      throw new IOException("invalid GZIP header");
    }
    try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
      return in.readAllBytes();
    }
  }

  static byte[] gzip(byte[] raw) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
      gz.write(raw);
    }
    return out.toByteArray();
  }

  static boolean isGzip(byte[] bytes) {
    return bytes.length >= 2 && (bytes[0] & 0xFF) == 0x1F && (bytes[1] & 0xFF) == 0x8B;
  }

  static String sha256Hex(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }
}
