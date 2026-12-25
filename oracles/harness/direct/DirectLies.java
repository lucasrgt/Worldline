package worldline.direct;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Objects that answer what the seed says. For a class of the game it makes a subclass that overrides the
 * methods the called code asks for: during the call each one gives the answers drawn for it, or asks the
 * game's own. So a method meets a collaborator that no play has, and both twins meet the same one: the
 * answers go by the order in which the code makes its calls, not by name.
 */
public final class DirectLies {
  private static Object[][] answers = {};
  private static int[] turns = {};
  private static boolean on;
  private static int made;
  private final DirectObjects objects;
  private final Map<Class<?>, Class<?>> kinds = new HashMap<>();
  private final DirectFocus focus;
  private final List<Method> calls;
  private final int base;
  private final String target;

  DirectLies(DirectObjects objects, DirectFocus focus, Executable target) {
    this.objects = objects;
    this.focus = focus;
    this.calls = focus.calls;
    this.base = 0;
    this.target = target.getName() + DirectCalls.signature(target);
  }

  /** One object whose methods give these answers in turn, for {@link DirectCraft}. */
  DirectLies(DirectObjects objects, List<Method> calls, List<Object[]> given) {
    this.objects = objects;
    this.focus = null;
    this.calls = calls;
    this.base = answers.length;
    this.target = "";
    answers = java.util.Arrays.copyOf(answers, base + given.size());
    for (int i = 0; i < given.size(); i++)
      answers[base + i] = given.get(i);
    turns = java.util.Arrays.copyOf(turns, answers.length);
  }

  static void forget() {
    answers = new Object[0][];
    turns = new int[0];
  }

  /** Whether the call of this number has an answer of its own; asked by the made classes. */
  public static boolean tells(int call) {
    return on && call < answers.length && answers[call] != null;
  }

  public static Object answer(int call) {
    Object one = answers[call][turns[call]++ % answers[call].length];
    if (!(one instanceof Supplier))
      return one;
    try {
      return ((Supplier<?>) one).get();
    } finally {
      on = true;
    }
  }

  public static int whole(int call) {
    Object one = answer(call);
    return one instanceof Boolean ? (Boolean) one ? 1 : 0 : one instanceof Character ? (Character) one
        : ((Number) one).intValue();
  }

  public static long wide(int call) {
    return ((Number) answer(call)).longValue();
  }

  public static float real(int call) {
    return ((Number) answer(call)).floatValue();
  }

  public static double fine(int call) {
    return ((Number) answer(call)).doubleValue();
  }

  /** Draws the answers of the next call; one method in two keeps the game's own. */
  void draw(DirectValues values, Random random) {
    List<Method> calls = focus.calls;
    Object[][] all = new Object[calls.size()][];
    for (int i = 0; i < all.length; i++) {
      if (random.nextInt(2) == 0)
        continue;
      Class<?> type = calls.get(i).getReturnType();
      all[i] = new Object[1 + random.nextInt(3)];
      for (int k = 0; k < all[i].length && type != void.class; k++)
        all[i][k] = values.argument(type, null, random);
    }
    answers = all;
    turns = new int[all.length];
  }

  static void start(boolean lying) {
    on = lying;
  }

  /** The same object as one that answers, or the object itself when its class cannot be extended. */
  Object of(Object one) {
    if (one == null || one.getClass().isArray() || one instanceof Enum || DirectObjects.foreign(one.getClass()))
      return one;
    Class<?> type = one.getClass(), kind = known(type);
    if (kind == null)
      return one;
    Object copy = objects.allocate(kind);
    for (java.lang.reflect.Field field : objects.fields(type))
      DirectObjects.put(copy, field, DirectObjects.read(one, field));
    return copy;
  }

  /** An empty object of a class or an interface that has no body of its own. */
  Object stand(Class<?> type) {
    Class<?> kind = known(type);
    return kind == null ? null : objects.allocate(kind);
  }

  private Class<?> known(Class<?> type) {
    if (!kinds.containsKey(type))
      kinds.put(type, kind(type));
    return kinds.get(type);
  }

  private Class<?> kind(Class<?> type) {
    if (Modifier.isFinal(type.getModifiers()) || kinds.containsValue(type))
      return null;
    Map<String, Integer> some = new LinkedHashMap<>();
    Set<String> fixed = new HashSet<>();
    fixed.add(target);
    for (Class<?> up = type; up != null && up != Object.class; up = up.getSuperclass())
      for (Method method : type.isInterface() ? type.getMethods() : up.getDeclaredMethods()) {
        String name = method.getName() + DirectCalls.signature(method);
        int flags = method.getModifiers(), call = call(type, name);
        if (Modifier.isFinal(flags) || Modifier.isStatic(flags) || Modifier.isPrivate(flags))
          fixed.add(name);
        else if (call >= 0 && !fixed.contains(name) && !some.containsKey(name))
          some.put(name, call | (flags & (Modifier.PUBLIC | Modifier.PROTECTED | Modifier.ABSTRACT)) << 16);
        else
          fixed.add(name);
      }
    if (some.isEmpty() && !Modifier.isAbstract(type.getModifiers()))
      return null;
    try {
      boolean java = type.getClassLoader() == null;
      String name = (java ? "worldline.direct." + type.getSimpleName() : type.getName()) + "$Lie" + made++;
      return objects.define(name, write(name.replace('.', '/'), type, some), java ? DirectLies.class : type);
    } catch (IOException error) {
      throw new IllegalStateException("cannot write a class", error);
    }
  }

  private int call(Class<?> type, String name) {
    for (int i = 0; i < calls.size(); i++) {
      Method asked = calls.get(i);
      if (name.equals(asked.getName() + DirectCalls.signature(asked))
          && asked.getDeclaringClass().isAssignableFrom(type))
        return base + i;
    }
    return -1;
  }

