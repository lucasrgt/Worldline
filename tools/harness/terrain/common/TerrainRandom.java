import java.util.Map;
import java.util.Random;

/**
 * Seeded replacement for every no-arg {@code new java.util.Random()} in game classes, called from
 * bytecode rewritten by TerrainRewriter.
 */
public final class TerrainRandom {
  private static TerrainGame game;
  private static Map<String, String> roles;

  private TerrainRandom() {
  }

  static void configure(TerrainGame owner) {
    game = owner;
    roles = owner.randomRoles();
  }

  public static Random create(Object owner, String type, int ordinal) {
    if (game == null)
      throw new IllegalStateException(
          "game Random created before TerrainRandom.configure: " + type);
    return new Random(seed(owner, roles.getOrDefault(type, "other"), ordinal, type));
  }

  private static long seed(Object owner, String role, int ordinal, String type) {
    switch (role) {
      case "world":
        TerrainConfig.require(ordinal == 0 || ordinal == 1,
            "unexpected World Random site " + ordinal);
        return ordinal == 0 ? TerrainConfig.DIST_SEED : TerrainConfig.RAND_SEED;
      case "entity":
        return TerrainConfig.ENTITY_SEED + game.entityId(owner);
      case "block":
        return TerrainConfig.CONTAINER_SEED + game.blockId(owner);
      case "item":
        return TerrainConfig.CONTAINER_SEED - 1;
      case "tile":
        return TerrainConfig.CONTAINER_SEED - 2;
      case "explosion":
        return TerrainConfig.CONTAINER_SEED - 3;
      case "other":
        return 0L;
      default:
        throw new IllegalStateException("unknown Random role " + role + " for " + type);
    }
  }
}
