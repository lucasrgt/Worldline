package net.minecraft.src;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Java 8 reflection shims for jar-mod loaders (ModLoader, ModLoaderMP, Forge) on JDK 21.
 * ClientstepAgent routes {@code Class.forName(String)}, {@code Class.getPackage},
 * {@code Class.getDeclaredField}, {@code Field.getInt}, {@code Field.setInt} and {@code Field.set}
 * of loader and mod classes here.
 */
public final class ClientstepJava8Reflect {
  private static int sentinelValue;
  private static final Field MODIFIERS_SENTINEL;
  private static final Map<Field, Integer> OVERRIDDEN = new IdentityHashMap<Field, Integer>();
  private static Object cachedUnsafe;

  static {
    try {
      MODIFIERS_SENTINEL = ClientstepJava8Reflect.class.getDeclaredField("sentinelValue");
    } catch (NoSuchFieldException error) {
      throw new ExceptionInInitializerError(error);
    }
  }

  private ClientstepJava8Reflect() {
  }

  public static Class<?> forName(String name) throws ClassNotFoundException {
    if ("sun.reflect.ReflectionFactory".equals(name))
      return EnumReflectionFactory.class;
    if ("sun.reflect.ConstructorAccessor".equals(name))
      return EnumConstructorAccessor.class;
    if ("sun.reflect.FieldAccessor".equals(name))
      return EnumFieldAccessor.class;
    ClassLoader cl = Thread.currentThread().getContextClassLoader();
    return cl != null ? Class.forName(name, true, cl) : Class.forName(name);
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
      Object unsafe = unsafe();
      Class<?> unsafeType = unsafe.getClass();
      Object base = unsafeType.getMethod("staticFieldBase", Field.class).invoke(unsafe, field);
      long offset = ((Long) unsafeType.getMethod("staticFieldOffset", Field.class)
          .invoke(unsafe, field)).longValue();
      unsafeType.getMethod("putObjectVolatile", Object.class, long.class, Object.class)
          .invoke(unsafe, base, Long.valueOf(offset), value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write static final " + field, error);
    }
  }

  private static void writeInstance(Field field, Object target, Object value) {
    try {
      Object unsafe = unsafe();
      Class<?> unsafeType = unsafe.getClass();
      long offset = ((Long) unsafeType.getMethod("objectFieldOffset", Field.class)
          .invoke(unsafe, field)).longValue();
      unsafeType.getMethod("putObjectVolatile", Object.class, long.class, Object.class)
          .invoke(unsafe, target, Long.valueOf(offset), value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write field " + field, error);
    }
  }

  private static Object unsafe() throws ReflectiveOperationException {
    if (cachedUnsafe == null) {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field holder = unsafeType.getDeclaredField("theUnsafe");
      holder.setAccessible(true);
      cachedUnsafe = holder.get(null);
    }
    return cachedUnsafe;
  }

  public static final class EnumReflectionFactory {
    private static final EnumReflectionFactory INSTANCE = new EnumReflectionFactory();

    public static EnumReflectionFactory getReflectionFactory() {
      return INSTANCE;
    }

    public EnumConstructorAccessor newConstructorAccessor(Constructor<?> ctor)
        throws ReflectiveOperationException {
      Class<?> rf = Class.forName("jdk.internal.reflect.ReflectionFactory");
      Object delegate = rf.getMethod("getReflectionFactory").invoke(null);
      Object acc = rf.getMethod("newConstructorAccessor", Constructor.class).invoke(delegate, ctor);
      return new EnumConstructorAccessor(acc);
    }

    public EnumFieldAccessor newFieldAccessor(Field field, boolean override) {
      return new EnumFieldAccessor(field);
    }
  }

  public static final class EnumConstructorAccessor {
    private final Object delegate;
    private final Method invoke;

    EnumConstructorAccessor(Object delegate) throws ReflectiveOperationException {
      this.delegate = delegate;
      this.invoke = Class.forName("jdk.internal.reflect.ConstructorAccessor")
          .getMethod("newInstance", Object[].class);
      this.invoke.setAccessible(true);
    }

    public Object newInstance(Object[] args)
        throws InvocationTargetException, InstantiationException, IllegalAccessException {
      return invoke.invoke(delegate, new Object[] {args});
    }
  }

  public static final class EnumFieldAccessor {
    private final Field field;

    EnumFieldAccessor(Field field) {
      this.field = field;
    }

    public void set(Object target, Object value) {
      if (Modifier.isStatic(field.getModifiers()))
        writeStaticFinal(field, value);
      else
        writeInstance(field, target, value);
    }
  }
}
