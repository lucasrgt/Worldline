import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Candidate faults that model what a translator or optimizer could change without touching game
 * logic: hash iteration order, identity-hash ties, table resizes, String hashing, list order, fused
 * or widened floating point, integer overflow, class initialization order, reference clearing,
 * comparator ties and exception text. Each prints one SENSITIVITY_EXERCISED witness, only when the
 * perturbation actually changes a value or an order. Single-shot faults (list swap, overflow,
 * stale table read, cleared reference, exception text) change one occurrence; the others keep
 * their rule for the whole run, as a changed implementation would.
 */
public final class AtlasLazuliHooks {
  private static final AtomicBoolean shot = new AtomicBoolean(), seen = new AtomicBoolean();
  private static volatile Set<Integer> primed;

  private AtlasLazuliHooks() {}

  private static void witness(String mutant, String detail) {
    if (seen.compareAndSet(false, true)) System.out.println("SENSITIVITY_EXERCISED " + mutant + " " + detail);
  }

  private static boolean fire(String mutant, String detail) {
    if (!shot.compareAndSet(false, true)) return false;
    witness(mutant, detail);
    return true;
  }

  /** Order modes: 0 reversed, 1 a 65536-bucket table, 2 every group of equal-hash elements reversed in place. */
  static List<Object> reorder(Collection<?> source, int mode) {
    List<Object> list = new ArrayList<Object>(source);
    if (list.size() < 2) return null;
    List<Object> out = new ArrayList<Object>(list);
    if (mode == 0) {
      Collections.reverse(out);
    } else if (mode == 1) {
      Set<Object> wide = new HashSet<Object>(1 << 16);
      wide.addAll(list);
      out = new ArrayList<Object>(wide);
    } else {
      Map<Integer, List<Integer>> ties = new HashMap<Integer, List<Integer>>();
      for (int i = 0; i < out.size(); i++) {
        Integer h = out.get(i).hashCode();
        List<Integer> at = ties.get(h);
        if (at == null) ties.put(h, at = new ArrayList<Integer>());
        at.add(i);
      }
      for (List<Integer> at : ties.values())
        for (int i = 0, j = at.size() - 1; i < j; i++, j--) Collections.swap(out, at.get(i), at.get(j));
    }
    for (int i = 0; i < out.size(); i++) if (out.get(i) != list.get(i)) return out;
    return null;
  }

  private static boolean hashed(Object c) {
    return c instanceof HashSet || c instanceof HashMap || c.getClass().getName().startsWith("java.util.HashMap$");
  }

  /** Replaces an iterator() call on a hash container with an iterator over the reordered elements (persistent). */
  public static Iterator<?> iter(Object source, String mutant, int mode) {
    final Collection<?> c = (Collection<?>) source;
    if (!hashed(c)) return c.iterator();
    final List<Object> order = reorder(c, mode);
    if (order == null) return c.iterator();
    witness(mutant, "mode " + mode + " reordered " + order.size() + " elements, first "
        + order.get(0).getClass().getSimpleName());
    return new Iterator<Object>() {
      private int next;
      public boolean hasNext() { return next < order.size(); }
      public Object next() { return order.get(next++); }
      public void remove() { c.remove(order.get(next - 1)); }
    };
  }

  /** Replaces a read of a hash set or map field with a copy in the reordered order (persistent). */
  public static Object view(Object value, String mutant, int mode) {
    if (value == null || !hashed(value)) return value;
    if (value instanceof Map) {
      Map<?, ?> map = (Map<?, ?>) value;
      List<Object> keys = reorder(map.keySet(), mode);
      if (keys == null) return value;
      witness(mutant, "mode " + mode + " reordered " + keys.size() + " keys");
      Map<Object, Object> copy = new LinkedHashMap<Object, Object>();
      for (Object key : keys) copy.put(key, map.get(key));
      return copy;
    }
    List<Object> order = reorder((Collection<?>) value, mode);
    if (order == null) return value;
    witness(mutant, "mode " + mode + " reordered " + order.size() + " elements");
    return new LinkedHashSet<Object>(order);
  }

