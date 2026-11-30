import java.lang.reflect.Field;
import java.util.Random;

/** Reflection boundary for JVM-wide Math.random() seeding and private server field reads. */
final class TerrainReflect {
  private TerrainReflect() {
  }

  static void seedMathRandom(long seed) throws ReflectiveOperationException {
    Field field = Class.forName("java.lang.Math$RandomNumberGeneratorHolder")
        .getDeclaredField("randomNumberGenerator");
    field.setAccessible(true);
    ((Random) field.get(null)).setSeed(seed);
  }

  static Object readField(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.get(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("failed reading " + owner.getName() + "." + name, error);
    }
  }
}
