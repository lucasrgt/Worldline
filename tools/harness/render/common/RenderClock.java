import java.util.Date;

/**
 * Deterministic virtual clock injected into Beta 1.7.3 client bytecode by {@link RenderRewriter}.
 * Fixed at 2011-07-07 12:00:00 UTC (Beta 1.7.3 release era, avoiding holiday splash overrides).
 */
public final class RenderClock {
  public static final long FIXED_EPOCH_MILLIS = 1310040000000L;
  private static long millis = FIXED_EPOCH_MILLIS;
  private static long nanos = 0L;

  private RenderClock() {
  }

  public static void reset() {
    millis = FIXED_EPOCH_MILLIS;
    nanos = 0L;
  }

  public static void advanceTick() {
    millis += 50L;
    nanos += 50_000_000L;
  }

  public static long currentTimeMillis() {
    return millis;
  }

  public static long nanoTime() {
    return nanos;
  }

  public static Date newDate() {
    return new Date(millis);
  }
}
