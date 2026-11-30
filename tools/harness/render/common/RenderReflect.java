import java.lang.reflect.Field;

/** Minimal reflection utilities shared by mapped and official render twins. */
public final class RenderReflect {
  private RenderReflect() {
  }

  public static <T> T allocate(Class<T> type) {
    try {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field field = unsafeType.getDeclaredField("theUnsafe");
      field.setAccessible(true);
      Object unsafe = field.get(null);
      return type.cast(
          unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, type));
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot allocate " + type.getName(), error);
    }
  }

  public static void set(Object target, Class<?> owner, String name, Object value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.set(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write " + owner.getName() + "." + name, error);
    }
  }

  public static void setFloat(Object target, Class<?> owner, String name, float value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setFloat(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write float " + owner.getName() + "." + name, error);
    }
  }

  public static void setInt(Object target, Class<?> owner, String name, int value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setInt(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write int " + owner.getName() + "." + name, error);
    }
  }

  public static void setLong(Object target, Class<?> owner, String name, long value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setLong(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write long " + owner.getName() + "." + name, error);
    }
  }

  public static void setBoolean(Object target, Class<?> owner, String name, boolean value) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.setBoolean(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot write bool " + owner.getName() + "." + name, error);
    }
  }

  public static Object get(Object target, Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.get(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot read " + owner.getName() + "." + name, error);
    }
  }

  public static void addToList(Object list, Object element) {
    try {
      java.util.List.class.getMethod("add", Object.class).invoke(list, element);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot add to raw List", error);
    }
  }
}
