/**
 * Static targets that {@code RenderAblation} calls from rewritten mapped-twin classes during
 * {@code RenderOracle.java calibrate}. Nothing calls them in {@code verify} or {@code freeze}.
 */
public final class RenderAblationHooks {
  private RenderAblationHooks() {
  }

  /** Replaces Beta's {@code (1 - v) / (3v + 1)} light curve with a straight line, same ends. */
  public static void linearLight(float[] table) {
    float floor = table[0];
    for (int level = 0; level <= 15; level++) {
      table[level] = floor + (1.0F - floor) * level / 15.0F;
    }
  }
}
