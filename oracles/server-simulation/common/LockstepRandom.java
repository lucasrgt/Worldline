import java.util.Map;
import java.util.Random;

/**
 * Seeded replacement for every no-arg {@code new java.util.Random()} in game classes. The
 * launcher's class loader rewrites each such site into {@code create(owner, declaringClass,
 * ordinal)}; the owner is {@code this} where it is initialized, otherwise null. The seed depends
 * only on the role the twin assigns to the declaring class:
 * <ul>
 * <li>World: site 0 (distHashCounter's generator) uses dist-seed, site 1 (World.rand) rand-seed;
 * the second World instance (the nether WorldServerMulti of a version-2 script) uses
 * nether-dist-seed and nether-rand-seed instead, and a further World a loader adds (instance n,
 * from 2) uses nether-dist-seed + n - 1 and nether-rand-seed + n - 1;
 * <li>Entity: entity-seed + entityId (Entity.entityId is assigned before Entity.rand);
 * <li>BlockChest, BlockFurnace, BlockDispenser: container-seed + blockID;
 * <li>Item (static itemRand): container-seed - 1; TileEntityDispenser: container-seed - 2;
 * <li>Explosion: container-seed - 3 (a fresh generator per explosion);
 * <li>every other class: 0 (those generators are reseeded before use or never read).
 * </ul>
 * Loader and mod classes that do not replace an official class are rewritten to
 * {@code createMod}: their role is {@code mod}, seeded {@code mod-seed + fnv64(declaringClass) +
 * ordinal}, so a mod generator depends only on where it is created, never on load order. A vanilla
 * script run under a loader (a loader-neutral variant) takes mod-seed from the PIN's
 * {@code loader.mod-seed} instead.
 */
public final class LockstepRandom {
  private static LockstepScript script;
  private static LockstepGame game;
  private static Map<String, String> roles;
  /** Index of the World instance under construction (one per distHashCounter site). */
  private static int worlds = -1;

  private LockstepRandom() {
  }

  static void configure(LockstepScript value, LockstepGame owner) {
    script = value;
    game = owner;
    roles = owner.randomRoles();
  }

  /** The next server of this JVM builds its worlds again (prior-run). */
  static void restart() {
    worlds = -1;
  }

  public static Random create(Object owner, String type, int ordinal) {
    if (script == null)
      throw new IllegalStateException("game Random created before the lockstep script: " + type);
    return new Random(seed(owner, roles.getOrDefault(type, "other"), ordinal, type));
  }

  public static Random createMod(Object owner, String type, int ordinal) {
    // A loader can run mod initializers before the twin reads the script (StationAPI's preLaunch
    // event bus). Such a generator takes the PIN's loader.mod-seed, which is fixed before launch.
    if (script == null && LockstepLoaderHooks.modSeed() == null)
      throw new IllegalStateException("mod Random created before the lockstep script: " + type);
    Long base = script != null && script.modSeed != null ? script.modSeed : LockstepLoaderHooks.modSeed();
    LockstepScript.require(base != null, "a mod Random needs the script header mod-seed: " + type);
    return new Random(base + fnv64(type) + ordinal);
  }

  /** FNV-1a 64 over the UTF-8 bytes of an internal class name. */
  static long fnv64(String text) {
    long hash = 0xcbf29ce484222325L;
    for (byte value : text.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
      hash ^= value & 0xff;
      hash *= 0x100000001b3L;
    }
    return hash;
  }

  private static long seed(Object owner, String role, int ordinal, String type) {
    switch (role) {
      case "world":
        LockstepScript.require(ordinal == 0 || ordinal == 1, "unexpected World Random site " + ordinal);
        if (ordinal == 0)
          worlds++;
        LockstepScript.require(worlds == 0 || script.version >= 2 && (worlds == 1 || LockstepLoaderHooks.active())
            || worlds == 2 && script.version >= 4, "unexpected World " + worlds);
        if (worlds == 2 && script.version >= 4)
          return ordinal == 0 ? script.endDistSeed : script.endRandSeed;
        if (worlds >= 1)
          return (ordinal == 0 ? script.netherDistSeed : script.netherRandSeed) + worlds - 1;
        return ordinal == 0 ? script.distSeed : script.randSeed;
      case "entity":
        return script.entitySeed + game.entityId(owner);
      case "block":
        return script.containerSeed + game.blockId(owner);
      case "item":
        return script.containerSeed - 1;
      case "tile":
        return script.containerSeed - 2;
      case "explosion":
        return script.containerSeed - 3;
      case "enchant-table":
        return script.containerSeed - 4;
      case "enchant-helper":
        return script.containerSeed - 5;
      case "keepalive":
        return script.containerSeed - 6;
      case "other":
        return 0L;
      default:
        throw new IllegalStateException("unknown Random role " + role + " for " + type);
    }
  }
}
