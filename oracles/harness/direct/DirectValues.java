package worldline.direct;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.logging.LogRecord;

/** Values for {@link DirectCalls}: objects of the running game, copies of them with other fields, and new ones. */
final class DirectValues {
  private static final int EACH = 24, NODES = 400000;
  final DirectObjects objects = new DirectObjects();
  private final DirectScalars scalars = new DirectScalars(objects);
  private final Map<Class<?>, List<Object>> live = new HashMap<>();
  private final Map<Class<?>, List<Object>> assignable = new HashMap<>();
  private final Map<Class<?>, List<Constructor<?>>> constructors = new HashMap<>();
  private final List<Object> all = new ArrayList<>();
  /** What the called method looks at, or null for changes anywhere. */
  private DirectFocus focus;
  private DirectLies lies;

  DirectValues(Object[] roots) {
    try {
      walk(roots);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot read the game", error);
    }
  }

  void focus(DirectFocus next, DirectLies made) {
    focus = next;
    scalars.focus = next;
    lies = made;
  }

  /** The object, or in place of it one that answers what the seed says. */
  private Object veil(Object one, Random random) {
    return lies == null || random.nextInt(4) == 0 ? one : lies.of(one);
  }

  /** Every object the roots lead to through fields, arrays and lists, up to some of each class. */
  private void walk(Object[] roots) throws ReflectiveOperationException {
    IdentityHashMap<Object, Object> seen = new IdentityHashMap<>();
    ArrayDeque<Object> next = new ArrayDeque<>(Arrays.asList(roots));
    IdentityHashMap<Class<?>, Object> statics = new IdentityHashMap<>();
    while (!next.isEmpty() && seen.size() < NODES) {
      Object at = next.remove();
      if (seen.put(at, at) != null)
        continue;
      Class<?> type = at.getClass();
      if (at instanceof Object[]) {
        for (Object one : (Object[]) at)
          add(next, one);
      } else if (at instanceof ArrayList || at instanceof java.util.LinkedList) {
        for (Object one : (List<?>) at)
          add(next, one);
      } else if (!type.isArray() && !DirectObjects.foreign(type)) {
        List<Object> same = live.computeIfAbsent(type, key -> new ArrayList<>());
        if (same.size() >= EACH)
          continue;
        same.add(at);
        all.add(at);
        for (Field field : objects.fields(type))
          if (!field.getType().isPrimitive())
            add(next, field.get(at));
        for (Class<?> up = type; up != null && !DirectObjects.foreign(up); up = up.getSuperclass())
          if (statics.put(up, up) == null)
            for (Field field : up.getDeclaredFields())
              if (Modifier.isStatic(field.getModifiers()) && !field.isSynthetic() && !field.getType().isPrimitive()) {
                field.setAccessible(true);
                add(next, field.get(null));
              }
      }
    }
  }

  private static void add(ArrayDeque<Object> next, Object one) {
    if (one != null)
      next.add(one);
  }

  /** The first object of the running game of this type. */
  Object first(Class<?> type) {
    for (Object one : all)
      if (type.isInstance(one))
        return one;
    throw new IllegalStateException("the game has no " + type.getName());
  }

  private Object known(Class<?> type, Random random) {
    List<Object> some = assignable.get(type);
    if (some == null) {
      some = new ArrayList<>();
      for (Object one : all)
        if (type.isInstance(one))
          some.add(one);
      assignable.put(type, some);
    }
    return some.isEmpty() ? null : some.get(random.nextInt(some.size()));
  }

  private Field pick(Field[] all, Random random) {
    if (focus != null && random.nextInt(8) > 0) {
      List<Field> some = new ArrayList<>();
      for (Field field : all)
        if (focus.fields.contains(field))
          some.add(field);
      if (!some.isEmpty())
        return some.get(random.nextInt(some.size()));
    }
    return all[random.nextInt(all.length)];
  }

