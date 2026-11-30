import java.lang.reflect.Field;
import java.lang.reflect.Method;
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
 * wire bytes or game logic, enabling exact per-tick synchronization across TCP loopback.
 */
public final class WireNetCounter {
  private final Object networkManager;
  private final Object sendLock;
  private final List<Object> readQueue;
  private final List<Object> dataQueue;
  private final List<Object> chunkQueue;
  private final AtomicLong readCount;
  private final AtomicLong sentCount;
  private final Field runningField;
  private final Field serverTermField;
  private final Field termField;
  private final Method wakeMethod;

  private WireNetCounter(Object networkManager, Object sendLock, List<Object> readQueue,
      List<Object> dataQueue, List<Object> chunkQueue, AtomicLong readCount, AtomicLong sentCount,
      Field runningField, Field serverTermField, Field termField, Method wakeMethod) {
    this.networkManager = networkManager;
    this.sendLock = sendLock;
    this.readQueue = readQueue;
    this.dataQueue = dataQueue;
    this.chunkQueue = chunkQueue;
    this.readCount = readCount;
    this.sentCount = sentCount;
    this.runningField = runningField;
    this.serverTermField = serverTermField;
    this.termField = termField;
    this.wakeMethod = wakeMethod;
  }

  public static WireNetCounter attach(Object networkManager) throws Exception {
    Class<?> type = networkManager.getClass();
    Field lockField = field(type, "g");
    Field readField = field(type, "m");
    Field dataField = field(type, "n");
    Field chunkField = field(type, "o");
    Field running = field(type, "l");
    Field serverTerm = field(type, "q");
    Field term = field(type, "t");
    Method wake = type.getDeclaredMethod("a");
    wake.setAccessible(true);

    Object sendLock = lockField.get(networkManager);
    AtomicLong readCounter = new AtomicLong();
    AtomicLong sentCounter = new AtomicLong();
    List<Object> wrappedRead;
    List<Object> wrappedData;
    List<Object> wrappedChunk;
    synchronized (sendLock) {
      Collection<?> curRead = (Collection<?>) readField.get(networkManager);
      Collection<?> curData = (Collection<?>) dataField.get(networkManager);
      Collection<?> curChunk = (Collection<?>) chunkField.get(networkManager);
      readCounter.set(curRead.size());
      sentCounter.set(curData.size() + curChunk.size());
      wrappedRead = Collections.synchronizedList(
          new CountingList(new ArrayList<>(curRead), readCounter));
      wrappedData = Collections.synchronizedList(
          new CountingList(new ArrayList<>(curData), sentCounter));
      wrappedChunk = Collections.synchronizedList(
          new CountingList(new ArrayList<>(curChunk), sentCounter));
      readField.set(networkManager, wrappedRead);
      dataField.set(networkManager, wrappedData);
      chunkField.set(networkManager, wrappedChunk);
    }
    return new WireNetCounter(networkManager, sendLock, wrappedRead, wrappedData, wrappedChunk,
        readCounter, sentCounter, running, serverTerm, term, wake);
  }

  public void withSendLock(Runnable action) {
    synchronized (sendLock) {
      action.run();
    }
  }

  public long readCount() {
    return readCount.get();
  }

  public long sentCount() {
    return sentCount.get();
  }

  public boolean hasQueuedReads() {
    return !readQueue.isEmpty();
  }

  public boolean isSendClosed() {
    try {
      return !runningField.getBoolean(networkManager)
          || termField.getBoolean(networkManager);
    } catch (IllegalAccessException error) {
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

  public void wake() {
    try {
      wakeMethod.invoke(networkManager);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(error);
    }
  }

  public void awaitSendDrained(long timeoutMillis) {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
    while (System.nanoTime() < deadline) {
      if ((dataQueue.isEmpty() && chunkQueue.isEmpty()) || isSendClosed()) {
        wake();
        return;
      }
      wake();
      pause1ms();
    }
    throw new IllegalStateException("timed out draining NetworkManager send queues"
        + " (data=" + dataQueue.size() + ", chunk=" + chunkQueue.size() + ")");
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

  private static final class CountingList extends AbstractList<Object> {
    private final List<Object> delegate;
    private final AtomicLong counter;

    CountingList(List<Object> delegate, AtomicLong counter) {
      this.delegate = delegate;
      this.counter = counter;
    }

    @Override
    public Object get(int index) {
      return delegate.get(index);
    }

    @Override
    public int size() {
      return delegate.size();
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
      return delegate.remove(index);
    }
  }
}
