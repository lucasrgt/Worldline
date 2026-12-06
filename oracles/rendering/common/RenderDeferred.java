import java.util.ArrayList;
import java.util.List;

/**
 * Threads the client starts from a GUI action ({@code GuiConnecting} starts
 * {@code ThreadConnectToServer}). {@link RenderRewriter} turns those {@code Thread.start} calls
 * into {@link #start}; the probe runs each one on the main thread right after the action
 * returns, where the real thread would first be scheduled, so the result does not race a frame.
 */
public final class RenderDeferred {
  private static final List<Thread> PENDING = new ArrayList<>();

  private RenderDeferred() {
  }

  public static void start(Thread thread) {
    PENDING.add(thread);
  }

  static void drain() {
    while (!PENDING.isEmpty()) {
      PENDING.remove(0).run();
    }
  }
}
