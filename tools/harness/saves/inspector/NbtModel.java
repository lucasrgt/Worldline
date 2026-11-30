import java.io.ByteArrayOutputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Beta 1.7.3 NBT value model and canonical encoder. Preserves exact tag IDs, empty TAG_List
 * element type bytes, raw IEEE-754 float/double bits, and wire insertion order.
 */
final class NbtModel {
  static final byte TAG_END = 0;
  static final byte TAG_BYTE = 1;
  static final byte TAG_SHORT = 2;
  static final byte TAG_INT = 3;
  static final byte TAG_LONG = 4;
  static final byte TAG_FLOAT = 5;
  static final byte TAG_DOUBLE = 6;
  static final byte TAG_BYTE_ARRAY = 7;
  static final byte TAG_STRING = 8;
  static final byte TAG_LIST = 9;
  static final byte TAG_COMPOUND = 10;

  private NbtModel() {
  }

  record NamedTag(String name, Tag value) {
    byte[] encode(boolean canonical) throws IOException {
      ByteArrayOutputStream buffer = new ByteArrayOutputStream();
      DataOutputStream out = new DataOutputStream(buffer);
      out.writeByte(value.type());
      out.writeUTF(name);
      value.writePayload(out, canonical);
      out.flush();
      return buffer.toByteArray();
    }
  }

  sealed interface Tag permits ByteTag, ShortTag, IntTag, LongTag, FloatTag, DoubleTag,
      ByteArrayTag, StringTag, ListTag, CompoundTag {
    byte type();

    void writePayload(DataOutput out, boolean canonical) throws IOException;
  }

  record ByteTag(byte value) implements Tag {
    @Override
    public byte type() {
      return TAG_BYTE;
    }

    @Override
    public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeByte(value);
    }
  }

  record ShortTag(short value) implements Tag {
    @Override
    public byte type() {
      return TAG_SHORT;
    }

    @Override
    public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeShort(value);
    }
  }

  record IntTag(int value) implements Tag {
    @Override
    public byte type() {
      return TAG_INT;
    }

    @Override
    public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeInt(value);
    }
  }

  record LongTag(long value) implements Tag {
    @Override
    public byte type() {
      return TAG_LONG;
    }

    @Override
    public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeLong(value);
    }
  }

  record FloatTag(int rawBits) implements Tag {
    @Override
    public byte type() {
      return TAG_FLOAT;
    }

    @Override
    public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeInt(rawBits);
    }
  }

  record DoubleTag(long rawBits) implements Tag {
    @Override
    public byte type() {
      return TAG_DOUBLE;
    }

    @Override
    public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeLong(rawBits);
    }
  }

  record ByteArrayTag(byte[] value) implements Tag {
    @Override
    public byte type() {
      return TAG_BYTE_ARRAY;
    }

    @Override
    public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeInt(value.length);
      out.write(value);
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof ByteArrayTag that && Arrays.equals(value, that.value);
    }

    @Override
    public int hashCode() {
      return Arrays.hashCode(value);
    }
  }

  record StringTag(String value) implements Tag {
    @Override
    public byte type() {
      return TAG_STRING;
    }

    @Override
    public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeUTF(value);
    }
  }

  record ListTag(byte elementType, List<Tag> elements) implements Tag {
    @Override
    public byte type() {
      return TAG_LIST;
    }

    @Override
    public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeByte(elementType);
      out.writeInt(elements.size());
      for (Tag element : elements) {
        element.writePayload(out, canonical);
      }
    }
  }

  record CompoundTag(LinkedHashMap<String, Tag> entries) implements Tag {
    @Override
    public byte type() {
      return TAG_COMPOUND;
    }

    @Override
    public void writePayload(DataOutput out, boolean canonical) throws IOException {
      Map<String, Tag> ordered = canonical ? new TreeMap<>(entries) : entries;
      for (Map.Entry<String, Tag> entry : ordered.entrySet()) {
        out.writeByte(entry.getValue().type());
        out.writeUTF(entry.getKey());
        entry.getValue().writePayload(out, canonical);
      }
      out.writeByte(TAG_END);
    }

    Tag get(String key) {
      return entries.get(key);
    }

    String stringValue(String key) {
      Tag tag = entries.get(key);
      return tag instanceof StringTag s ? s.value() : null;
    }
  }

  static NamedTag parseAndVerify(byte[] uncompressed) throws IOException {
    return NbtCodec.parseAndVerify(uncompressed);
  }

  static NamedTag normalizeLevelDat(NamedTag root) throws IOException {
    return NbtCodec.normalizeLevelDat(root);
  }

  static byte[] gunzip(byte[] gz) throws IOException {
    return NbtCodec.gunzip(gz);
  }

  static byte[] gzip(byte[] raw) throws IOException {
    return NbtCodec.gzip(raw);
  }

  static boolean isGzip(byte[] bytes) {
    return NbtCodec.isGzip(bytes);
  }

  static String sha256Hex(byte[] bytes) {
    return NbtCodec.sha256Hex(bytes);
  }

  static String tagTypeName(byte type) {
    return switch (type) {
      case TAG_END -> "TAG_End";
      case TAG_BYTE -> "TAG_Byte";
      case TAG_SHORT -> "TAG_Short";
      case TAG_INT -> "TAG_Int";
      case TAG_LONG -> "TAG_Long";
      case TAG_FLOAT -> "TAG_Float";
      case TAG_DOUBLE -> "TAG_Double";
      case TAG_BYTE_ARRAY -> "TAG_Byte_Array";
      case TAG_STRING -> "TAG_String";
      case TAG_LIST -> "TAG_List";
      case TAG_COMPOUND -> "TAG_Compound";
      default -> "UNKNOWN(" + type + ")";
    };
  }
}
