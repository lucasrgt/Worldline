import java.lang.reflect.Field;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Reflection boundary of the lockstep driver: seeds the JVM-wide Math.random() generator with
 * math-seed before the world exists, reads java.util.Random internal state, and reaches the few
 * private fields the trace observes. Game-owned generators are seeded by LockstepRandom.
 */
final class LockstepSeeds {
  private LockstepSeeds() {
  }

  static void configure(LockstepScript script) throws ReflectiveOperationException {
    math().setSeed(script.mathSeed);
  }

  static Random math() throws ReflectiveOperationException {
    Field field = Class.forName("java.lang.Math$RandomNumberGeneratorHolder")
        .getDeclaredField("randomNumberGenerator");
    field.setAccessible(true);
    return (Random) field.get(null);
  }

  /** The 48-bit internal state of a java.util.Random (its private seed AtomicLong). */
  static long state(Random random) {
    try {
      Field field = Random.class.getDeclaredField("seed");
      field.setAccessible(true);
      return ((AtomicLong) field.get(random)).get();
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("java.util.Random state is unreadable", error);
    }
  }

  /**
   * Instantiates the twin's packet sink without running its constructor, which would demand a
   * live socket-backed NetworkManager. The sink overrides every method the tick reaches.
   */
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
      throw new IllegalStateException("field is unreadable: " + name, error);
    }
  }

  static Object read(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.get(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field is unreadable: " + name, error);
    }
  }

  /** Appends {@code value} to the {@code java.util.List} held in a private field. */
  static void append(Object target, Class<?> owner, String name, Object value) {
    Object list = read(target, owner, name);
    try {
      java.util.List.class.getMethod("add", Object.class).invoke(list, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("list field is not appendable: " + name, error);
    }
  }

  static void write(Object target, Class<?> owner, String name, Object value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.set(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field is unwritable: " + name, error);
    }
  }

  static void writeInt(Object target, Class<?> owner, String name, int value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setInt(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field is unwritable: " + name, error);
    }
  }
}
