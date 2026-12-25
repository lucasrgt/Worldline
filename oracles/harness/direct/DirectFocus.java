package worldline.direct;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What a method looks at: the fields that it and the methods of its own class that it calls read or write,
 * and the numbers and texts in their code. {@link DirectValues} changes these first. Both twins find the
 * same ones, because the mapped source compiles to the same reads.
 */
final class DirectFocus {
  /** Bytes after each opcode, from {@code nop} to {@code jsr_w}; the two switches and {@code wide} apart. */
  private static final String LENGTHS = "0000000000000000121221111100000000000000000000000000001111100000000000"
      + "000000000000000000000000000000000000000000000000000000000000002000000000000000000002222222"
      + "222222222100000000222222244212002200032244";
  final Set<Field> fields = new HashSet<>();
  final List<Double> numbers = new ArrayList<>();
  final List<String> texts = new ArrayList<>();
  /** The types that the code casts to or asks for, in its order. */
  final Set<Class<?>> types = new LinkedHashSet<>();
  /** The methods of the game that the code calls on an object, in its order. */
  final List<Method> calls = new ArrayList<>();
  private final TreeSet<Double> found = new TreeSet<>();
  /** The numbers of the class's own fixed fields: one twin reads the field where the other has the number. */
  private final TreeSet<Double> fixed = new TreeSet<>();
  private final TreeSet<String> words = new TreeSet<>();
  private final Map<String, byte[]> code = new LinkedHashMap<>();
  private Object[] pool;
  private int[][] pairs;
  private final String self;
  private final ClassLoader loader;

  DirectFocus(Executable target) {
    this(target.getDeclaringClass());
    look((target instanceof Constructor ? "<init>" : target.getName()) + DirectCalls.signature(target), 2,
        new TreeSet<>());
    found.removeAll(fixed);
    numbers.addAll(found);
    texts.addAll(words);
  }

  private DirectFocus(Class<?> owner) {
    loader = owner.getClassLoader();
    self = owner.getName().replace('.', '/');
    try (InputStream file = loader.getResourceAsStream(self + ".class")) {
      if (file == null)
        throw new IllegalStateException("no class file of " + self);
      read(new DataInputStream(file));
    } catch (IOException error) {
      throw new IllegalStateException("cannot read " + self, error);
    }
  }

  /** The constructors in the order of the class file; the order Java gives them in changes from run to run. */
  static List<Constructor<?>> constructors(Class<?> type) {
    List<Constructor<?>> all = new ArrayList<>();
    for (String name : new DirectFocus(type).code.keySet())
      for (Constructor<?> one : type.getDeclaredConstructors())
        if (name.equals("<init>" + DirectCalls.signature(one)))
          all.add(one);
    return all;
  }

  private void read(DataInputStream in) throws IOException {
    in.readLong();
    int size = in.readUnsignedShort();
    pool = new Object[size];
    pairs = new int[size][];
    for (int i = 1; i < size; i++) {
      int tag = in.readUnsignedByte();
      if (tag == 1)
        pool[i] = in.readUTF();
      else if (tag == 3)
        pool[i] = (double) in.readInt();
      else if (tag == 4)
        pool[i] = (double) in.readFloat();
      else if (tag == 5 || tag == 6)
        pool[i++] = tag == 5 ? (double) in.readLong() : in.readDouble();
      else if (tag == 7 || tag == 8 || tag == 16)
        pairs[i] = new int[] {tag, in.readUnsignedShort()};
      else if (tag == 15)
        in.skipBytes(3);
      else
        pairs[i] = new int[] {tag, in.readUnsignedShort(), in.readUnsignedShort()};
    }
    in.skipBytes(6);
    in.skipBytes(2 * in.readUnsignedShort());
    for (int kind = 0; kind < 2; kind++)
      for (int left = in.readUnsignedShort(); left > 0; left--) {
        boolean own = (in.readUnsignedShort() & 8) == 0;
        String name = (String) pool[in.readUnsignedShort()] + pool[in.readUnsignedShort()];
        for (int each = in.readUnsignedShort(); each > 0; each--) {
          String what = (String) pool[in.readUnsignedShort()];
          boolean body = "Code".equals(what);
          byte[] bytes = new byte[in.readInt()];
          in.readFully(bytes);
          if (body)
            code.put(name, bytes);
          else if (own && what.equals("ConstantValue") && pool[int2(bytes, 0)] instanceof Double)
            fixed.add((Double) pool[int2(bytes, 0)]);
        }
      }
  }

