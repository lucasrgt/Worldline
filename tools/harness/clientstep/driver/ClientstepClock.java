package net.minecraft.src;

/**
 * Virtual clock for every {@code System.currentTimeMillis()} and {@code nanoTime()} call in client
 * game classes (ClientstepRewriter). It starts at a fixed instant and advances exactly 50 ms
 * before each lockstep tick, the period the vanilla Timer(20) aims for; nothing reads wall time.
 */
public final class ClientstepClock {
  static final long START = 1293840000000L; // 2011-01-01T00:00:00Z
  private static long now = START;

  private ClientstepClock() {
  }

  public static long millis() {
    return now;
  }

  public static long nanos() {
    return now * 1000000L;
  }

  static void advance() {
    now += 50L;
  }
}
