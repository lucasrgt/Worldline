import java.io.ByteArrayOutputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Canonical NBT encoding for version-3 traces, independent of NBTTagCompound's HashMap order:
 * the tag type byte, then for a compound each entry in String.compareTo order of its key
 * ({@code writeUTF(key)} and the entry's canonical encoding) and a closing 0 byte, for a list its
 * element type byte, its int size and each element's canonical encoding, and for every other tag
 * the payload the game's own NBTBase.writeTagContents writes. The trace shows the first 16 hex
 * digits of its SHA-256.
 */
final class LockstepNbt {
  /** Name-dependent view of the game's NBT classes, implemented by each twin. */
  interface Access {
    int type(Object tag);

    /** Entries of an NBTTagCompound (type 10). */
    Map<?, ?> compound(Object tag);

    /** Elements of an NBTTagList (type 9) and their declared tag type. */
    List<?> list(Object tag);

    int listType(Object tag);

    /** NBTBase.writeTagContents of any other tag. */
    void payload(Object tag, DataOutput out) throws IOException;
  }

  private LockstepNbt() {
  }

  static String hash(Object tag, Access access) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      write(tag, access, out);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
    return HexDigest.hex(HexDigest.sha256().digest(bytes.toByteArray())).substring(0, 16);
  }

  private static void write(Object tag, Access access, DataOutputStream out) throws IOException {
    int type = access.type(tag);
    out.writeByte(type);
    if (type == 10) {
      TreeMap<String, Object> sorted = new TreeMap<>();
      access.compound(tag).forEach((key, value) -> sorted.put((String) key, value));
      for (Map.Entry<String, Object> entry : sorted.entrySet()) {
        out.writeUTF(entry.getKey());
        write(entry.getValue(), access, out);
      }
      out.writeByte(0);
    } else if (type == 9) {
      List<?> elements = access.list(tag);
      out.writeByte(access.listType(tag));
      out.writeInt(elements.size());
      for (Object element : elements)
        write(element, access, out);
    } else {
      access.payload(tag, out);
    }
  }
}