  /** A String-keyed HashMap read as if String.hashCode were another function (persistent). */
  public static Object stringHash(Object value, String mutant) {
    if (!(value instanceof HashMap) || ((Map<?, ?>) value).size() < 2) return value;
    Map<?, ?> map = (Map<?, ?>) value;
    Map<Object, Object> alt = new HashMap<Object, Object>();
    for (Object key : map.keySet()) alt.put(new AltKey(String.valueOf(key)), key);
    Map<Object, Object> copy = new LinkedHashMap<Object, Object>();
    for (Object wrapped : alt.values()) copy.put(wrapped, map.get(wrapped));
    Iterator<?> a = map.keySet().iterator(), b = copy.keySet().iterator();
    while (a.hasNext()) {
      if (a.next() != b.next()) {
        witness(mutant, "String-keyed order changed for " + map.size() + " keys");
        return copy;
      }
    }
    return value;
  }

  private static final class AltKey {
    private final String s;
    AltKey(String s) { this.s = s; }
    @Override public int hashCode() {
      int h = 0;
      for (int i = s.length() - 1; i >= 0; i--) h = 37 * h + s.charAt(i);
      return h;
    }
    @Override public boolean equals(Object o) { return o instanceof AltKey && ((AltKey) o).s.equals(s); }
  }

