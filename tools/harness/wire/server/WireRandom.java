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
  /**
   * The wire fixture's seeds; {@code -Dwire.seeds=WORLD,RAND,DIST,MATH,ENTITY,CONTAINER} replaces
   * them (the client lockstep's connect mode passes its script's seeds).
   */
  private static final long[] SEEDS = seeds(System.getProperty("wire.seeds"));
  static final long WORLD_SEED = SEEDS[0];
  static final long RAND_SEED = SEEDS[1];
  static final long DIST_SEED = SEEDS[2];
  static final long MATH_SEED = SEEDS[3];
  static final long ENTITY_SEED = SEEDS[4];
  static final long CONTAINER_SEED = SEEDS[5];

  private static final Map<Object, Integer> WORLDS = new IdentityHashMap<>();
  private static int nextWorld;

  private WireRandom() {
  }

  private static long[] seeds(String text) {
    if (text == null) {
      return new long[] {17320110707L, 17320110701L, 17320110702L, 17320110703L, 17320110704L,
          17320110705L};
    }
    String[] part = text.split(",");
    if (part.length != 6) {
      throw new IllegalArgumentException("wire.seeds needs six values: " + text);
    }
    long[] values = new long[6];
    for (int i = 0; i < 6; i++) {
      values[i] = Long.parseLong(part[i].trim());
    }
    return values;
  }

  public static synchronized Random create(Object owner, String type, int ordinal) {
    switch (type) {
      case "net/minecraft/src/World":
      case "dj": {
        int idx = worldIndex(owner);
        return new Random((ordinal == 0 ? DIST_SEED : RAND_SEED) + idx);
      }
      case "net/minecraft/src/Entity":
      case "lq":
        return new Random(ENTITY_SEED + number(owner, "lq", "aG", "Entity", "entityId"));
      case "net/minecraft/src/BlockChest":
      case "e":
      case "net/minecraft/src/BlockFurnace":
      case "lz":
      case "net/minecraft/src/BlockDispenser":
      case "pa":
        return new Random(CONTAINER_SEED + number(owner, "na", "bn", "Block", "blockID"));
      case "net/minecraft/src/Item":
      case "ej":
        return new Random(CONTAINER_SEED - 1L);
      case "net/minecraft/src/TileEntityDispenser":
      case "ak":
        return new Random(CONTAINER_SEED - 2L);
      case "net/minecraft/src/Explosion":
      case "kh":
        return new Random(CONTAINER_SEED - 3L);
      default:
        return new Random(0L);
    }
  }

  private static int number(Object obj, String official, String field, String mapped, String mappedField) {
    boolean named = Boolean.getBoolean("wire.mappedServer");
    try {
      String type = named ? "net.minecraft.src." + mapped : official;
      Class<?> owner = Class.forName(type, false, obj.getClass().getClassLoader());
      return owner.getField(named ? mappedField : field).getInt(obj);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("missing wire RNG seed field", error);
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
