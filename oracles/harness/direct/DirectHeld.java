package worldline.direct;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

/** Writes into the lists and maps the game holds, whose element types its class files do not name. */
public final class DirectHeld {
  private DirectHeld() {
  }

  public static void add(List<?> list, Object value) {
    call(List.class, "add", list, new Class<?>[] {Object.class}, value);
  }

  public static void set(List<?> list, int index, Object value) {
    call(List.class, "set", list, new Class<?>[] {int.class, Object.class}, index, value);
  }

  public static void put(Map<?, ?> map, Object key, Object value) {
    call(Map.class, "put", map, new Class<?>[] {Object.class, Object.class}, key, value);
  }

  private static void call(Class<?> owner, String name, Object target, Class<?>[] types, Object... values) {
    try {
      Method method = owner.getMethod(name, types);
      method.invoke(target, values);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(name + " fails on " + target.getClass().getName(), error);
    }
  }
}
