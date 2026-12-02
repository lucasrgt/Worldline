import java.util.Map;
import java.util.Random;

/**
 * Deterministic replacement for every no-arg {@code new Random()} and {@code Math.random()} call
 * inside Beta 1.7.3 client classes rewritten by {@link RenderRewriter}.
 */
public final class RenderRandom {
  public static final long RAND_SEED = 17320110701L;
  public static final long DIST_SEED = 17320110702L;
  public static final long MATH_SEED = 17320110703L;
  public static final long ENTITY_SEED = 17320110704L;
  public static final long CONTAINER_SEED = 17320110705L;
  public static final long GUI_SEED = 17320110706L;

  private static RenderGame game;
  private static Map<String, String> roles;
  private static Random mathRng = new Random(MATH_SEED);

  private RenderRandom() {
  }

  public static void configure(RenderGame owner) {
    game = owner;
    roles = owner.randomRoles();
    mathRng = new Random(MATH_SEED);
  }

  public static double mathRandom() {
    return mathRng.nextDouble();
  }

  public static Random create(Object owner, String type, int ordinal) {
    if (game == null) {
      throw new IllegalStateException(
          "game Random created before RenderRandom.configure: " + type);
    }
    return new Random(seedFor(owner, roles.getOrDefault(type, "other"), ordinal, type));
  }

  private static long seedFor(Object owner, String role, int ordinal, String type) {
    switch (role) {
      case "world":
        if (ordinal != 0 && ordinal != 1) {
          throw new IllegalStateException("unexpected World Random site " + ordinal);
        }
        return ordinal == 0 ? DIST_SEED : RAND_SEED;
      case "entity": return ENTITY_SEED + game.entityId(owner);
      case "block": return CONTAINER_SEED + game.blockId(owner);
      case "item": return CONTAINER_SEED - 1L;
      case "tile": return CONTAINER_SEED - 2L;
      case "explosion": return CONTAINER_SEED - 3L;
      case "gui-main": return GUI_SEED;
      case "other": return 0L;
      default: throw new IllegalStateException("unknown Random role " + role + " for " + type);
    }
  }
}
