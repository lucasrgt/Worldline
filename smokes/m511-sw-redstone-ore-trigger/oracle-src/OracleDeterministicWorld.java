import java.lang.reflect.Field;
/** Official-name counterpart exposing the random-tick cursor. */
final class OracleDeterministicWorld extends dj {
  OracleDeterministicWorld(om save, String name, long seed) {
    super(save, name, seed, null);
  }
  void freezeRandom(long seed) {
    g = (int) seed;
    r.setSeed(seed);
    try {
      Field f = dj.class.getDeclaredField("Q");
      f.setAccessible(true);
      f.setInt(this, 12000);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
