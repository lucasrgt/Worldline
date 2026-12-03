package net.minecraft.src;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Java 8 reflection shims for Beta 1.7.3 jar-mod loaders (ModLoader, ModLoaderMP, Forge) on
 * JDK 21. ClientstepAgent routes {@code Class.getPackage}, {@code Class.getDeclaredField},
 * {@code Field.getInt}, {@code Field.setInt} and {@code Field.set} of loader and mod classes here.
 */
public final class ClientstepJava8Reflect {
  private static int sentinelValue;
  private static final Field MODIFIERS_SENTINEL;
  private static final Map<Field, Integer> OVERRIDDEN = new IdentityHashMap<Field, Integer>();

  static {
    try {
      MODIFIERS_SENTINEL = ClientstepJava8Reflect.class.getDeclaredField("sentinelValue");
    } catch (NoSuchFieldException error) {
      throw new ExceptionInInitializerError(error);
    }
  }

  private ClientstepJava8Reflect() {
  }

  public static Package getPackage(Class<?> type) {
    Package pkg = type.getPackage();
    return pkg == null || pkg.getName().isEmpty() ? null : pkg;
  }

  public static Field getDeclaredField(Class<?> owner, String name) throws NoSuchFieldException {
    if (owner == Field.class && "modifiers".equals(name))
      return MODIFIERS_SENTINEL;
    return owner.getDeclaredField(name);
  }

  public static int getInt(Field field, Object target) throws IllegalAccessException {
    if (field != MODIFIERS_SENTINEL)
      return field.getInt(target);
    Integer recorded = OVERRIDDEN.get(target);
    return recorded != null ? recorded.intValue() : ((Field) target).getModifiers();
  }

  public static void setInt(Field field, Object target, int value) throws IllegalAccessException {
    if (field != MODIFIERS_SENTINEL)
      field.setInt(target, value);
    else
      OVERRIDDEN.put((Field) target, Integer.valueOf(value));
  }

  public static void set(Field field, Object target, Object value) throws IllegalAccessException {
    Integer recorded = OVERRIDDEN.get(field);
    int mods = field.getModifiers();
    if (!Modifier.isStatic(mods) || !Modifier.isFinal(mods)
        || recorded == null || Modifier.isFinal(recorded.intValue())) {
      field.set(target, value);
      return;
    }
    writeStaticFinal(field, value);
  }

  private static void writeStaticFinal(Field field, Object value) {
    ClientstepScript.require(!field.getType().isPrimitive(),
        "static final primitive write: " + field);
    try {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field holder = unsafeType.getDeclaredField("theUnsafe");
      holder.setAccessible(true);
      Object unsafe = holder.get(null);
      Object base = unsafeType.getMethod("staticFieldBase", Field.class).invoke(unsafe, field);
      long offset = ((Long) unsafeType.getMethod("staticFieldOffset", Field.class)
          .invoke(unsafe, field)).longValue();
      unsafeType.getMethod("putObjectVolatile", Object.class, long.class, Object.class)
          .invoke(unsafe, base, Long.valueOf(offset), value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write static final " + field, error);
    }
  }
}
