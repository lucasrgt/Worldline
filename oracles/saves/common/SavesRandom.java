import java.util.Map;
import java.util.Random;

/**
 * Deterministic seeded replacement for every no-arg {@code new java.util.Random()} in game
 * classes. Supports multiple World instances (Overworld index 0, Nether index 1) by incrementing
 * deterministic site counters in construction order.
 */
public final class SavesRandom {
  static final long WORLD_SEED = 17320110707L;
  static final long RAND_SEED = 17320110701L;
  static final long DIST_SEED = 17320110702L;
  static final long MATH_SEED = 17320110703L;
  static final long ENTITY_SEED = 17320110704L;
  static final long CONTAINER_SEED = 17320110705L;

  private static SavesGame game;
  private static Map<String, String> roles;
  private static int worldDistIndex;
  private static int worldRandIndex;

  private SavesRandom() {
  }

  static void configure(SavesGame owner) {
    game = owner;
    roles = owner.randomRoles();
    worldDistIndex = 0;
    worldRandIndex = 0;
  }

  public static Random create(Object owner, String type, int ordinal) {
    if (game == null) {
      throw new IllegalStateException("game Random created before SavesRandom.configure: " + type);
    }
    return new Random(seed(owner, roles.getOrDefault(type, "other"), ordinal, type));
  }

  private static long seed(Object owner, String role, int ordinal, String type) {
    switch (role) {
      case "world":
        if (ordinal == 0) {
          return DIST_SEED + (worldDistIndex++);
        }
        if (ordinal == 1) {
          return RAND_SEED + (worldRandIndex++);
        }
        throw new IllegalStateException("unexpected World Random site " + ordinal);
      case "entity":
        return ENTITY_SEED + game.entityId(owner);
      case "block":
        return CONTAINER_SEED + game.blockId(owner);
      case "item":
        return CONTAINER_SEED - 1L;
      case "tile":
        return CONTAINER_SEED - 2L;
      case "explosion":
        return CONTAINER_SEED - 3L;
      case "other":
        return 0L;
      default:
        throw new IllegalStateException("unknown Random role " + role + " for " + type);
    }
  }
}
