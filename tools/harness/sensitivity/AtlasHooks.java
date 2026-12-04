import java.lang.reflect.Field;
import java.util.Collection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.SortedSet;
import java.util.concurrent.atomic.AtomicBoolean;

/** Single-shot candidate fault hooks with independent activation witnesses across all domains. */
public final class AtlasHooks {
  private static final AtomicBoolean active = new AtomicBoolean();
  private static final Set<Object> swapped = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
  private static volatile boolean inTick;

  static boolean take(String mutant, String detail) {
    if (isPersistent(mutant)) {
      if (active.compareAndSet(false, true)) {
        System.out.println("SENSITIVITY_EXERCISED " + mutant + " " + detail);
      }
      return true;
    }
    if (!active.compareAndSet(false, true)) return false;
    System.out.println("SENSITIVITY_EXERCISED " + mutant + " " + detail);
    return true;
  }

  static boolean isPersistent(String mutant) {
    if (mutant.endsWith("-rng") || mutant.endsWith("-order") || mutant.endsWith("-delay")
        || mutant.endsWith("-tick") || mutant.endsWith("-sound")) {
      return mutant.equals("census-burn-tick") || mutant.equals("census-drop-rng")
          || mutant.equals("save125-key-order");
    }
    return mutant.startsWith("render-") || mutant.startsWith("census-")
        || mutant.startsWith("proto-") || mutant.startsWith("proto125-")
        || mutant.endsWith("-drop-block-meta") || mutant.endsWith("-drop-block-type")
        || mutant.endsWith("-mob-rot") || mutant.endsWith("-player-ping")
        || mutant.equals("save125-time") || mutant.endsWith("-last-played")
        || mutant.equals("cli125-pitch") || mutant.equals("save125-swap-spawn-xy")
        || mutant.equals("terrain125-lake-material") || mutant.equals("terrain125-tree-height");
  }

  static boolean blocked(String mutant) {
    return !isPersistent(mutant) && active.get();
  }

  static boolean isActive() {
    return active.get();
  }

  public static void beginTick() {
    inTick = true;
  }

  public static void endTick() {
    inTick = false;
  }

  static boolean ticking() {
    return inTick;
  }

  public static int integer(int original, String mutant, int mode) {
    if (blocked(mutant)) return original;
    int changed = mode == 0 ? original + 1
        : mode == 1 ? original - 1
        : mode == 2 ? 0
        : mode == 3 ? -original
        : mode == 4 ? (original == 9 ? 11 : original == 11 ? 9 : original)
        : mode == 5 ? (original == 2 ? 3 : original)
        : original ^ 1;
    return changed != original && take(mutant, original + " -> " + changed) ? changed : original;
  }

  public static int integerNonZero(int original, String mutant, int mode) {
    if (original == 0 || blocked(mutant)) return original;
    return integer(original, mutant, mode);
  }

  public static long wide(long value, String mutant, int mode) {
    if (blocked(mutant)) return value;
    long changed = mode == 0 ? value + 1L : mode == 1 ? value ^ 16L : value + 1000L;
    return changed != value && take(mutant, value + " -> " + changed) ? changed : value;
  }

  public static float flt(float value, String mutant, int mode) {
    if (blocked(mutant) || !Float.isFinite(value)) return value;
    float changed = mode == 0 ? value + 5.0F
        : mode == 1 ? value + 1.0F
        : mode == 2 ? (value == 0.0F ? 0.0F : value * 0.5F)
        : value + 0.5F;
    return Float.floatToRawIntBits(changed) != Float.floatToRawIntBits(value)
        && take(mutant, value + " -> " + changed) ? changed : value;
  }

  public static double dbl(double value, String mutant, int mode) {
    if (blocked(mutant) || value == 0.0D) return value;
    double changed = mode == 0 ? value * 0.5D : value + 0.25D;
    return take(mutant, value + " -> " + changed) ? changed : value;
  }

  public static boolean flip(boolean value, String mutant) {
    if (blocked(mutant)) return value;
    boolean changed = !value;
    return take(mutant, value + " -> " + changed) ? changed : value;
  }

  public static int extraRng(Random random, int bound, String mutant) {
    if (!blocked(mutant) && take(mutant, "extra Random.nextInt before bound " + bound)) {
      random.nextInt();
    }
    return random.nextInt(bound);
  }

  public static float extraRngF(Random random, String mutant) {
    if (!blocked(mutant) && take(mutant, "extra Random.nextInt before nextFloat")) {
      random.nextInt();
    }
    return random.nextFloat();
  }

  public static void swapDoubleFields(Object target, String a, String b, String mutant) {
    if (blocked(mutant) || target == null) return;
    if (mutant.startsWith("cli") && !target.getClass().getSimpleName().contains("Player")) return;
    try {
      Field fa = findField(target.getClass(), a);
      Field fb = findField(target.getClass(), b);
      double va = fa.getDouble(target);
      double vb = fb.getDouble(target);
      if (Double.doubleToRawLongBits(va) != Double.doubleToRawLongBits(vb)
          && take(mutant, "swapped " + a + "=" + va + " and " + b + "=" + vb)) {
        fa.setDouble(target, vb);
        fb.setDouble(target, va);
      }
    } catch (ReflectiveOperationException failure) {
      throw new IllegalStateException(failure);
    }
  }

