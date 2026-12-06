/** Deterministic seeds, evidence prefixes, and invariant helpers for the census. */
public final class CensusConfig {
  public static final long WORLD_SEED = 17320110707L;
  public static final long RAND_SEED = 17320110701L;
  public static final long DIST_SEED = 17320110702L;
  public static final long MATH_SEED = 17320110703L;
  public static final long ENTITY_SEED = 17320110704L;
  public static final long CONTAINER_SEED = 17320110705L;
  public static final long DROP_SEED = 17320110800L;
  public static final long SPAWN_SEED = 17320110900L;
  public static final long DESPAWN_SEED = 17320111000L;
  public static final int DROP_TRIALS = 64;
  public static final int SPAWN_TRIALS = 64;

  private CensusConfig() {
  }

  public static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
