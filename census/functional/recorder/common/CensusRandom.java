import java.util.Map;
import java.util.Random;

/**
 * Deterministic replacement for every no-arg {@code new java.util.Random()} in game classes,
 * called from bytecode rewritten by {@code CensusRewriter}.
 */
public final class CensusRandom {
  private static CensusGame game;
  private static Map<String, String> roles;

  private CensusRandom() {
  }

  public static void configure(CensusGame owner) {
    game = owner;
    roles = owner.randomRoles();
  }

  public static Random create(Object owner, String type, int ordinal) {
    if (game == null) {
      return new Random(0L);
    }
    return new Random(seed(owner, roles.getOrDefault(type, "other"), ordinal, type));
  }

  private static long seed(Object owner, String role, int ordinal, String type) {
    switch (role) {
      case "world":
        CensusConfig.require(ordinal == 0 || ordinal == 1,
            "unexpected World Random site " + ordinal);
        return ordinal == 0 ? CensusConfig.DIST_SEED : CensusConfig.RAND_SEED;
      case "entity":
        return CensusConfig.ENTITY_SEED + game.entityId(owner);
      case "block":
        return CensusConfig.CONTAINER_SEED + game.blockId(owner);
      case "item":
        return CensusConfig.CONTAINER_SEED - 1;
      case "tile":
        return CensusConfig.CONTAINER_SEED - 2;
      case "explosion":
        return CensusConfig.CONTAINER_SEED - 3;
      case "other":
        return 0L;
      default:
        throw new IllegalStateException("unknown Random role " + role + " for " + type);
    }
  }
}
