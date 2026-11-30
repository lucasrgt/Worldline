import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Random;

/** Reflection boundary for seeding Math.random(), allocating packet sinks, and protected hooks. */
public final class CensusReflect {
  private CensusReflect() {
  }

  public static void seedMathRandom(long seed) {
    try {
      Field field = Class.forName("java.lang.Math$RandomNumberGeneratorHolder")
          .getDeclaredField("randomNumberGenerator");
      field.setAccessible(true);
      ((Random) field.get(null)).setSeed(seed);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("Math.random() RNG is unreachable", error);
    }
  }

  public static <T> T allocate(Class<T> type) {
    try {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field field = unsafeType.getDeclaredField("theUnsafe");
      field.setAccessible(true);
      Object unsafe = field.get(null);
      return type.cast(unsafeType.getMethod("allocateInstance", Class.class)
          .invoke(unsafe, type));
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot allocate " + type.getName(), error);
    }
  }

  public static Object read(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.get(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field unreadable: " + owner.getName() + "." + name, error);
    }
  }

  public static int readInt(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.getInt(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("int field unreadable: " + owner.getName() + "." + name,
          error);
    }
  }

  public static float readFloat(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.getFloat(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("float field unreadable: " + owner.getName() + "." + name,
          error);
    }
  }

  public static boolean readBoolean(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.getBoolean(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("bool field unreadable: " + owner.getName() + "." + name,
          error);
    }
  }

  public static void write(Object target, Class<?> owner, String name, Object value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.set(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field unwritable: " + owner.getName() + "." + name, error);
    }
  }

  public static void writeInt(Object target, Class<?> owner, String name, int value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setInt(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("int field unwritable: " + owner.getName() + "." + name,
          error);
    }
  }

  public static void writeFloat(Object target, Class<?> owner, String name, float value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setFloat(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("float field unwritable: " + owner.getName() + "." + name,
          error);
    }
  }

  public static void writeBoolean(Object target, Class<?> owner, String name, boolean value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setBoolean(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("bool field unwritable: " + owner.getName() + "." + name,
          error);
    }
  }

  public static Object invoke(Object target, Class<?> owner, String name,
      Class<?>[] types, Object... args) {
    try {
      Method method = owner.getDeclaredMethod(name, types);
      method.setAccessible(true);
      return method.invoke(target, args);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(
          "method invocation failed: " + owner.getName() + "." + name, error);
    }
  }

  public static Object invokeHierarchy(Object target, String name, Class<?>[] types,
      Object... args) {
    for (Class<?> cls = target.getClass(); cls != null; cls = cls.getSuperclass()) {
      try {
        Method method = cls.getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method.invoke(target, args);
      } catch (NoSuchMethodException ignored) {
        // Walk up to declaring superclass.
      } catch (ReflectiveOperationException error) {
        throw new IllegalStateException(
            "method invocation failed: " + cls.getName() + "." + name, error);
      }
    }
    throw new IllegalStateException(
        "method not found in hierarchy: " + target.getClass().getName() + "." + name);
  }
}
