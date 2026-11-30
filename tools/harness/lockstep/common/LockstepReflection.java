import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Java 8 reflection behavior for loader and mod classes on JDK 21. {@code Class.getPackage}
 * answers null for the unnamed package, as on Java 8 (ModLoader builds {@code package + "." +
 * name} otherwise). The rest stands in for the {@code Field.modifiers} hack, which JDK 12+ hides. LockstepAgent
 * routes {@code Class.getDeclaredField}, {@code Field.getInt}, {@code Field.setInt} and
 * {@code Field.set} of loader and mod classes here. {@code getDeclaredField(Field.class,
 * "modifiers")} returns a sentinel; reading it through {@code getInt} returns the target field's
 * modifiers, writing it records them; {@code set} on a static final field whose recorded modifiers
 * dropped {@code final} writes through Unsafe, as the Java 8 hack let the field write it. Every other
 * call is the plain reflective call. Nothing is iterated, so the identity map adds no order.
 */
public final class LockstepReflection {
  private static int modifiers;
  private static final Field SENTINEL;
  private static final Map<Field, Integer> WRITTEN = new IdentityHashMap<>();

  static {
    try {
      SENTINEL = LockstepReflection.class.getDeclaredField("modifiers");
    } catch (NoSuchFieldException error) {
      throw new ExceptionInInitializerError(error);
    }
  }

  private LockstepReflection() {
  }

  /** Java 8 answers null for a class in the unnamed package; JDK 9+ answers a Package named "". */
  public static Package getPackage(Class<?> type) {
    Package value = type.getPackage();
    return value == null || value.getName().isEmpty() ? null : value;
  }

  public static Field getDeclaredField(Class<?> owner, String name) throws NoSuchFieldException {
    return owner == Field.class && name.equals("modifiers") ? SENTINEL : owner.getDeclaredField(name);
  }

  public static int getInt(Field field, Object target) throws IllegalAccessException {
    if (field != SENTINEL)
      return field.getInt(target);
    Integer written = WRITTEN.get(target);
    return written != null ? written : ((Field) target).getModifiers();
  }

  public static void setInt(Field field, Object target, int value) throws IllegalAccessException {
    if (field != SENTINEL)
      field.setInt(target, value);
    else
      WRITTEN.put((Field) target, value);
  }

  public static void set(Field field, Object target, Object value) throws IllegalAccessException {
    Integer written = WRITTEN.get(field);
    int actual = field.getModifiers();
    if (!Modifier.isStatic(actual) || !Modifier.isFinal(actual) || written == null || Modifier.isFinal(written)) {
      field.set(target, value);
      return;
    }
    try {
      Class<?> type = Class.forName("sun.misc.Unsafe");
      Field instance = type.getDeclaredField("theUnsafe");
      instance.setAccessible(true);
      Object unsafe = instance.get(null);
      Object base = type.getMethod("staticFieldBase", Field.class).invoke(unsafe, field);
      long offset = (Long) type.getMethod("staticFieldOffset", Field.class).invoke(unsafe, field);
      LockstepScript.require(!field.getType().isPrimitive(), "static final primitive write: " + field);
      type.getMethod("putObjectVolatile", Object.class, long.class, Object.class).invoke(unsafe, base, offset, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write static final " + field, error);
    }
  }
}