  /** Exchanges the first two elements of a List field once (an entity list kept in another order). */
  public static void swapList(Object owner, String name, String mutant) {
    if (shot.get()) return;
    try {
      Field field = field(owner.getClass(), name);
      List<?> list = (List<?>) field.get(owner);
      if (list == null || list.size() < 2 || list.get(0) == list.get(1)) return;
      if (fire(mutant, name + " swapped " + list.get(0).getClass().getSimpleName() + " and "
          + list.get(1).getClass().getSimpleName() + " of " + list.size())) Collections.swap(list, 0, 1);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  static Field field(Class<?> type, String name) throws NoSuchFieldException {
    for (Class<?> c = type; c != null; c = c.getSuperclass())
      try {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
      } catch (NoSuchFieldException next) {
        // keep looking in the superclass
      }
    throw new NoSuchFieldException(name);
  }

  /** x + a*b with one rounding (a fused multiply-add), persistent. */
  public static double fma(double x, double a, double b, String mutant) {
    double fused = fused(a, b, x), plain = a * b + x;
    if (Double.doubleToRawLongBits(fused) != Double.doubleToRawLongBits(plain))
      witness(mutant, "fused " + Double.toHexString(plain) + " -> " + Double.toHexString(fused));
    return fused;
  }

  /** Math.fma where the running JDK has it (9+), else the exact sum rounded once by BigDecimal. */
  private static double fused(double a, double b, double x) {
    try {
      return (Double) Math.class.getMethod("fma", double.class, double.class, double.class).invoke(null, a, b, x);
    } catch (ReflectiveOperationException e) {
      if (Double.isNaN(a) || Double.isNaN(b) || Double.isNaN(x) || Double.isInfinite(a) || Double.isInfinite(b)
          || Double.isInfinite(x)) return a * b + x;
      return new java.math.BigDecimal(a).multiply(new java.math.BigDecimal(b)).add(new java.math.BigDecimal(x))
          .doubleValue();
    }
  }

  /** x + a*b in float evaluated in double and rounded once (non-strict excess precision), persistent. */
  public static float widen(float x, float a, float b, String mutant) {
    float wide = (float) ((double) a * (double) b + (double) x), plain = a * b + x;
    if (Float.floatToRawIntBits(wide) != Float.floatToRawIntBits(plain))
      witness(mutant, "widened " + Float.toHexString(plain) + " -> " + Float.toHexString(wide));
    return wide;
  }

  /** One int multiplication that saturates instead of wrapping. */
  public static int mul(int a, int b, String mutant) {
    long wide = (long) a * (long) b;
    if (wide == (int) wide || shot.get()) return a * b;
    int sat = wide > 0 ? Integer.MAX_VALUE : Integer.MIN_VALUE;
    return fire(mutant, a + "*" + b + " saturated to " + sat) ? sat : a * b;
  }

  /** One long multiplication that saturates instead of wrapping. */
  public static long lmul(long a, long b, String mutant) {
    long lo = a * b;
    try {
      Math.multiplyExact(a, b);
      return lo;
    } catch (ArithmeticException overflow) {
      if (shot.get()) return lo;
    }
    long sat = (a < 0) != (b < 0) ? Long.MIN_VALUE : Long.MAX_VALUE;
    return fire(mutant, a + "*" + b + " saturated") ? sat : lo;
  }

  /** Initializes a class early from inside another class's initializer, recording which ids exist. */
  public static void eagerInit(Class<?> anchor, String name, String array) {
    try {
      Object[] table = (Object[]) field(anchor, array).get(null);
      Set<Integer> ids = new HashSet<Integer>();
      for (int i = 0; i < table.length; i++) if (table[i] != null) ids.add(i);
      primed = ids;
      Class.forName(name, true, anchor.getClassLoader());
      System.out.println("SENSITIVITY_PRIMED " + name + " initialized with " + ids.size() + " ids registered");
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Witness for eagerInit: a loaded chunk holds an id the partially initialized map did not know. */
  public static void eagerUse(Object chunk, String mutant) {
    if (primed == null || seen.get()) return;
    try {
      byte[] blocks = (byte[]) field(chunk.getClass(), "blocks").get(chunk);
      for (byte b : blocks) {
        int id = b & 255;
        if (id != 0 && !primed.contains(id)) {
          witness(mutant, "chunk sanitizer saw block id " + id + " registered after its early init");
          return;
        }
      }
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  /** One read of a static table before its initializer filled it: the default value 0. */
  public static float stale(float value, String mutant) {
    return value != 0.0F && !shot.get() && fire(mutant, "table read " + value + " -> 0.0 before init") ? 0.0F : value;
  }

  /** One soft or weak reference found cleared, as a collection at that moment would leave it. */
  public static Object cleared(Object referent, String mutant) {
    return referent != null && !shot.get() && fire(mutant, "cleared reference to "
        + referent.getClass().getSimpleName()) ? null : referent;
  }

  /** Comparator ties on equal times broken the other way (persistent). */
  public static int tie(int result, long t1, long t2, long id1, long id2, String mutant) {
    if (t1 != t2 || id1 == id2 || result == 0) return result;
    witness(mutant, "equal time " + t1 + " entries " + id1 + "/" + id2 + " order inverted");
    return -result;
  }

  /** One exception text rendered differently (message dropped, or a synthetic one added). */
  public static String text(Object throwable, String mutant) {
    String plain = String.valueOf(throwable);
    if (!(throwable instanceof Throwable) || shot.get()) return plain;
    Throwable t = (Throwable) throwable;
    String other = t.getMessage() == null ? t.getClass().getName() + ": null" : t.getClass().getName();
    return fire(mutant, "exception text '" + plain + "' -> '" + other + "'") ? other : plain;
  }

  /** StringBuilder.append(Object) that renders a throwable argument as {@link #text} renders it. */
  public static StringBuilder append(StringBuilder sb, Object value, String mutant) {
    return sb.append(value instanceof Throwable ? text(value, mutant) : String.valueOf(value));
  }

  /** printStackTrace with the first line rendered as {@link #text} renders it. */
  public static void trace(Throwable t, PrintWriter out, String mutant) {
    String first = text(t, mutant);
    if (first.equals(String.valueOf(t))) {
      t.printStackTrace(out);
      return;
    }
    out.println(first);
    for (StackTraceElement e : t.getStackTrace()) out.println("\tat " + e);
    if (t.getCause() != null) t.getCause().printStackTrace(out);
  }
}
