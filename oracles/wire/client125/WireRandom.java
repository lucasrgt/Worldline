import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Random;

/**
 * Deterministic {@link Random} factory for the untouched official Minecraft 1.2.5 client JAR
 * running inside {@code WireLauncher}.
 */
public final class WireRandom {
  static final long CLIENT_WORLD_SEED = 17320120701L;
  static final long CLIENT_MATH_SEED = 17320120703L;
  static final long CLIENT_ENTITY_SEED = 17320120704L;
  static final long CLIENT_NET_SEED = 17320120705L;

  private WireRandom() {
  }

  public static synchronized Random create(Object owner, String type, int ordinal) {
    switch (type) {
      case "xd":
        return new Random(CLIENT_WORLD_SEED + ordinal);
      case "nn":
        return new Random(CLIENT_ENTITY_SEED + ((nn) owner).f);
      case "adl":
        return new Random(CLIENT_NET_SEED);
      case "gm":
        return new Random(CLIENT_NET_SEED + 1L);
      default:
        return new Random(ordinal);
    }
  }

  static void seedMathRandom() throws Exception {
    Class<?> holder = Class.forName("java.lang.Math$RandomNumberGeneratorHolder");
    Field field = holder.getDeclaredField("randomNumberGenerator");
    field.setAccessible(true);
    ((Random) field.get(null)).setSeed(CLIENT_MATH_SEED);
  }

  static <T> T allocateWithoutConstructor(Class<T> type) {
    try {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field singleton = unsafeType.getDeclaredField("theUnsafe");
      singleton.setAccessible(true);
      Object unsafe = singleton.get(null);
      Method allocate = unsafeType.getMethod("allocateInstance", Class.class);
      return type.cast(allocate.invoke(unsafe, type));
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot allocate " + type.getName(), error);
    }
  }
}