  private String owner(int index) {
    return (String) pool[pairs[pairs[index][1]][1]];
  }

  private String name(int index) {
    int[] both = pairs[pairs[index][2]];
    return (String) pool[both[1]] + pool[both[2]];
  }

  /** The game's own instance field behind a reference; two fields of a class may share a name, not a type too. */
  private void field(int index) {
    String name = name(index);
    try {
      Class<?> up = Class.forName(owner(index).replace('/', '.'), false, loader);
      for (; up != null; up = up.getSuperclass())
        for (Field field : up.getDeclaredFields())
          if (name.equals(field.getName() + DirectCalls.descriptor(field.getType()))) {
            if (!field.getType().isPrimitive() || (field.getModifiers() & 24) != 16)
              fields.add(field); // a fixed number may be in the code of the other twin
            return;
          }
    } catch (ClassNotFoundException absent) {
      // a library that this side does not have
    }
  }

  private void call(int index) {
    String name = name(index);
    try {
      Class<?> type = Class.forName(owner(index).replace('/', '.'), false, loader);
      if (type.isArray() || DirectObjects.foreign(type))
        return;
      Method found = method(type, name);
      if (found != null && !calls.contains(found))
        calls.add(found);
    } catch (ClassNotFoundException absent) {
      // a library that this side does not have
    }
  }

  private static Method method(Class<?> type, String name) {
    for (Class<?> up = type; up != null; up = up.getSuperclass()) {
      for (Method one : up.getDeclaredMethods())
        if (name.equals(one.getName() + DirectCalls.signature(one)))
          return one;
      for (Class<?> side : up.getInterfaces()) {
        Method found = method(side, name);
        if (found != null)
          return found;
      }
    }
    return null;
  }

  private void look(String method, int depth, TreeSet<String> seen) {
    byte[] body = code.get(method);
    if (body == null || !seen.add(method))
      return;
    int end = 8 + int4(body, 4);
    for (int at = 8, before = 0; at < end;) {
      int op = body[at] & 255;
      if (op == 16)
        found.add((double) body[at + 1]);
      else if (op == 17)
        found.add((double) (short) int2(body, at + 1));
      else if (op == 18)
        constant(body[at + 1] & 255, method);
      else if (op == 19 || op == 20)
        constant(int2(body, at + 1), method);
      else if (op == 193 || op == 192 && before != 1) // a null that is cast is only in the mapped source
        type((String) pool[pairs[int2(body, at + 1)][1]]);
      else if (op >= 178 && op <= 181)
        field(int2(body, at + 1));
      if (op == 182 || op == 185)
        call(int2(body, at + 1));
      if (op >= 182 && op <= 184 && depth > 0 && owner(int2(body, at + 1)).equals(self))
        look(name(int2(body, at + 1)), depth - 1, seen);
      before = op;
      at += length(body, at, op);
    }
  }

  private void type(String name) {
    try {
      types.add(Class.forName(name.replace('/', '.'), false, loader));
    } catch (ClassNotFoundException absent) {
      // a library that this side does not have
    }
  }

  private void constant(int index, String method) {
    String text = pairs[index] != null && pairs[index][0] == 8 ? (String) pool[pairs[index][1]] : null;
    if (pool[index] instanceof Double)
      found.add((Double) pool[index]);
    else if (text != null && !text.equals(self) && !method.startsWith(text + "(")) // names the harness added
      words.add(text);
  }

  private static int length(byte[] body, int at, int op) {
    if (op == 196)
      return (body[at + 1] & 255) == 132 ? 6 : 4;
    if (op != 170 && op != 171)
      return 1 + LENGTHS.charAt(op) - '0';
    int start = at + 1 + (3 - (at - 8) % 4);
    int count = op == 171 ? 2 * int4(body, start + 4) : int4(body, start + 8) - int4(body, start + 4) + 2;
    return start - at + 8 + 4 * count;
  }

  private static int int2(byte[] body, int at) {
    return (body[at] & 255) << 8 | body[at + 1] & 255;
  }

  private static int int4(byte[] body, int at) {
    return int2(body, at) << 16 | int2(body, at + 2);
  }
}
