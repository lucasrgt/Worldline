import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * First-party NBT codec for the fault ops: reads a named root tag into a tree, edits it by path and
 * writes it back in the file's own entry order. It never touches the game's NBT classes, so both
 * twins edit the same saved bytes the same way. A path is {@code /}-separated: a compound key, a
 * list index {@code #N}, or {@code KEY=VALUE} for the first compound of a list whose tag KEY prints
 * as VALUE ({@code Level/Entities/id=Snowball/inGround}).
 */
final class LockstepNbtTree {
  /** One tag: its type and its scalar value (Byte .. Double, byte[], String) or its children. */
  static final class Tag {
    final int type;
    final Object value;
    final Map<String, Tag> entries;
    final List<Tag> elements;
    int listType;

    Tag(int type, Object value) {
      this.type = type;
      this.value = value;
      entries = type == 10 ? new LinkedHashMap<String, Tag>() : null;
      elements = type == 9 ? new ArrayList<Tag>() : null;
    }
  }

  final String name;
  final Tag root;

  private LockstepNbtTree(String name, Tag root) {
    this.name = name;
    this.root = root;
  }

  static LockstepNbtTree read(DataInput in) throws IOException {
    int type = in.readByte();
    LockstepScript.require(type == 10, "an NBT file starts with a compound");
    String name = in.readUTF();
    return new LockstepNbtTree(name, payload(type, in));
  }

  void write(DataOutput out) throws IOException {
    out.writeByte(10);
    out.writeUTF(name);
    payload(root, out);
  }

  /**
   * Sets the tag at {@code path} to a new tag of {@code type} ({@code byte}, {@code short},
   * {@code int}, {@code long}, {@code float}, {@code double}, {@code string}, an empty
   * {@code compound}, an empty {@code list} of compounds), or removes it with {@code del}. A last
   * step {@code #N} with N the list's size appends. Returns false when a step does not exist.
   */
  boolean edit(String path, String type, String value) {
    String[] steps = path.split("/");
    Tag parent = root;
    for (int index = 0; index < steps.length - 1 && parent != null; index++)
      parent = step(parent, steps[index]);
    if (parent == null)
      return false;
    String last = steps[steps.length - 1];
    Tag replacement = type.equals("del") ? null : scalar(type, value);
    if (parent.type == 10) {
      Map<String, Tag> entries = parent.entries;
      if (replacement == null)
        return entries.remove(last) != null;
      entries.put(last, replacement);
      return true;
    }
    if (parent.type != 9)
      return false;
    List<Tag> elements = parent.elements;
    if (replacement != null && last.equals("#" + elements.size())) {
      if (elements.isEmpty())
        parent.listType = replacement.type;
      if (replacement.type != parent.listType)
        return false;
      elements.add(replacement);
      return true;
    }
    int at = index(parent, last);
    if (at < 0)
      return false;
    if (replacement == null)
      elements.remove(at);
    else if (replacement.type == parent.listType)
      elements.set(at, replacement);
    else
      return false;
    return true;
  }

  private static Tag step(Tag tag, String step) {
    if (tag.type == 10)
      return tag.entries.get(step);
    if (tag.type != 9)
      return null;
    int at = index(tag, step);
    return at < 0 ? null : tag.elements.get(at);
  }

  /** The list position a step names: {@code #N}, or the first compound whose KEY prints VALUE. */
  private static int index(Tag list, String step) {
    List<Tag> elements = list.elements;
    if (step.startsWith("#")) {
      int at = Integer.parseInt(step.substring(1));
      return at >= 0 && at < elements.size() ? at : -1;
    }
    int equals = step.indexOf('=');
    LockstepScript.require(equals > 0, "a list step is #N or KEY=VALUE: " + step);
    String key = step.substring(0, equals), wanted = step.substring(equals + 1);
    for (int at = 0; at < elements.size(); at++) {
      Tag element = elements.get(at);
      if (element.type != 10)
        continue;
      Tag field = element.entries.get(key);
      if (field != null && field.type != 9 && field.type != 10 && field.type != 7
          && String.valueOf(field.value).equals(wanted))
        return at;
    }
    return -1;
  }

  private static Tag scalar(String type, String value) {
    switch (type) {
      case "byte":
        return new Tag(1, Byte.valueOf(Byte.parseByte(value)));
      case "short":
        return new Tag(2, Short.valueOf(Short.parseShort(value)));
      case "int":
        return new Tag(3, Integer.valueOf(Integer.parseInt(value)));
      case "long":
        return new Tag(4, Long.valueOf(Long.parseLong(value)));
      case "float":
        return new Tag(5, Float.valueOf(Float.parseFloat(value)));
      case "double":
        return new Tag(6, Double.valueOf(Double.parseDouble(value)));
      case "string":
        return new Tag(8, value);
      case "compound":
        return new Tag(10, null);
      case "list": {
        Tag list = new Tag(9, null);
        list.listType = 10;
        return list;
      }
      default:
        throw new IllegalArgumentException(
            "nbt type is byte, short, int, long, float, double, string, compound, list or del");
    }
  }

  private static Tag payload(int type, DataInput in) throws IOException {
    switch (type) {
      case 1:
        return new Tag(1, Byte.valueOf(in.readByte()));
      case 2:
        return new Tag(2, Short.valueOf(in.readShort()));
      case 3:
        return new Tag(3, Integer.valueOf(in.readInt()));
      case 4:
        return new Tag(4, Long.valueOf(in.readLong()));
      case 5:
        return new Tag(5, Float.valueOf(in.readFloat()));
      case 6:
        return new Tag(6, Double.valueOf(in.readDouble()));
      case 7: {
        byte[] bytes = new byte[in.readInt()];
        in.readFully(bytes);
        return new Tag(7, bytes);
      }
      case 8:
        return new Tag(8, in.readUTF());
      case 9: {
        int elementType = in.readByte(), size = in.readInt();
        Tag list = new Tag(9, null);
        list.listType = elementType;
        for (int index = 0; index < size; index++)
          list.elements.add(payload(elementType, in));
        return list;
      }
      case 10: {
        Tag compound = new Tag(10, null);
        for (int next = in.readByte(); next != 0; next = in.readByte()) {
          String key = in.readUTF();
          compound.entries.put(key, payload(next, in));
        }
        return compound;
      }
      default:
        throw new IOException("unknown NBT tag type " + type);
    }
  }

  private static void payload(Tag tag, DataOutput out) throws IOException {
    switch (tag.type) {
      case 1:
        out.writeByte((Byte) tag.value);
        break;
      case 2:
        out.writeShort((Short) tag.value);
        break;
      case 3:
        out.writeInt((Integer) tag.value);
        break;
      case 4:
        out.writeLong((Long) tag.value);
        break;
      case 5:
        out.writeFloat((Float) tag.value);
        break;
      case 6:
        out.writeDouble((Double) tag.value);
        break;
      case 7:
        out.writeInt(((byte[]) tag.value).length);
        out.write((byte[]) tag.value);
        break;
      case 8:
        out.writeUTF((String) tag.value);
        break;
      case 9:
        out.writeByte(tag.listType);
        out.writeInt(tag.elements.size());
        for (Tag element : tag.elements)
          payload(element, out);
        break;
      default:
        for (Map.Entry<String, Tag> entry : tag.entries.entrySet()) {
          out.writeByte(entry.getValue().type);
          out.writeUTF(entry.getKey());
          payload(entry.getValue(), out);
        }
        out.writeByte(0);
    }
  }
}
