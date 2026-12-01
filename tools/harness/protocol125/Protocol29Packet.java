import java.util.Collections;
import java.util.List;

/** Decoded Protocol 29 wire packet with structured accessors for deterministic scenario checks. */
final class Protocol29Packet {
  final int id;
  final String name;
  final int[] ints;
  final double[] doubles;
  final float[] floats;
  final String[] strings;
  final boolean flag;
  final byte[] bytes;
  final List<ItemSlot> items;

  Protocol29Packet(int id, String name, int[] ints, double[] doubles, float[] floats,
      String[] strings, boolean flag, byte[] bytes, List<ItemSlot> items) {
    this.id = id;
    this.name = name;
    this.ints = ints;
    this.doubles = doubles;
    this.floats = floats;
    this.strings = strings;
    this.flag = flag;
    this.bytes = bytes;
    this.items = items == null ? Collections.<ItemSlot>emptyList() : items;
  }

  static Protocol29Packet simple(int id, String name) {
    return new Protocol29Packet(id, name, new int[0], new double[0], new float[0],
        new String[0], false, new byte[0], null);
  }

  static Protocol29Packet ofInts(int id, String name, int... ints) {
    return new Protocol29Packet(id, name, ints, new double[0], new float[0],
        new String[0], false, new byte[0], null);
  }

  static Protocol29Packet ofStr(int id, String name, String... strings) {
    return new Protocol29Packet(id, name, new int[0], new double[0], new float[0],
        strings, false, new byte[0], null);
  }

  int intAt(int index) {
    return ints[index];
  }

  double doubleAt(int index) {
    return doubles[index];
  }

  String strAt(int index) {
    return strings[index];
  }

  String hexId() {
    return String.format("0x%02X", Integer.valueOf(id & 0xFF));
  }

  /** Protocol 29 ItemStack wire representation (with optional decompressed NBT digest). */
  static final class ItemSlot {
    final int itemId;
    final int count;
    final int damage;
    final int nbtRawLen;
    final String nbtRawSha;
    final byte[] nbtGzip;

    ItemSlot(int itemId, int count, int damage, int nbtRawLen, String nbtRawSha, byte[] nbtGzip) {
      this.itemId = itemId;
      this.count = count;
      this.damage = damage;
      this.nbtRawLen = nbtRawLen;
      this.nbtRawSha = nbtRawSha;
      this.nbtGzip = nbtGzip;
    }

    static ItemSlot empty() {
      return new ItemSlot(-1, 0, 0, -1, "", null);
    }

    boolean isEmpty() {
      return itemId < 0;
    }

    String describe() {
      if (isEmpty()) {
        return "empty";
      }
      String base = itemId + ":" + count + ":" + damage;
      if (nbtRawLen < 0) {
        return base;
      }
      return base + ":nbt(" + nbtRawLen + "," + nbtRawSha.substring(0, 12) + ")";
    }
  }
}