  private Object change(Object one, int times, int depth, Random random) {
    Field[] all = objects.fields(one.getClass());
    for (int i = 0; i < times && all.length > 0; i++) {
      Field field = pick(all, random);
      Object before = DirectObjects.read(one, field), value;
      if (before != null && before.getClass().isArray() && Array.getLength(before) > 0 && random.nextInt(4) > 0) {
        for (int turn = random.nextInt(4); turn >= 0; turn--)
          Array.set(before, random.nextInt(Array.getLength(before)),
              value(before.getClass().getComponentType(), one, depth - 1, random));
        continue;
      }
      if (before instanceof List && random.nextInt(3) > 0)
        value = list((List<?>) before, one, depth, random);
      else if (before != null && !field.getType().isPrimitive() && !DirectObjects.foreign(before.getClass())
          && !before.getClass().isArray() && !(before instanceof Enum) && depth > 0 && random.nextInt(2) == 0)
        value = change(objects.copy(before), 1 + random.nextInt(3), depth - 1, random);
      else
        value = value(field.getType(), one, depth - 1, random);
      if (value != null || !field.getType().isPrimitive())
        DirectObjects.put(one, field, value);
    }
    return one;
  }

  /** The list with one entry more, less, twice or empty. */
  private Object list(List<?> before, Object self, int depth, Random random) {
    List<Object> made = new ArrayList<>(before);
    int kind = random.nextInt(5);
    if (kind == 0 || made.isEmpty())
      made.add(random.nextInt(3) == 0 ? null : any(self, depth, random));
    else if (kind == 1)
      made.add(made.get(random.nextInt(made.size())));
    else if (kind == 2)
      made.set(random.nextInt(made.size()), null);
    else if (kind == 3)
      made.remove(random.nextInt(made.size()));
    else
      made.clear();
    return made;
  }

  Object receiver(Class<?> owner, Random random) {
    scalars.forget();
    Object made = make(owner, random);
    scalars.remember(made, 1);
    if (lies == null || made == null)
      return made;
    for (Field field : objects.fields(made.getClass()))
      if (focus.fields.contains(field) && !field.getType().isPrimitive())
        DirectObjects.put(made, field, veil(DirectObjects.read(made, field), random));
    return veil(made, random);
  }

  private Object make(Class<?> owner, Random random) {
    Object known = known(owner, random);
    if (known == null || random.nextInt(4) == 0 && !Modifier.isAbstract(owner.getModifiers()))
      return !Modifier.isAbstract(owner.getModifiers()) ? fresh(owner, 2, random)
          : lies == null ? null : stand(owner, 2, random);
    return change(objects.copy(known), random.nextInt(focus == null ? 4 : 6), 2, random);
  }

  Object argument(Class<?> type, Object self, Random random) {
    return veil(value(type, self, 2, random), random);
  }

  /** Made by one of the class's own constructors, or null when it refuses the arguments. */
  private Object built(Class<?> type, int depth, Random random) {
    List<Constructor<?>> all = constructors.computeIfAbsent(type, DirectFocus::constructors);
    if (all.isEmpty()) { // the official class lost the empty constructor that the mapped one has
      random.nextInt(1);
      return objects.allocate(type);
    }
    Constructor<?> one = all.get(random.nextInt(all.size()));
    Object[] arguments = new Object[one.getParameterCount()];
    for (int i = 0; i < arguments.length; i++)
      arguments[i] = value(one.getParameterTypes()[i], null, depth - 1, random);
    try {
      one.setAccessible(true);
      return one.newInstance(arguments);
    } catch (ReflectiveOperationException refused) {
      return null;
    }
  }

  private Object fresh(Class<?> type, int depth, Random random) {
    if (focus != null && random.nextInt(2) == 0) {
      Object built = built(type, depth, random);
      if (built != null)
        return change(built, random.nextInt(4), depth, random);
    }
    Object made = objects.allocate(type);
    for (Field field : objects.fields(type)) {
      Object value = value(field.getType(), made, depth - 1, random);
      if (value != null)
        DirectObjects.put(made, field, value);
    }
    return made;
  }

  /** An object of a class without a body, or of an interface, that only answers. */
  private Object stand(Class<?> type, int depth, Random random) {
    Object made = lies.stand(type);
    for (Field field : made == null || type.isInterface() ? new Field[0] : objects.fields(type)) {
      Object value = depth <= 0 ? null : value(field.getType(), made, depth - 1, random);
      if (value != null)
        DirectObjects.put(made, field, value);
    }
    return made;
  }

