import java.util.Map;
import java.util.WeakHashMap;

/** Transfer the scheduled 2 s client close from the wall clock to its 40-tick driver. */
public final class WireCloseClock {
  private static final Map<Object, Boolean> scheduled = new WeakHashMap<>();

  static synchronized void attach(Object manager) {
    scheduled.put(manager, false);
  }

  public static void start(Thread timer, Object manager) {
    synchronized (WireCloseClock.class) {
      if (scheduled.containsKey(manager)) {
        scheduled.put(manager, true);
        return;
      }
    }
    timer.start();
  }

  static synchronized void requireScheduled(Object manager) {
    if (!Boolean.TRUE.equals(scheduled.remove(manager)))
      throw new IllegalStateException("modeled close reached before the game started its close timer");
  }

  private WireCloseClock() {}
}
