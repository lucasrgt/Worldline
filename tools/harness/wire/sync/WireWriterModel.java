import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Runs the work of one Mojang NetworkWriterThread at the points where the real thread runs it,
 * on the thread that drives the game's ticks, so the bytes and their timing are one schedule the
 * real game has instead of one picked by the OS scheduler. {@link NetworkWriterSchedule} decides
 * when the loop flushes and drains; the server lockstep's connection stand-in shares it.
 *
 * <p>The game's own {@code sendPacket} and {@code Packet.writePacket} write the bytes into a JDK
 * {@code BufferedOutputStream} of the game's size (5120), so overflow flushes are the real ones.
 * The real writer thread is parked at its first flush and never sends.
 */
public final class WireWriterModel {
  static final int B173_SLEEP = 100;
  private final Object manager;
  private final Method sendPacket;
  private final Gate gate;
  private final Wire wire;
  private final DataOutputStream out;
  private final NetworkWriterSchedule schedule;
  private final List<Long> starts = new ArrayList<>();
  private Thread driver;
  private int complete;
  private Runnable input;
  boolean inputAtWake = true;

  private WireWriterModel(Object manager, Method sendPacket, Gate gate, Wire wire,
      DataOutputStream out, boolean sleepWriter, boolean server) {
    this.manager = manager;
    this.sendPacket = sendPacket;
    this.gate = gate;
    this.wire = wire;
    this.out = out;
    this.schedule = new NetworkWriterSchedule(new NetworkWriterSchedule.Loop() {
      @Override
      public boolean running() {
        return !gate.closed();
      }

      @Override
      public void flush() throws IOException {
        WireWriterModel.this.flush();
      }

      @Override
      public void drain() {
        WireWriterModel.this.drain();
      }
    }, sleepWriter, server);
  }

  /** NetworkManager fields k (socketOutputStream), r (writeThread), h (socket), y (warm-up). */
  static WireWriterModel attach(Object manager) throws Exception {
    Class<?> type = manager.getClass();
    boolean sleepWriter = "jl".equals(type.getName()) || "pf".equals(type.getName());
    String send = switch (type.getName()) {
      case "jl" -> "f";
      case "qq" -> "g";
      case "pf", "lg" -> "d";
      default -> throw new IllegalStateException("unknown NetworkManager " + type.getName());
    };
    Method sendPacket = type.getDeclaredMethod(send);
    sendPacket.setAccessible(true);
    Field streamField = field(type, "k");
    Field writerField = field(type, "r");
    Thread realWriter = (Thread) writerField.get(manager);
    Socket socket = (Socket) field(type, "h").get(manager);
    Wire wire = new Wire(socket.getOutputStream());
    Gate gate = new Gate(wire, realWriter);
    DataOutputStream out = new DataOutputStream(gate);
    streamField.set(manager, out);
    boolean server = "jl".equals(type.getName()) || "qq".equals(type.getName());
    WireWriterModel model = new WireWriterModel(manager, sendPacket, gate, wire, out,
        sleepWriter, server);
    writerField.set(manager, model.new WakeHook());
    gate.awaitParked(sleepWriter ? 4L * B173_SLEEP : 200L);
    // the real thread ran its first loop at start; from here on only the model calls sendPacket
    field(type, "y").setInt(manager, NetworkWriterSchedule.WARM_UP_AFTER_START);
    return model;
  }

  /** Starts a tick of the driving thread: the next wake is a new wake. */
  synchronized void newTick() {
    if (driver == null) {
      driver = Thread.currentThread();
    }
    schedule.newTick();
  }

  /** After the tick: {@link NetworkWriterSchedule#endTick()}. */
  synchronized void endTick() throws IOException {
    schedule.endTick();
  }

  /**
   * wakeThreads() from the driving thread: {@link NetworkWriterSchedule#wake()}, then the scripted
   * input when it runs at the wake.
   */
  synchronized void wake() throws IOException {
    if (Thread.currentThread() != driver) {
      // NetworkMasterThread / ThreadCloseConnection timers: the session models them itself
      return;
    }
    schedule.wake();
    if (inputAtWake) {
      runInput();
    }
  }

  synchronized void runInput() {
    Runnable pending = input;
    input = null;
    if (pending != null) {
      pending.run();
    }
  }

