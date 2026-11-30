import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Deterministic {@link Random} factory for the official Beta 1.7.3 dedicated server JVM.
 * Rewritten game {@code new Random()} sites invoke {@link #create(Object, String, int)}.
 */
public final class WireRandom {
  static final long WORLD_SEED = 17320110707L;
  static final long RAND_SEED = 17320110701L;
  static final long DIST_SEED = 17320110702L;
  static final long MATH_SEED = 17320110703L;
  static final long ENTITY_SEED = 17320110704L;
  static final long CONTAINER_SEED = 17320110705L;

  private static final Map<Object, Integer> WORLDS = new IdentityHashMap<>();
  private static int nextWorld;

  private WireRandom() {
  }

  public static synchronized Random create(Object owner, String type, int ordinal) {
    switch (type) {
      case "dj": {
        int idx = worldIndex(owner);
        return new Random((ordinal == 0 ? DIST_SEED : RAND_SEED) + idx);
      }
      case "lq":
        return new Random(ENTITY_SEED + ((lq) owner).aG);
      case "e":
      case "lz":
      case "pa":
        return new Random(CONTAINER_SEED + ((na) owner).bn);
      case "ej":
        return new Random(CONTAINER_SEED - 1L);
      case "ak":
        return new Random(CONTAINER_SEED - 2L);
      case "kh":
        return new Random(CONTAINER_SEED - 3L);
      default:
        return new Random(0L);
    }
  }

  private static int worldIndex(Object world) {
    if (world == null) {
      return 0;
    }
    return WORLDS.computeIfAbsent(world, k -> nextWorld++);
  }

  static void seedMathRandom() throws Exception {
    Class<?> holder = Class.forName("java.lang.Math$RandomNumberGeneratorHolder");
    Field field = holder.getDeclaredField("randomNumberGenerator");
    field.setAccessible(true);
    ((Random) field.get(null)).setSeed(MATH_SEED);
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
