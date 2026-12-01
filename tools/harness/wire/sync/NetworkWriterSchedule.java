import java.io.IOException;

/**
 * When one Mojang NetworkWriterThread flushes and drains, decided on the thread that drives the
 * ticks. The wire oracle's {@code WireWriterModel} runs it over a real NetworkManager and its socket;
 * the server lockstep's connection stand-in runs it over its own send queues. Both get the same
 * schedule because this class is the only place that decides it.
 *
 * <p>The real loop is {@code while (sendPacket()); sleep(100); flush} on b1.7.3 and
 * {@code while (sendPacket()); flush; sleep(2)} on 1.2.5, and it ends once
 * {@code NetworkManager.isRunning} is false. {@code wakeThreads()} interrupts the sleep. Both sides
 * call it once per tick ({@code NetClientHandler.processReadPackets}, {@code NetworkListenThread}
 * and {@code NetworkManager.processReadPackets} on the server), so a b1.7.3 writer flushes at each
 * wake what it drained at the previous one: a one-tick delivery delay, and the
 * {@code field_20100_w} warm-up counts the {@code sendPacket} calls of those wakes. A b1.7.3 server
 * writer that nothing wakes (its handler has left the listener's lists, as after a kick) loops when
 * its 100 ms sleep ends, at the end of the second tick after its last loop. A 1.2.5 writer sends
 * within 2 ms, so it runs at each wake and 25 times (50 ms / 2 ms) after the tick. The schedule is
 * the one where the woken writer drains before the ticking thread queues more, and where wakes of
 * one tick, microseconds apart, find the interrupt still pending.
 */
final class NetworkWriterSchedule {
  /** b1.7.3 {@code sleep(100)} in 50 ms ticks. */
  static final int SLEEP_TICKS = 2;
  /** 1.2.5 writer loops per 50 ms tick ({@code sleep(2)}). */
  static final int LOOPS_PER_TICK = 25;
  /** {@code field_20100_w} after the one loop the real thread runs when it starts (50, minus one call). */
  static final int WARM_UP_AFTER_START = 49;
  /** {@code ThreadMonitorConnection} / {@code ThreadCloseConnection}: 2 s in 50 ms ticks. */
  static final int CLOSE_TIMER_TICKS = 40;

  /** The body of one writer loop, over whatever stands for the manager and its socket. */
  interface Loop {
    /** {@code NetworkManager.isRunning}: the real thread leaves its loop once this is false. */
    boolean running();

    /** The flush of the socket stream. */
    void flush() throws IOException;

    /** {@code while (sendPacket());} */
    void drain() throws IOException;
  }

  private final Loop loop;
  private final boolean sleepWriter;
  private final boolean server;
  private int epoch;
  private int wokenEpoch = -1;
  private boolean drainedAfterWake;
  private int idleTicks;

  /**
   * @param sleepWriter the b1.7.3 loop ({@code sleep(100)} before the flush), else the 1.2.5 loop
   * @param server a server-side writer, woken by the server thread
   */
  NetworkWriterSchedule(Loop loop, boolean sleepWriter, boolean server) {
    this.loop = loop;
    this.sleepWriter = sleepWriter;
    this.server = server;
  }

  /** Starts a tick of the driving thread: the next wake is a new wake. */
  void newTick() {
    epoch++;
  }

  /**
   * {@code wakeThreads()}. A client writer runs at the wake itself, in WorldClient.tick after
   * runTick has handled the tick's input and updateEntities (a free-running b1.7.3 client puts the
   * Packet13 echo of processReadPackets and the movement packet of the same tick on the wire 50 ms
   * apart); a b1.7.3 client then sleeps until the next wake, a 1.2.5 client loops on. A server
   * writer runs at {@link #endTick()}.
   */
  void wake() throws IOException {
    if (wokenEpoch != epoch) {
      wokenEpoch = epoch;
      drainedAfterWake = false;
      if (!server && sleepWriter) {
        cycle(true);
      }
    }
    if (!server && !sleepWriter) {
      cycle(false);
    }
  }

  /**
   * After the tick. A server writer woken in the tick runs here: it flushes and drains once the
   * server thread has also run onTick and the entity trackers, so one drain holds the whole tick
   * (free-running b1.7.3 recordings show the harvest BlockChange and the PlayerInstance
   * BlockChange of one dig alternating with the same tick's Statistic packets). An unwoken b1.7.3
   * server writer runs when its sleep ends. A 1.2.5 writer keeps looping until the next tick.
   */
  void endTick() throws IOException {
    if (sleepWriter) {
      if (!server) {
        return;
      }
      if (wokenEpoch == epoch && !drainedAfterWake) {
        drainedAfterWake = true;
        cycle(true);
      } else if (wokenEpoch != epoch && ++idleTicks >= SLEEP_TICKS) {
        cycle(true);
      }
      return;
    }
    for (int i = 0; i < LOOPS_PER_TICK; i++) {
      cycle(false);
    }
  }

  /** The 2 s close timer of serverShutdown / func_28142_c: wake the writer, then shut down. */
  void closeTimer(Runnable networkShutdown) throws IOException {
    cycle(true);
    networkShutdown.run();
  }

  /** One loop: flush then drain after a b1.7.3 sleep, drain then flush on 1.2.5. */
  private void cycle(boolean flushFirst) throws IOException {
    idleTicks = 0;
    if (!loop.running()) {
      return;
    }
    if (flushFirst) {
      loop.flush();
      loop.drain();
    } else {
      loop.drain();
      loop.flush();
    }
  }
}
