import java.io.ByteArrayOutputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * NBT value model and canonical encoder supporting Beta 1.7.3 (tags 0..10) and Minecraft 1.2.5
 * Anvil (tags 0..11 including TAG_Int_Array). Preserves exact tag IDs, empty TAG_List element
 * type bytes, raw IEEE-754 float/double bits, and wire insertion order.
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
  static final byte TAG_INT_ARRAY = 11;

  private NbtModel() {
  }

  static final class NamedTag {
    private final String name;
    private final Tag value;

    NamedTag(String name, Tag value) {
      this.name = name;
      this.value = value;
    }

    String name() { return name; }
    Tag value() { return value; }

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

  interface Tag {
    byte type();
    void writePayload(DataOutput out, boolean canonical) throws IOException;
  }

  static final class ByteTag implements Tag {
    private final byte value;
    ByteTag(byte value) { this.value = value; }
    byte value() { return value; }
    @Override public byte type() { return TAG_BYTE; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeByte(value);
    }
    @Override public boolean equals(Object o) {
      return o instanceof ByteTag && ((ByteTag) o).value == value;
    }
    @Override public int hashCode() { return value; }
  }

  static final class ShortTag implements Tag {
    private final short value;
    ShortTag(short value) { this.value = value; }
    short value() { return value; }
    @Override public byte type() { return TAG_SHORT; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeShort(value);
    }
    @Override public boolean equals(Object o) {
      return o instanceof ShortTag && ((ShortTag) o).value == value;
    }
    @Override public int hashCode() { return value; }
  }

  static final class IntTag implements Tag {
    private final int value;
    IntTag(int value) { this.value = value; }
    int value() { return value; }
    @Override public byte type() { return TAG_INT; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeInt(value);
    }
    @Override public boolean equals(Object o) {
      return o instanceof IntTag && ((IntTag) o).value == value;
    }
    @Override public int hashCode() { return value; }
  }

  static final class LongTag implements Tag {
    private final long value;
    LongTag(long value) { this.value = value; }
    long value() { return value; }
    @Override public byte type() { return TAG_LONG; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeLong(value);
    }
    @Override public boolean equals(Object o) {
      return o instanceof LongTag && ((LongTag) o).value == value;
    }
    @Override public int hashCode() { return Long.hashCode(value); }
  }

  static final class FloatTag implements Tag {
    private final int rawBits;
    FloatTag(int rawBits) { this.rawBits = rawBits; }
    int rawBits() { return rawBits; }
    @Override public byte type() { return TAG_FLOAT; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeInt(rawBits);
    }
    @Override public boolean equals(Object o) {
      return o instanceof FloatTag && ((FloatTag) o).rawBits == rawBits;
    }
    @Override public int hashCode() { return rawBits; }
  }

  static final class DoubleTag implements Tag {
    private final long rawBits;
    DoubleTag(long rawBits) { this.rawBits = rawBits; }
    long rawBits() { return rawBits; }
    @Override public byte type() { return TAG_DOUBLE; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeLong(rawBits);
    }
    @Override public boolean equals(Object o) {
      return o instanceof DoubleTag && ((DoubleTag) o).rawBits == rawBits;
    }
    @Override public int hashCode() { return Long.hashCode(rawBits); }
  }

  static final class ByteArrayTag implements Tag {
    private final byte[] value;
    ByteArrayTag(byte[] value) { this.value = value; }
    byte[] value() { return value; }
    @Override public byte type() { return TAG_BYTE_ARRAY; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeInt(value.length);
      out.write(value);
    }
    @Override public boolean equals(Object other) {
      return other instanceof ByteArrayTag && Arrays.equals(value, ((ByteArrayTag) other).value);
    }
    @Override public int hashCode() { return Arrays.hashCode(value); }
  }

  static final class IntArrayTag implements Tag {
    private final int[] value;
    IntArrayTag(int[] value) { this.value = value; }
    int[] value() { return value; }
    @Override public byte type() { return TAG_INT_ARRAY; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeInt(value.length);
      for (int v : value) {
        out.writeInt(v);
      }
    }
    @Override public boolean equals(Object other) {
      return other instanceof IntArrayTag && Arrays.equals(value, ((IntArrayTag) other).value);
    }
    @Override public int hashCode() { return Arrays.hashCode(value); }
  }

  static final class StringTag implements Tag {
    private final String value;
    StringTag(String value) { this.value = value; }
    String value() { return value; }
    @Override public byte type() { return TAG_STRING; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeUTF(value);
    }
    @Override public boolean equals(Object o) {
      return o instanceof StringTag && Objects.equals(((StringTag) o).value, value);
    }
    @Override public int hashCode() { return Objects.hashCode(value); }
  }

  static final class ListTag implements Tag {
    private final byte elementType;
    private final List<Tag> elements;
    ListTag(byte elementType, List<Tag> elements) {
      this.elementType = elementType;
      this.elements = elements;
    }
    byte elementType() { return elementType; }
    List<Tag> elements() { return elements; }
    @Override public byte type() { return TAG_LIST; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      out.writeByte(elementType);
      out.writeInt(elements.size());
      for (Tag element : elements) {
        element.writePayload(out, canonical);
      }
    }
    @Override public boolean equals(Object o) {
      if (!(o instanceof ListTag)) return false;
      ListTag t = (ListTag) o;
      return elementType == t.elementType && elements.equals(t.elements);
    }
    @Override public int hashCode() { return 31 * elementType + elements.hashCode(); }
  }

  static final class CompoundTag implements Tag {
    private final LinkedHashMap<String, Tag> entries;
    CompoundTag(LinkedHashMap<String, Tag> entries) { this.entries = entries; }
    LinkedHashMap<String, Tag> entries() { return entries; }
    @Override public byte type() { return TAG_COMPOUND; }
    @Override public void writePayload(DataOutput out, boolean canonical) throws IOException {
      Map<String, Tag> ordered = canonical ? new TreeMap<String, Tag>(entries) : entries;
      for (Map.Entry<String, Tag> entry : ordered.entrySet()) {
        out.writeByte(entry.getValue().type());
        out.writeUTF(entry.getKey());
        entry.getValue().writePayload(out, canonical);
      }
      out.writeByte(TAG_END);
    }
    Tag get(String key) { return entries.get(key); }
    String stringValue(String key) {
      Tag tag = entries.get(key);
      return tag instanceof StringTag ? ((StringTag) tag).value() : null;
    }
    @Override public boolean equals(Object o) {
      return o instanceof CompoundTag && entries.equals(((CompoundTag) o).entries);
    }
    @Override public int hashCode() { return entries.hashCode(); }
  }

  static NamedTag parseAndVerify(byte[] uncompressed) throws IOException {
    return NbtCodec.parseAndVerify(uncompressed);
  }
  static NamedTag normalizeLevelDat(NamedTag root) throws IOException {
    return NbtCodec.normalizeLevelDat(root);
  }
  static byte[] gunzip(byte[] gz) throws IOException { return NbtCodec.gunzip(gz); }
  static byte[] gzip(byte[] raw) throws IOException { return NbtCodec.gzip(raw); }
  static boolean isGzip(byte[] bytes) { return NbtCodec.isGzip(bytes); }
  static String sha256Hex(byte[] bytes) { return NbtCodec.sha256Hex(bytes); }

  static String tagTypeName(byte type) {
    switch (type) {
      case TAG_END: return "TAG_End";
      case TAG_BYTE: return "TAG_Byte";
      case TAG_SHORT: return "TAG_Short";
      case TAG_INT: return "TAG_Int";
      case TAG_LONG: return "TAG_Long";
      case TAG_FLOAT: return "TAG_Float";
      case TAG_DOUBLE: return "TAG_Double";
      case TAG_BYTE_ARRAY: return "TAG_Byte_Array";
      case TAG_STRING: return "TAG_String";
      case TAG_LIST: return "TAG_List";
      case TAG_COMPOUND: return "TAG_Compound";
      case TAG_INT_ARRAY: return "TAG_Int_Array";
      default: return "UNKNOWN(" + type + ")";
    }
  }
}