  public static void swapIntFields(Object target, String a, String b, String mutant) {
    if (blocked(mutant) || target == null) return;
    if (mutant.equals("save125-swap-spawn-xy") && !swapped.add(target)) return;
    try {
      Field fa = findField(target.getClass(), a);
      Field fb = findField(target.getClass(), b);
      int va = fa.getInt(target);
      int vb = fb.getInt(target);
      if (va != vb && take(mutant, "swapped " + a + "=" + va + " and " + b + "=" + vb)) {
        fa.setInt(target, vb);
        fb.setInt(target, va);
      }
    } catch (ReflectiveOperationException failure) {
      throw new IllegalStateException(failure);
    }
  }

  public static void swapFloatFields(Object target, String a, String b, String mutant) {
    if (blocked(mutant) || target == null) return;
    try {
      Field fa = findField(target.getClass(), a);
      Field fb = findField(target.getClass(), b);
      float va = fa.getFloat(target);
      float vb = fb.getFloat(target);
      if (Float.floatToRawIntBits(va) != Float.floatToRawIntBits(vb)
          && take(mutant, "swapped " + a + "=" + va + " and " + b + "=" + vb)) {
        fa.setFloat(target, vb);
        fb.setFloat(target, va);
      }
    } catch (ReflectiveOperationException failure) {
      throw new IllegalStateException(failure);
    }
  }

  public static byte nbtByte(byte value, String key, String want, String mutant) {
    if (!blocked(mutant) && want.equals(key) && value > 0
        && take(mutant, key + " " + value + " -> " + (value - 1))) {
      return (byte) (value - 1);
    }
    return value;
  }

  public static long nbtLong(long value, String key, String want, String mutant) {
    if (!blocked(mutant) && want.equals(key)) {
      long changed = "LastPlayed".equals(want) ? value + 1000L : value + 1L;
      if (take(mutant, key + " " + value + " -> " + changed)) return changed;
    }
    return value;
  }

  public static byte[] anvilBiomes(byte[] data, String key, String mutant) {
    if (!active.get() && "Biomes".equals(key) && data != null && data.length == 256
        && take(mutant, "flipped Biomes[0] from " + (data[0] & 255) + " to " + ((data[0] ^ 1) & 255))) {
      byte[] copy = data.clone();
      copy[0] = (byte) (copy[0] ^ 1);
      return copy;
    }
    return data;
  }

  public static Iterator<?> nbtKeys(Collection<?> values, String mutant) {
    if (values.size() < 2 || blocked(mutant)) return values.iterator();
    ArrayList<Object> order = new ArrayList<Object>(values);
    if (take(mutant, "swapped first two tags of compound size " + order.size())) {
      Collections.swap(order, 0, 1);
    }
    return order.iterator();
  }

  public static float roundedFloat(float value, String mutant) {
    if (!active.get() && Float.isFinite(value)) {
      float lower = CatalogHooks.binary16(value);
      if (Float.isFinite(lower) && Float.floatToRawIntBits(lower) != Float.floatToRawIntBits(value)
          && take(mutant, "rounded " + Float.toHexString(value) + " -> " + Float.toHexString(lower))) {
        return lower;
      }
    }
    return value;
  }

  public static Object nextTick(SortedSet<?> ticks, Object first, long now, String mutant)
      throws ReflectiveOperationException {
    if (active.get() || ticks.size() < 2) return first;
    Iterator<?> order = ticks.iterator();
    order.next();
    Object second = order.next();
    Field time = first.getClass().getField("scheduledTime");
    if (time.getLong(first) == time.getLong(second) && time.getLong(second) <= now
        && take(mutant, "swapped two due ticks at world time " + now)) {
      return second;
    }
    return first;
  }

  public static void delayTick(Object tick, String mutant) throws ReflectiveOperationException {
    if (active.get()) return;
    Field time = tick.getClass().getField("scheduledTime");
    long original = time.getLong(tick);
    if (take(mutant, "delayed scheduledTime " + original + " -> " + (original + 1L))) {
      time.setLong(tick, original + 1L);
    }
  }

  public static boolean enqueueSwap(List<Object> queue, Object packet, String mutant) {
    boolean added = queue.add(packet);
    int last = queue.size() - 1;
    if (!active.get() && added && last > 0 && queue.get(last - 1).getClass() == packet.getClass()
        && queue.get(last - 1) != packet
        && take(mutant, "swapped two queued " + packet.getClass().getSimpleName() + " packets")) {
      Collections.swap(queue, last - 1, last);
    }
    return added;
  }

  static Field findField(Class<?> type, String name) throws NoSuchFieldException {
    for (Class<?> cur = type; cur != null; cur = cur.getSuperclass()) {
      try {
        Field f = cur.getDeclaredField(name);
        f.setAccessible(true);
        return f;
      } catch (NoSuchFieldException ignored) {
      }
    }
    throw new NoSuchFieldException(type.getName() + "." + name);
  }

  private AtlasHooks() {}
}
