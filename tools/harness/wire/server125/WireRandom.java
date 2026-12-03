import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Deterministic {@link Random} factory for the official Minecraft 1.2.5 dedicated server JVM.
 * Rewritten game {@code new Random()} sites invoke {@link #create(Object, String, int)}.
 */
public final class WireRandom {
  /**
   * The wire fixture's seeds; {@code -Dwire.seeds=WORLD,RAND,DIST,MATH,ENTITY,CONTAINER} replaces
   * them (the client lockstep's connect mode passes its script's seeds).
   */
  private static final long[] SEEDS = WireTickServer.parseSeeds(System.getProperty("wire.seeds"));
  static final long WORLD_SEED = SEEDS[0];
  static final long RAND_SEED = SEEDS[1];
  static final long DIST_SEED = SEEDS[2];
  static final long MATH_SEED = SEEDS[3];
  static final long ENTITY_SEED = SEEDS[4];
  static final long CONTAINER_SEED = SEEDS[5];
  static final long NET_SEED = 17320110706L;

  private static final Map<Object, Integer> WORLDS = new IdentityHashMap<>();
  private static int nextWorld;
  private static int nextEnchant;

  private WireRandom() {
  }

  public static synchronized Random create(Object owner, String type, int ordinal) {
    switch (type) {
      case "net/minecraft/src/World":
      case "ge": {
        int idx = worldIndex(owner);
        return new Random((ordinal == 0 ? DIST_SEED : RAND_SEED) + idx);
      }
      case "net/minecraft/src/Entity":
      case "tv":
        return new Random(ENTITY_SEED + number(owner, "tv", "bd", "Entity", "entityId"));
      case "net/minecraft/src/BlockChest":
      case "f":
      case "net/minecraft/src/BlockFurnace":
      case "uf":
      case "net/minecraft/src/BlockDispenser":
      case "zz":
      case "net/minecraft/src/BlockBrewingStand":
      case "gd":
        return new Random(CONTAINER_SEED + number(owner, "vz", "bO", "Block", "blockID"));
      case "net/minecraft/src/Item":
      case "id":
        return new Random(CONTAINER_SEED - 1L);
      case "net/minecraft/src/TileEntityDispenser":
      case "bm":
        return new Random(CONTAINER_SEED - 2L);
      case "net/minecraft/src/Explosion":
      case "sb":
        return new Random(CONTAINER_SEED - 3L);
      case "net/minecraft/src/ContainerEnchantment":
      case "ke":
        return new Random(CONTAINER_SEED - 4L - (nextEnchant++));
      case "net/minecraft/src/EnchantmentHelper":
      case "vo":
        return new Random(CONTAINER_SEED - 5L);
      case "net/minecraft/src/NetServerHandler":
      case "mm":
        return new Random(NET_SEED);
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
      throw new IllegalStateException("missing wire 1.2.5 RNG seed field", error);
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
