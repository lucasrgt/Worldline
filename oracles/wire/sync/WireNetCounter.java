import java.lang.reflect.Field;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Reflection-based packet-count observer attached to a Mojang {@code NetworkManager} ({@code jl},
 * {@code qq}, {@code pf}, or {@code lg}) before the first wire byte is sent. Wraps {@code m}
 * (read queue), {@code n} (data send queue), and {@code o} (chunk send queue) without altering
 * wire bytes or game logic. In lockstep runs it also installs {@link WireWriterModel}, which
 * sends on the writer thread's real schedule; {@link #delivered()} counts the packets that have
 * reached the socket.
 */
public final class WireNetCounter {
  private final Object networkManager;
  private final List<Object> readQueue;
  private final AtomicLong readCount;
  private final Field runningField;
  private final Field serverTermField;
  private final Field termField;
  private final WireNetNames names;
  private WireWriterModel model;

  private WireNetCounter(Object networkManager, List<Object> readQueue, AtomicLong readCount,
      Field runningField, Field serverTermField, Field termField, WireNetNames names) {
    this.networkManager = networkManager;
    this.names = names;
    this.readQueue = readQueue;
    this.readCount = readCount;
    this.runningField = runningField;
    this.serverTermField = serverTermField;
    this.termField = termField;
  }

  /** Counts packets only: the real writer thread keeps its own schedule (free-running runs). */
  public static WireNetCounter observe(Object networkManager) throws Exception {
    return attach(networkManager, false);
  }

  /** Counts packets and replaces the writer thread's schedule by {@link WireWriterModel}. */
  public static WireNetCounter attach(Object networkManager) throws Exception {
    return attach(networkManager, true);
  }

  private static WireNetCounter attach(Object networkManager, boolean modeled) throws Exception {
    Class<?> type = networkManager.getClass();
    WireNetNames names = WireNetNames.of(type);
    Field lockField = field(type, names.sendLock());
    Field readField = field(type, names.readQueue());
    Field dataField = field(type, names.dataQueue());
    Field chunkField = field(type, names.chunkQueue());
    Object sendLock = lockField.get(networkManager);
    AtomicLong readCounter = new AtomicLong();
    WireNetCounter counter;
    synchronized (sendLock) {
      Collection<?> curRead = (Collection<?>) readField.get(networkManager);
      Collection<?> curData = (Collection<?>) dataField.get(networkManager);
      Collection<?> curChunk = (Collection<?>) chunkField.get(networkManager);
      if (!curData.isEmpty() || !curChunk.isEmpty()) {
        throw new IllegalStateException("NetworkManager queued packets before attach");
      }
      readCounter.set(curRead.size());
      List<Object> wrappedRead = Collections.synchronizedList(
          new CountingList(new ArrayList<>(curRead), readCounter, null));
      counter = new WireNetCounter(networkManager, wrappedRead, readCounter,
          field(type, names.running()), field(type, names.serverTerminating()),
          field(type, names.terminating()), names);
      readField.set(networkManager, wrappedRead);
      dataField.set(networkManager, Collections.synchronizedList(
          new CountingList(new ArrayList<>(), new AtomicLong(), counter)));
      chunkField.set(networkManager, Collections.synchronizedList(
          new CountingList(new ArrayList<>(), new AtomicLong(), counter)));
    }
    if (modeled) {
      counter.model = WireWriterModel.attach(networkManager);
      if (type.getName().equals("pf")) WireCloseClock.attach(networkManager);
    }
    return counter;
  }

  public boolean isModeled() {
    return model != null;
  }

  /** Called before each tick of the driving thread. */
  public void newTick() {
    if (model != null) {
      model.newTick();
    }
  }

  /** Called after each tick of the driving thread. */
  public void endTick() {
    if (model != null) {
      try {
        model.endTick();
      } catch (java.io.IOException error) {
        throw new IllegalStateException(error);
      }
    }
  }

