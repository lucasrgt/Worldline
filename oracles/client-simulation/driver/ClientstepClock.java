package net.minecraft.src;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Virtual clock for every {@code System.currentTimeMillis()} and {@code nanoTime()} call in client
 * game classes (ClientstepRewriter). It starts at a fixed instant and advances exactly 50 ms
 * before each lockstep tick, the period the vanilla Timer(20) aims for; nothing reads wall time.
 *
 * <p>Headless runs read nanoTime as the instant in nanoseconds. The real-window driver runs the
 * vanilla Timer, whose {@code nanoTime() / 1000000 / 1000.0} seconds lose the 50 ms step to
 * rounding at an epoch-sized origin; there nanoTime counts from the clock start, as a JVM's
 * arbitrary-origin nanoTime does, and every frame then yields exactly one tick at partial 0.
 */
public final class ClientstepClock {
  static final long START = 1293840000000L; // 2011-01-01T00:00:00Z
  private static long now = START;
  private static long nanoOrigin;

  private ClientstepClock() {
  }

  public static long millis() {
    return now;
  }

  public static long nanos() {
    return (now - nanoOrigin) * 1000000L;
  }

  public static Calendar calendar() {
    Calendar value = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
    value.setTimeInMillis(now);
    return value;
  }

  static void advance() {
    now += 50L;
  }

  /** The real-window origin: nanoTime is 0 at the clock start, which is START or a scene's instant. */
  static void window(long start) {
    now = start;
    nanoOrigin = start;
  }

  /** A wall clock and a running clock that part ways; gives back what {@link #restore} needs. */
  static long[] apart(long wall, long running) {
    long[] kept = {now, nanoOrigin};
    now = wall;
    nanoOrigin = wall - running;
    return kept;
  }

  static void restore(long[] kept) {
    now = kept[0];
    nanoOrigin = kept[1];
  }
}
