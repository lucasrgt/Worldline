import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.security.MessageDigest;

/**
 * Opt-in {@code noise=} chunk token (WORLDLINE_TERRAIN_NOISE=1): a digest of the raw IEEE-754 bits
 * of the overworld density field the chunk generator computes for a chunk. Block output only
 * changes when a density crosses zero, so last-bit changes in the noise arithmetic are invisible in
 * the frozen trace; this token sees them. The generator is found by shape, not by name, so the same
 * code reads the official and the mapped twin: the chunk source of the dimension's world, then the
 * generator it holds, whose noise method takes (double[], int x6) and returns double[]. It is called
 * after the chunk records are read, with the arguments the generator itself uses for the chunk.
 */
final class TerrainNoise {
  private static final Class<?>[] SHAPE = {double[].class, int.class, int.class, int.class, int.class,
      int.class, int.class};

  private TerrainNoise() {}

  static boolean enabled() {
    return "1".equals(System.getenv("WORLDLINE_TERRAIN_NOISE"));
  }

  /** Null when the dimension's generator has no single noise method of that shape. */
  static String digest(Object game, int dimIndex, int cx, int cz) throws Exception {
    Object world = java.lang.reflect.Array.get(field(game, "worlds"), dimIndex);
    for (Object source : values(world)) {
      for (Object generator : values(source)) {
        Method noise = noiseMethod(generator.getClass());
        if (noise == null) continue;
        double[] field = (double[]) noise.invoke(generator, null, cx * 4, 0, cz * 4, 5, 17, 5);
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        for (double value : field) {
          long bits = Double.doubleToRawLongBits(value);
          for (int shift = 56; shift >= 0; shift -= 8) sha.update((byte) (bits >>> shift));
        }
        return field.length + "/" + HexDigest.hex(sha.digest()).substring(0, 16);
      }
    }
    return null;
  }

  private static Method noiseMethod(Class<?> type) {
    Method found = null;
    for (Method method : type.getDeclaredMethods()) {
      if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != double[].class) continue;
      if (!java.util.Arrays.equals(method.getParameterTypes(), SHAPE)) continue;
      if (found != null) return null;
      found = method;
    }
    if (found != null) found.setAccessible(true);
    return found;
  }

  private static Object field(Object owner, String name) throws Exception {
    for (Class<?> c = owner.getClass(); c != null; c = c.getSuperclass()) {
      try {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
      } catch (NoSuchFieldException next) {
        // superclass
      }
    }
    throw new NoSuchFieldException(name);
  }

  /** Non-null values of the instance fields of a game object (and its game superclasses). */
  private static java.util.List<Object> values(Object owner) throws Exception {
    java.util.List<Object> out = new java.util.ArrayList<Object>();
    for (Class<?> c = owner.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
      for (Field f : c.getDeclaredFields()) {
        if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive() || f.getType().isArray()) continue;
        if (f.getType().getName().startsWith("java.")) continue;
        f.setAccessible(true);
        Object value = f.get(owner);
        if (value != null) out.add(value);
      }
    }
    return out;
  }
}
