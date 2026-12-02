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

  /**
   * Fails when the game reached the modeled close without starting its timer. Only the wire launcher rewrites the
   * timer site (it sets worldline.wire.closeSite); other drivers, such as the client's connect mode, close the
   * connection through their own path and are not checked.
   */
  static synchronized void requireScheduled(Object manager) {
    boolean scheduledByGame = Boolean.TRUE.equals(scheduled.remove(manager));
    if (Boolean.getBoolean("worldline.wire.closeSite") && !scheduledByGame)
      throw new IllegalStateException("modeled close reached before the game started its close timer");
  }

  private WireCloseClock() {}
}
