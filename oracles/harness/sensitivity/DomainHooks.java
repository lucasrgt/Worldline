import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/** Effects and activation receipts for the additional diagnostic game boundaries. */
public final class DomainHooks {
  private static final AtomicBoolean active = new AtomicBoolean();

  private static boolean take(String name, String detail) {
    if (!active.compareAndSet(false, true)) return false;
    System.out.println("SENSITIVITY_EXERCISED " + name + " " + detail);
    return true;
  }

  public static int integer(int original, String name) {
    if (active.get()) return original;
    int changed = name.equals("client-wheel") ? -original
        : name.equals("wire-spawn-y") || name.equals("wire-health") || name.equals("terrain-ore-size")
            ? original - 1
        : name.equals("terrain-lake-material") ? (original == 9 ? 11 : original == 11 ? 9 : original)
        : name.equals("terrain-surface") ? (original == 2 ? 3 : original)
        : original + 1;
    return changed != original && take(name, original + " -> " + changed) ? changed : original;
  }

  public static long wide(long value, String name) {
    if (active.get()) return value;
    long changed = name.equals("terrain-cave-seed") ? value ^ 16L : value + 1L;
    return take(name, value + " -> " + changed) ? changed : value;
  }

  public static int stackCount(int count, String key, String name) {
    if (!active.get() && key.equals("Count") && count > 0 && take(name, "Count " + count + " -> " + (count - 1)))
      return count - 1;
    return count;
  }

  public static long timeTag(long time, String key, String name) {
    return key.equals("Time") ? wide(time, name) : time;
  }

  public static Iterator<?> keys(Collection<?> values, String name) {
    if (values.size() < 2 || active.get()) return values.iterator();
    ArrayList<Object> order = new ArrayList<Object>(values);
    if (take(name, "swapped the first two tags of compound size " + order.size())) Collections.swap(order, 0, 1);
    return order.iterator();
  }

  public static double jump(double velocity, String name) {
    if (velocity == 0 || active.get()) return velocity;
    return take(name, velocity + " -> " + velocity / 2) ? velocity / 2 : velocity;
  }

  public static float pitch(float value, String name) {
    if (value == 0 || active.get()) return value;
    return take(name, value + " -> " + value / 2) ? value / 2 : value;
  }

  public static int draw(Random random, int bound, String name) {
    if (!active.get() && take(name, "extra population draw before bound " + bound)) random.nextInt();
    return random.nextInt(bound);
  }

  private DomainHooks() {}
}
