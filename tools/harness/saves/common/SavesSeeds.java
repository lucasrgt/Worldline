import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Random;

/**
 * Reflection helpers for the save-oracle driver: reseeds {@code Math.random()}, allocates
 * socketless network sinks, writes private server fields, and invokes private MinecraftServer
 * lifecycle methods (doTick, stopServer).
 */
final class SavesSeeds {
  private SavesSeeds() {
  }

  static void seedMath(long seed) throws ReflectiveOperationException {
    Field field = Class.forName("java.lang.Math$RandomNumberGeneratorHolder")
        .getDeclaredField("randomNumberGenerator");
    field.setAccessible(true);
    ((Random) field.get(null)).setSeed(seed);
  }

  static <T> T allocate(Class<T> type) {
    try {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field field = unsafeType.getDeclaredField("theUnsafe");
      field.setAccessible(true);
      Object unsafe = field.get(null);
      return type.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, type));
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot allocate " + type.getName(), error);
    }
  }

  static void writeInt(Object target, Class<?> owner, String name, int value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setInt(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write int field " + name, error);
    }
  }

  static void writeFloat(Object target, Class<?> owner, String name, float value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setFloat(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write float field " + name, error);
    }
  }

  static Object readObject(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.get(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot read field " + name, error);
    }
  }

  static void writeObject(Object target, Class<?> owner, String name, Object value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.set(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write field " + name, error);
    }
  }

  static void invokeNoArg(Object target, Class<?> owner, String name) {
    try {
      Method method = owner.getDeclaredMethod(name);
      method.setAccessible(true);
      method.invoke(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot invoke " + owner.getName() + "." + name, error);
    }
  }
}
