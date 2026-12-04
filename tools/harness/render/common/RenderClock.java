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

  public static void setMillis(long value) {
    millis = value;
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

  /** {@code Runtime.maxMemory()} as the F3 HUD reads it: the {@code -Xmx1g} heap. */
  public static long maxMemory(Runtime runtime) {
    return 1024L * 1024L * 1024L;
  }

  public static long totalMemory(Runtime runtime) {
    return 512L * 1024L * 1024L;
  }

  public static long freeMemory(Runtime runtime) {
    return 384L * 1024L * 1024L;
  }

  public static Date newDate() {
    return new Date(millis);
  }
}