  /**
   * Runs a scripted input in the next tick right after PlayerControllerMP.updateController: where
   * runTick handles mouse, keyboard and screen input. On b1.7.3 updateController ends with
   * processReadPackets, whose wake runs it.
   */
  synchronized void onInput(Runnable action) {
    if (input != null) {
      throw new IllegalStateException("two scripted inputs in one tick");
    }
    input = action;
  }

  synchronized boolean inputPending() {
    return input != null;
  }

  /** The 2 s close timer of serverShutdown / func_28142_c: wake the writer, then shut down. */
  synchronized void closeTimer(Runnable networkShutdown) throws IOException {
    schedule.closeTimer(networkShutdown);
  }

  /** NetworkWriterThread's flush: an IOException is the game's network error unless terminating. */
  private void flush() throws IOException {
    try {
      gate.realFlush();
    } catch (IOException error) {
      try {
        Field terminating = field(manager.getClass(), "t");
        if (!terminating.getBoolean(manager)) {
          Method onError = manager.getClass().getDeclaredMethod("a", Exception.class);
          onError.setAccessible(true);
          onError.invoke(manager, error);
        }
      } catch (ReflectiveOperationException reflection) {
        throw new IllegalStateException(reflection);
      }
    }
  }

  private void drain() {
    try {
      while (Boolean.TRUE.equals(sendPacket.invoke(manager))) {
        // NetworkManager.sendPacket sends at most one data and one chunk packet per call
      }
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(error);
    }
  }

  /** A queue wrapper reports each packet the game's sendPacket removes, before it is written. */
  void onDequeue() {
    starts.add((long) out.size());
  }

  /** Packets whose last byte has reached the socket. */
  synchronized int delivered() {
    long onWire = wire.count;
    while (complete < starts.size()) {
      long end = complete + 1 < starts.size() ? starts.get(complete + 1) : out.size();
      if (end > onWire) {
        break;
      }
      complete++;
    }
    return complete;
  }

  boolean isRealWriter(Thread thread) {
    return thread == gate.realWriter;
  }

  private static Field field(Class<?> type, String name) throws NoSuchFieldException {
    Field f = type.getDeclaredField(name);
    f.setAccessible(true);
    return f;
  }

  /** Stands in for the writeThread field: wakeThreads() interrupts it. Never started. */
  private final class WakeHook extends Thread {
    WakeHook() {
      super("wire-writer-model");
      setDaemon(true);
    }

    @Override
    public void interrupt() {
      try {
        wake();
      } catch (IOException error) {
        throw new IllegalStateException(error);
      }
    }
  }

  /** Counts the bytes that reached the socket. */
  private static final class Wire extends FilterOutputStream {
    volatile long count;

    Wire(OutputStream socket) {
      super(socket);
    }

    @Override
    public void write(int b) throws IOException {
      out.write(b);
      count++;
    }

    @Override
    public void write(byte[] b, int off, int len) throws IOException {
      out.write(b, off, len);
      count += len;
    }
  }

  /** The game's 5120-byte buffer; parks the real writer thread at its flush until close. */
  private static final class Gate extends BufferedOutputStream {
    private final Thread realWriter;
    private boolean parked;
    private boolean closed;

    Gate(OutputStream wire, Thread realWriter) {
      super(wire, 5120);
      this.realWriter = realWriter;
    }

    @Override
    public void flush() throws IOException {
      if (Thread.currentThread() == realWriter) {
        synchronized (this) {
          parked = true;
          notifyAll();
          while (!closed) {
            try {
              wait();
            } catch (InterruptedException interrupted) {
              // the game interrupts only the model's stand-in, never this thread
            }
          }
        }
        return;
      }
      realFlush();
    }

    void realFlush() throws IOException {
      super.flush();
    }

    @Override
    public void close() throws IOException {
      synchronized (this) {
        closed = true;
        notifyAll();
      }
      super.close();
    }

    synchronized boolean closed() {
      return closed;
    }

    synchronized void awaitParked(long millis) throws InterruptedException {
      long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
      while (!parked) {
        long left = deadline - System.nanoTime();
        if (left <= 0) {
          throw new IllegalStateException("NetworkWriterThread did not reach its flush");
        }
        TimeUnit.NANOSECONDS.timedWait(this, left);
      }
    }
  }
}
