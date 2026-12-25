package worldline.direct;

import java.lang.reflect.Array;
import java.lang.reflect.Executable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Which method or constructor of one name the values of a line are for, and the values as it takes them. */
final class DirectFit {
  private DirectFit() {
  }

  /** A null of a known type, to choose between methods of one name. */
  static final class Typed {
    Class<?> type;
  }

  /** How well the values fit the types, or -1 when they do not. */
  static int fits(Class<?>[] types, Object[] values) {
    int sum = 0;
    for (int i = 0; i < types.length; i++) {
      Object one = values[i];
      Class<?> type = types[i];
      if (one instanceof Typed ? ((Typed) one).type == type : one != null && (type.isPrimitive()
          ? Array.get(Array.newInstance(type, 1), 0).getClass() == one.getClass() : one.getClass() == type))
        sum += 3;
      else if (type.isPrimitive() ? one instanceof Number && type != boolean.class
          : one == null || !(one instanceof Typed) && type.isInstance(one))
        sum++;
      else
        return -1;
    }
    return sum;
  }

  static Object fit(Object one, Class<?> type) {
    if (one instanceof Typed)
      return null;
    if (!(one instanceof Number) || !type.isPrimitive())
      return one;
    Number number = (Number) one;
    return type == int.class ? (Object) number.intValue() : type == byte.class ? (Object) number.byteValue()
        : type == short.class ? (Object) number.shortValue() : type == long.class ? (Object) number.longValue()
        : type == char.class ? (Object) (char) number.intValue() : type == float.class ? (Object) number.floatValue()
        : type == double.class ? (Object) number.doubleValue() : one;
  }

  /** The one that the values fit best, or null. */
  static Executable best(List<? extends Executable> some, Object[] values) {
    Executable found = null;
    int best = -1;
    for (Executable one : some) {
      int fits = fits(one.getParameterTypes(), values);
      if (fits > best) {
        best = fits;
        found = one;
      }
    }
    return found;
  }

  static Object[] all(Object[] values, Class<?>[] types) {
    Object[] given = new Object[values.length];
    for (int i = 0; i < given.length; i++)
      given[i] = fit(values[i], types[i]);
    return given;
  }

  /** {@code list}, {@code set}, {@code map} or {@code fill} of these values. */
  static Object collection(String name, Object[] all) {
    if (name.equals("fill"))
      return new ArrayList<Object>(Collections.nCopies(((Number) all[0]).intValue(), all[1]));
    if (name.equals("list"))
      return new ArrayList<Object>(Arrays.asList(all));
    if (name.equals("set"))
      return new LinkedHashSet<Object>(Arrays.asList(all));
    Map<Object, Object> map = new LinkedHashMap<>();
    for (int i = 0; i < all.length; i += 2)
      map.put(all[i], all[i + 1]);
    return map;
  }
}
