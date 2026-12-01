import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Random;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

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

  static int readInt(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.getInt(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot read int field " + name, error);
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

  static boolean readBoolean(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.getBoolean(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot read boolean field " + name, error);
    }
  }

  static void writeBoolean(Object target, Class<?> owner, String name, boolean value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setBoolean(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write boolean field " + name, error);
    }
  }

  static float readFloat(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.getFloat(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot read float field " + name, error);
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

  static Throwable unwrap(Throwable error) {
    Throwable cur = error;
    while (cur.getCause() != null && cur.getCause() != cur) {
      cur = cur.getCause();
    }
    return cur;
  }

  static Throwable captureSaveAllError(final SavesGame game) {
    final Throwable[] seen = new Throwable[1];
    Logger logger = Logger.getLogger("Minecraft");
    Handler handler = new Handler() {
      @Override
      public void publish(LogRecord record) {
        if (seen[0] == null && record != null && record.getThrown() != null) {
          seen[0] = record.getThrown();
        }
      }

      @Override
      public void flush() {
      }

      @Override
      public void close() {
      }
    };
    logger.addHandler(handler);
    try {
      game.runSaveAll();
    } finally {
      logger.removeHandler(handler);
    }
    return seen[0];
  }

  static int fnv32(byte[] data) {
    int hash = 0x811C9DC5;
    for (int i = 0; i < data.length; i++) {
      hash ^= (data[i] & 0xFF);
      hash *= 0x01000193;
    }
    return hash;
  }
}