  private Object value(Class<?> type, Object self, int depth, Random random) {
    if (type.isPrimitive())
      return scalars.primitive(type, random);
    if (type == String.class)
      return random.nextInt(8) == 0 ? null : scalars.text(random);
    if (random.nextInt(8) == 0)
      return null;
    if (type.isArray())
      return array(type.getComponentType(), self, depth, random);
    if (type == Object.class || type == Comparable.class)
      return any(self, depth, random);
    if (type.isEnum() && type.getEnumConstants().length == 0)
      return null;
    if (type.isEnum())
      return type.getEnumConstants()[random.nextInt(type.getEnumConstants().length)];
    if (DirectObjects.foreign(type))
      return library(type, self, depth, random);
    if (self != null && type.isInstance(self) && random.nextInt(4) == 0)
      return random.nextInt(3) == 0 ? self : change(objects.copy(self), random.nextInt(3), depth, random);
    Object known = known(type, random);
    if (known != null && (depth <= 0 || random.nextInt(3) == 0))
      return known;
    if (known != null && !(known instanceof Enum) && random.nextInt(3) > 0)
      return change(objects.copy(known), 1 + random.nextInt(3), depth, random);
    if (Modifier.isAbstract(type.getModifiers()) && known == null && lies != null)
      return stand(type, depth, random);
    if (Modifier.isAbstract(type.getModifiers()) || depth <= 0)
      return known;
    return fresh(type, depth, random);
  }

  private Object any(Object self, int depth, Random random) {
    if (focus != null && !focus.types.isEmpty() && random.nextInt(4) > 0) {
      Class<?>[] types = focus.types.toArray(new Class<?>[0]);
      Class<?> type = types[random.nextInt(types.length)];
      return type == Object.class ? null : value(type, self, depth, random);
    }
    int kind = random.nextInt(8);
    if (self != null && kind < 4)
      return kind == 0 ? self : change(objects.copy(self), random.nextInt(3), depth, random);
    if (kind < 6)
      return kind == 4 ? (Object) Integer.valueOf(scalars.whole(random)) : scalars.text(random);
    return all.get(random.nextInt(all.size()));
  }

  private Object array(Class<?> of, Object self, int depth, Random random) {
    int[] sizes = {0, 1, 3, 4, 9, 16, 36, 256};
    Object made = Array.newInstance(of, sizes[random.nextInt(depth <= 0 ? 4 : sizes.length)]);
    for (int i = 0; i < Array.getLength(made); i++)
      if (of.isPrimitive() || depth > 0 && i < 9)
        Array.set(made, i, value(of, self, depth - 1, random));
    return made;
  }

  /** Streams, collections and random numbers; nothing for files, sockets, windows and threads. */
  private Object library(Class<?> type, Object self, int depth, Random random) {
    if (type == Random.class)
      return new Random(random.nextInt(1000));
    if (type == LogRecord.class)
      return scalars.record(random);
    if (type == Class.class)
      return all.get(random.nextInt(all.size())).getClass();
    if (type == Integer.class)
      return scalars.whole(random);
    if (type.isAssignableFrom(DataInputStream.class) || type == java.io.DataInput.class) {
      byte[] bytes = new byte[random.nextInt(256)];
      for (int i = 0; i < bytes.length; i++)
        bytes[i] = random.nextInt(3) == 0 ? (byte) random.nextInt() : (byte) random.nextInt(8);
      return new DataInputStream(new ByteArrayInputStream(bytes));
    }
    if (type.isAssignableFrom(DataOutputStream.class) || type == java.io.DataOutput.class)
      return new DataOutputStream(new ByteArrayOutputStream());
    if (type.isAssignableFrom(ArrayList.class)) {
      List<Object> some = new ArrayList<>();
      for (int i = random.nextInt(4); i > 0; i--)
        some.add(focus != null && random.nextInt(5) == 0 ? null : any(self, depth, random));
      return some;
    }
    return type.isAssignableFrom(HashMap.class) ? new HashMap<Object, Object>() : null;
  }
}