  /** The close timer of serverShutdown: one more wake, then networkShutdown("disconnect.closed"). */
  public void closeTimer() {
    if (model == null) {
      return;
    }
    if (!isRunning()) {
      // the server closed first (1.2.5 flushes the quit at once): the reader saw end of stream
      if ("disconnect.closed".equals(terminationReason())) {
        throw new IllegalStateException("the game's 2 s close timer ran before the modeled ticks");
      }
      return;
    }
    try {
      if (networkManager.getClass().getName().equals("pf")) WireCloseClock.requireScheduled(networkManager);
      java.lang.reflect.Method shutdown =
          networkManager.getClass().getMethod(names.shutdown(), String.class, Object[].class);
      model.closeTimer(() -> {
        try {
          shutdown.invoke(networkManager, "disconnect.closed", new Object[0]);
        } catch (ReflectiveOperationException error) {
          throw new IllegalStateException(error);
        }
      });
    } catch (ReflectiveOperationException | java.io.IOException error) {
      throw new IllegalStateException(error);
    }
  }

  /** Runs {@code action} at the input point of the next tick (now when free-running). */
  public void onInput(Runnable action) {
    if (model == null) {
      action.run();
    } else {
      model.onInput(action);
    }
  }

  /**
   * The input point: where PlayerControllerMP.updateController ends, before runTick handles input.
   * The session's hook calls it; packets are processed and the writer woken later, in
   * WorldClient.tick.
   */
  public void runInput() {
    if (model != null) {
      model.runInput();
    }
  }

  public boolean inputPending() {
    return model != null && model.inputPending();
  }

  /** Packets sent by this side that have reached the socket. */
  public long delivered() {
    return model == null ? -1L : model.delivered();
  }

  public long readCount() {
    return readCount.get();
  }

  public boolean hasQueuedReads() {
    return !readQueue.isEmpty();
  }

  public boolean isRunning() {
    try {
      return runningField.getBoolean(networkManager);
    } catch (IllegalAccessException error) {
      throw new IllegalStateException(error);
    }
  }

  private String terminationReason() {
    try {
      Field reason = networkManager.getClass().getDeclaredField(names.reason());
      reason.setAccessible(true);
      return (String) reason.get(networkManager);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(error);
    }
  }

  public boolean isTerminated() {
    try {
      return !runningField.getBoolean(networkManager)
          || serverTermField.getBoolean(networkManager)
          || termField.getBoolean(networkManager);
    } catch (IllegalAccessException error) {
      throw new IllegalStateException(error);
    }
  }

  private boolean hidden() {
    return model != null && model.isRealWriter(Thread.currentThread());
  }

  private void dequeued() {
    if (model != null) {
      model.onDequeue();
    }
  }

  public void awaitRead(long expectedCount, long timeoutMillis) {
    if (expectedCount < 0) {
      return;
    }
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
    long termSince = -1L;
    while (System.nanoTime() < deadline) {
      if (readCount.get() >= expectedCount) {
        return;
      }
      if (isTerminated()) {
        long now = System.nanoTime();
        if (termSince < 0L) {
          termSince = now;
        } else if (now - termSince > TimeUnit.MILLISECONDS.toNanos(25)) {
          return;
        }
      }
      pause1ms();
    }
    throw new IllegalStateException("timed out waiting for readCount=" + expectedCount
        + " (actual=" + readCount.get() + ", terminated=" + isTerminated() + ")");
  }

  private static void pause1ms() {
    try {
      BoundedSleep.millis(1);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted waiting for network barrier", interrupted);
    }
  }

  private static Field field(Class<?> type, String name) throws NoSuchFieldException {
    Field f = type.getDeclaredField(name);
    f.setAccessible(true);
    return f;
  }

  /** A send queue hides its packets from the parked real writer thread. */
  private static final class CountingList extends AbstractList<Object> {
    private final List<Object> delegate;
    private final AtomicLong counter;
    private final WireNetCounter owner;

    CountingList(List<Object> delegate, AtomicLong counter, WireNetCounter owner) {
      this.delegate = delegate;
      this.counter = counter;
      this.owner = owner;
    }

    @Override
    public Object get(int index) {
      return delegate.get(index);
    }

    @Override
    public int size() {
      return owner != null && owner.hidden() ? 0 : delegate.size();
    }

    @Override
    public boolean add(Object element) {
      boolean added = delegate.add(element);
      if (added) {
        counter.incrementAndGet();
      }
      return added;
    }

    @Override
    public void add(int index, Object element) {
      delegate.add(index, element);
      counter.incrementAndGet();
    }

    @Override
    public Object set(int index, Object element) {
      return delegate.set(index, element);
    }

    @Override
    public Object remove(int index) {
      if (owner != null) {
        owner.dequeued();
      }
      return delegate.remove(index);
    }
  }
}
