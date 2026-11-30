import java.lang.reflect.Field;
import java.util.Random;

/** Reflection boundary that seeds the JVM-wide Math.random() generator before world creation. */
final class TerrainReflect {
  private TerrainReflect() {
  }

  static void seedMathRandom(long seed) throws ReflectiveOperationException {
    Field field = Class.forName("java.lang.Math$RandomNumberGeneratorHolder")
        .getDeclaredField("randomNumberGenerator");
    field.setAccessible(true);
    ((Random) field.get(null)).setSeed(seed);
  }
}
