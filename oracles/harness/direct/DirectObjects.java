package worldline.direct;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The fields of the game's objects, in the order both twins declare them; copies, and a digest without names. */
final class DirectObjects {
  private final Object unsafe;
  private final Map<Class<?>, Field[]> fields = new HashMap<>();

  DirectObjects() {
    try {
      Field field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
      field.setAccessible(true);
      unsafe = field.get(null);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot allocate", error);
    }
  }

  /** Neither the game's nor made of it: Java's own, a library's or the harness's. */
  static boolean foreign(Class<?> type) {
    String name = type.getName(), simple = name.substring(name.lastIndexOf('.') + 1);
    return type.getClassLoader() == null || name.indexOf('.') >= 0 && !name.startsWith("net.minecraft.")
        || Thread.class.isAssignableFrom(type)
        || simple.matches("(Clientstep|Lockstep|Official|Mapped|HexDigest|ServerLockstep).*") && !client(type);
  }

  /** The driver's own client is the game's: all else of the running client hangs from it. */
  private static boolean client(Class<?> type) {
    return type.getSuperclass() != null && type.getSuperclass().getName().equals("net.minecraft.client.Minecraft");
  }

  /** The instance fields in declared order, the outer object of an inner class last. */
  Field[] fields(Class<?> type) {
    Field[] known = fields.get(type);
    if (known != null)
      return known;
    List<Field> found = new ArrayList<>();
    for (Class<?> up = type; up != null && up != Object.class; up = up.getSuperclass())
      for (int synthetic = 0; synthetic < 2; synthetic++)
        for (Field field : up.getDeclaredFields())
          if (!Modifier.isStatic(field.getModifiers()) && field.isSynthetic() == (synthetic == 1)) {
            field.setAccessible(true);
            found.add(field);
          }
    known = found.toArray(new Field[0]);
    fields.put(type, known);
    return known;
  }

  Object allocate(Class<?> type) {
    try {
      return unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, type);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot allocate " + type.getName(), error);
    }
  }

  /** A new class beside the given one, from the bytes of its class file. */
  Class<?> define(String name, byte[] bytes, Class<?> beside) {
    try {
      return (Class<?>) unsafe.getClass().getMethod("defineClass", String.class, byte[].class, int.class, int.class,
          ClassLoader.class, java.security.ProtectionDomain.class).invoke(unsafe, name, bytes, 0, bytes.length,
          beside.getClassLoader(), beside.getProtectionDomain());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot define " + name, error);
    }
  }

  /** A copy whose arrays and lists are its own, so that a call leaves the running game as it was. */
  Object copy(Object one) {
    Object copy = allocate(one.getClass());
    for (Field field : fields(one.getClass()))
      put(copy, field, own(read(one, field)));
    return copy;
  }

  private static Object own(Object value) {
    if (value != null && value.getClass() == ArrayList.class)
      return new ArrayList<Object>((List<?>) value);
    if (value == null || !value.getClass().isArray())
      return value;
    int length = Array.getLength(value);
    Object copy = Array.newInstance(value.getClass().getComponentType(), length);
    System.arraycopy(value, 0, copy, 0, length);
    return copy;
  }

  static Object read(Object one, Field field) {
    try {
      return field.get(one);
    } catch (IllegalAccessException error) {
      throw new IllegalStateException(error);
    }
  }

  static void put(Object one, Field field, Object value) {
    try {
      field.set(one, value);
    } catch (IllegalAccessException error) {
      throw new IllegalStateException(error);
    }
  }

  /** Sets a field, a constant of a class too. */
  void set(Object one, Field field, Object value) {
    if (one != null || !Modifier.isFinal(field.getModifiers())) {
      put(one, field, value);
      return;
    }
    try {
      Class<?> kind = unsafe.getClass();
      Object base = kind.getMethod("staticFieldBase", Field.class).invoke(unsafe, field);
      Object offset = kind.getMethod("staticFieldOffset", Field.class).invoke(unsafe, field);
      Class<?> type = field.getType().isPrimitive() ? field.getType() : Object.class;
      String name = "put" + Character.toUpperCase(type.getSimpleName().charAt(0)) + type.getSimpleName().substring(1);
      kind.getMethod(name, Object.class, long.class, type).invoke(unsafe, base, offset, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot set " + field, error);
    }
  }

  /**
   * Makes the arrays say that they have 2^30 entries, which no heap of a test holds, and returns the lengths
   * they had. The heap is swept first, so that no sweep meets them before {@link #shrink}.
   */
  int[] stretch(List<Object> arrays) {
    int[] before = new int[arrays.size()];
    if (before.length > 0)
      System.gc();
    for (int i = 0; i < before.length; i++) {
      before[i] = Array.getLength(arrays.get(i));
      length(arrays.get(i), 1 << 30);
    }
    return before;
  }

  void shrink(List<Object> arrays, int[] lengths) {
    for (int i = 0; i < lengths.length; i++)
      length(arrays.get(i), lengths[i]);
  }

  private void length(Object array, int length) {
    try {
      Class<?> kind = unsafe.getClass();
      long offset = 12; // the length follows an eight byte mark and a four byte class pointer
      Object now = kind.getMethod("getInt", Object.class, long.class).invoke(unsafe, array, offset);
      if (!now.equals(Array.getLength(array)))
        throw new IllegalStateException("the length of an array is elsewhere");
      kind.getMethod("putInt", Object.class, long.class, int.class).invoke(unsafe, array, offset, length);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot set a length", error);
    }
  }

  /** The value without any name of the game: numbers, texts, and those one step inside an object. */
  String text(Object one) {
    if (one == null || one instanceof Number || one instanceof Boolean || one instanceof Character)
      return String.valueOf(one).replace(' ', '_');
    if (one instanceof String)
      return "t" + one.hashCode();
    if (one.getClass().isArray())
      return "a" + Integer.toHexString(content(one));
    if (one instanceof List)
      return "l" + ((List<?>) one).size();
    if (foreign(one.getClass()))
      return "x";
    int sum = 7;
    for (Field field : fields(one.getClass())) {
      Object inside = read(one, field);
      boolean plain = inside == null || field.getType().isPrimitive() || inside instanceof String;
      if (inside instanceof Long && Math.abs((Long) inside - System.currentTimeMillis()) < 86400000L)
        inside = "clock";
      sum = sum * 31 + (plain ? String.valueOf(inside).hashCode()
          : inside.getClass().isArray() ? content(inside) : 1);
    }
    return "o" + Integer.toHexString(sum);
  }

  private static int content(Object array) {
    int sum = Array.getLength(array);
    boolean plain = array.getClass().getComponentType().isPrimitive();
    for (int i = 0; i < Array.getLength(array) && i < 4096; i++) {
      Object one = Array.get(array, i);
      sum = sum * 31 + (one == null ? 0 : plain ? one.hashCode() : one instanceof String ? one.hashCode() : 1);
    }
    return sum;
  }
}