  /** A class file of version 49, which needs no frames. */
  private static byte[] write(String name, Class<?> type, Map<String, Integer> some) throws IOException {
    String above = type.isInterface() ? "java/lang/Object" : type.getName().replace('.', '/');
    Pool pool = new Pool();
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(body);
    out.writeShort(0x1021);
    out.writeShort(pool.type(name));
    out.writeShort(pool.type(above));
    out.writeShort(type.isInterface() ? 1 : 0);
    if (type.isInterface())
      out.writeShort(pool.type(type.getName().replace('.', '/')));
    out.writeShort(0);
    out.writeShort(some.size());
    for (Map.Entry<String, Integer> one : some.entrySet()) {
      String full = one.getKey(), signature = full.substring(full.indexOf('('));
      out.writeShort(one.getValue() >> 16 & ~Modifier.ABSTRACT);
      out.writeShort(pool.text(full.substring(0, full.indexOf('('))));
      out.writeShort(pool.text(signature));
      out.writeShort(1);
      out.writeShort(pool.text("Code"));
      byte[] code = code(pool, (one.getValue() >> 16 & Modifier.ABSTRACT) != 0 ? null : above, full, signature,
          one.getValue() & 0xFFFF);
      out.writeInt(12 + code.length);
      out.writeShort(260);
      out.writeShort(260);
      out.writeInt(code.length);
      out.write(code);
      out.writeInt(0);
    }
    out.writeShort(0);
    ByteArrayOutputStream file = new ByteArrayOutputStream();
    DataOutputStream all = new DataOutputStream(file);
    all.writeInt(0xCAFEBABE);
    all.writeInt(49);
    all.writeShort(pool.size);
    all.write(pool.bytes.toByteArray());
    all.write(body.toByteArray());
    return file.toByteArray();
  }

  /** {@code if (tells(call)) return answer(call); return super.method(arguments);}, or 0 when there is none. */
  private static byte[] code(Pool pool, String above, String full, String signature, int call) throws IOException {
    String result = signature.substring(signature.indexOf(')') + 1), me = "worldline/direct/DirectLies";
    char kind = result.charAt(0);
    ByteArrayOutputStream told = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(told);
    if (kind != 'V') {
      String way = kind == 'J' ? "wide(I)J" : kind == 'F' ? "real(I)F" : kind == 'D' ? "fine(I)D"
          : kind == 'L' || kind == '[' ? "answer(I)Ljava/lang/Object;" : "whole(I)I";
      out.writeByte(17);
      out.writeShort(call);
      out.writeByte(184);
      out.writeShort(pool.method(me, way));
      if (kind == 'L' || kind == '[') {
        out.writeByte(192);
        out.writeShort(pool.type(kind == 'L' ? result.substring(1, result.length() - 1) : result));
      }
    }
    if (kind == 'V') {
      out.writeByte(17);
      out.writeShort(call);
      out.writeByte(184);
      out.writeShort(pool.method(me, "answer(I)Ljava/lang/Object;"));
      out.writeByte(87);
    }
    int back = kind == 'V' ? 177 : kind == 'J' ? 173 : kind == 'F' ? 174 : kind == 'D' ? 175
        : kind == 'L' || kind == '[' ? 176 : 172;
    out.writeByte(back);
    ByteArrayOutputStream code = new ByteArrayOutputStream();
    out = new DataOutputStream(code);
    out.writeByte(17);
    out.writeShort(call);
    out.writeByte(184);
    out.writeShort(pool.method(me, "tells(I)Z"));
    out.writeByte(153);
    out.writeShort(3 + told.size());
    out.write(told.toByteArray());
    if (above == null) {
      if (kind != 'V')
        out.writeByte(kind == 'J' ? 9 : kind == 'F' ? 11 : kind == 'D' ? 14 : kind == 'L' || kind == '[' ? 1 : 3);
      out.writeByte(back);
      return code.toByteArray();
    }
    out.writeByte(42);
    int slot = 1;
    for (int at = 1; signature.charAt(at) != ')'; at++) {
      char one = signature.charAt(at);
      out.writeByte(one == 'J' ? 22 : one == 'F' ? 23 : one == 'D' ? 24 : one == 'L' || one == '[' ? 25 : 21);
      out.writeByte(slot);
      slot += one == 'J' || one == 'D' ? 2 : 1;
      while (signature.charAt(at) == '[')
        at++;
      if (signature.charAt(at) == 'L')
        at = signature.indexOf(';', at);
    }
    out.writeByte(183);
    out.writeShort(pool.method(above, full));
    out.writeByte(back);
    return code.toByteArray();
  }

  /** The constants of a class file. */
  private static final class Pool {
    final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final DataOutputStream out = new DataOutputStream(bytes);
    private final Map<String, Integer> known = new HashMap<>();
    int size = 1;

    int text(String text) throws IOException {
      Integer at = known.get(text);
      if (at != null)
        return at;
      out.writeByte(1);
      out.writeUTF(text);
      known.put(text, size);
      return size++;
    }

    int type(String name) throws IOException {
      int text = text(name);
      out.writeByte(7);
      out.writeShort(text);
      return size++;
    }

    int method(String owner, String full) throws IOException {
      int type = type(owner), name = text(full.substring(0, full.indexOf('('))),
          signature = text(full.substring(full.indexOf('(')));
      out.writeByte(12);
      out.writeShort(name);
      out.writeShort(signature);
      int both = size++;
      out.writeByte(10);
      out.writeShort(type);
      out.writeShort(both);
      return size++;
    }
  }
}
