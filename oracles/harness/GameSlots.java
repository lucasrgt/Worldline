import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Host-wide slots for game JVMs, shared by every agent, worktree and oracle on the machine.
 *
 * <p>Each slot is a file {@code slot-K.lock} (K below N) under {@code ~/.cache/worldline/slots/}; a
 * holder keeps an OS file lock on it. The kernel drops the lock when the holding process exits, so a
 * crash or a kill frees its slots. N is {@code WORLDLINE_SLOTS} (default {@link #DEFAULT});
 * {@code WORLDLINE_SLOTS_DIR} moves the directory (self-tests).
 *
 * <p>A run that needs several JVMs at once (a connect-mode server and client, a wire server and its
 * clients) reserves its weight in one call ({@link #reserve}); the JVMs it then starts in the same
 * thread draw on that reservation. Reservations are taken whole under the host-wide {@code alloc.lock}:
 * the holder of {@code alloc.lock} waits only for slots to come free, and a slot is freed by its
 * process exiting, which never needs {@code alloc.lock}. No run holds part of its weight while it
 * waits, so two runs can never each hold a slot the other needs: there is no deadlock. A waiting
 * caller blocks and logs once. Per-oracle job settings (WORLDLINE_SAVES_JOBS, WORLDLINE_EXTERNAL_JOBS,
 * WORLDLINE_LOCKSTEP_PROCESSES, ...) stay as caps inside an oracle, under these slots.
 */
final class GameSlots {
  static final String ENV = "WORLDLINE_SLOTS", DIR_ENV = "WORLDLINE_SLOTS_DIR", PSI_ENV = "WORLDLINE_PSI_MAX";
  /** Linux CPU pressure (PSI some avg10, percent) above which a free slot is not handed out. */
  static final double PSI_DEFAULT = 40.0;
  /** How long a start waits for pressure to fall before it proceeds anyway, logging that it did. */
  static final long PSI_PATIENCE_MILLIS = 600_000;
  static final Path PSI_FILE = Path.of("/proc/pressure/cpu");
  /** Eight 1 GB game JVMs, each about 1.5 of the 16 host threads; see docs/reference/gate.md. */
  static final int DEFAULT = 8;
  private static final ReentrantLock LOCAL = new ReentrantLock(); // one allocator per JVM
  private static final boolean[] HELD = new boolean[64];
  private static final ThreadLocal<Reservation> CURRENT = new ThreadLocal<>();

  private static final ThreadLocal<QueueClock> CLOCK = new ThreadLocal<>();

  /** Monotonic elapsed time on a single launcher thread, excluding its slot acquisition waits. */
  static final class QueueClock implements AutoCloseable {
    private final long started = System.nanoTime();
    private long queueStart, queued;
    private boolean waiting;

    QueueClock() {
      if (CLOCK.get() != null) throw new IllegalStateException("a slot clock is already active");
      CLOCK.set(this);
    }

    private synchronized void waiting(boolean value) {
      long now = System.nanoTime();
      if (value) queueStart = now;
      else queued += now - queueStart;
      waiting = value;
      notifyAll();
    }

    synchronized long elapsedNanos() {
      return (waiting ? queueStart : System.nanoTime()) - started - queued;
    }

    synchronized void awaitExpiry(long limitNanos) throws InterruptedException {
      long remaining;
      while ((remaining = limitNanos - elapsedNanos()) > 0) {
        if (waiting) wait();
        else java.util.concurrent.TimeUnit.NANOSECONDS.timedWait(this, remaining);
      }
    }

    @Override
    public void close() {
      CLOCK.remove();
    }
  }

  private GameSlots() {
  }

  /** Held slots; closing releases them. */
  static final class Reservation implements AutoCloseable {
    private final List<FileLock> locks;
    private final List<Integer> indices;
    private int unused;

    private Reservation(List<FileLock> locks, List<Integer> indices) {
      this.locks = locks;
      this.indices = indices;
      unused = indices.size();
    }

    @Override
    public void close() throws IOException {
      if (CURRENT.get() == this)
        CURRENT.remove();
      synchronized (HELD) {
        for (int index = 0; index < locks.size(); index++) {
          if (locks.get(index).isValid())
            locks.get(index).release();
          locks.get(index).channel().close();
          HELD[indices.get(index)] = false;
        }
        locks.clear();
      }
    }
  }

  /**
   * The lockstep cases a runner starts at once: {@code raw} (WORLDLINE_LOCKSTEP_PARALLEL) when set, 1 to 4, else
   * half the slots, at most 4. Every game process still takes a slot, so this only bounds the queue.
   */
  static int lockstepCases(String raw, int slots) {
    int cases = raw == null || raw.isBlank() ? Math.max(1, Math.min(4, slots / 2)) : Integer.parseInt(raw.trim());
    if (cases < 1 || cases > 4) throw new IllegalStateException("WORLDLINE_LOCKSTEP_PARALLEL must be 1..4");
    return cases;
  }

  static int slots() {
    String value = System.getenv(ENV);
    int slots = value == null || value.isBlank() ? DEFAULT : Integer.parseInt(value.trim());
    if (slots < 1 || slots > HELD.length)
      throw new IllegalArgumentException(ENV + " must be between 1 and " + HELD.length);
    return slots;
  }

  /** The pressure limit: {@code worldline.psi.max} or {@code WORLDLINE_PSI_MAX} percent; 0 turns it off. */
  static double psiMax() {
    String value = System.getProperty("worldline.psi.max", System.getenv(PSI_ENV));
    double max = value == null || value.isBlank() ? PSI_DEFAULT : Double.parseDouble(value.trim());
    if (max < 0 || max > 100)
      throw new IllegalArgumentException(PSI_ENV + " must be between 0 and 100");
    return max;
  }

  /** The {@code some avg10} value of a PSI file's text, or -1 when the text has none. */
  static double psiSomeAvg10(String text) {
    for (String line : text.split("\n")) {
      if (!line.startsWith("some "))
        continue;
      for (String field : line.split(" "))
        if (field.startsWith("avg10="))
          return Double.parseDouble(field.substring(6));
    }
    return -1;
  }

  /** Waits while host CPU pressure is above the limit; a host without PSI is never held. */
  private static void awaitPressure(String label) throws InterruptedException {
    double max = psiMax();
    if (max == 0 || !Files.isReadable(PSI_FILE))
      return;
    long started = System.nanoTime();
    boolean logged = false;
    while (true) {
      double pressure;
      try {
        pressure = psiSomeAvg10(Files.readString(PSI_FILE));
      } catch (IOException | NumberFormatException unreadable) {
        return;
      }
      if (pressure < 0 || pressure <= max)
        return;
      if ((System.nanoTime() - started) / 1_000_000 > PSI_PATIENCE_MILLIS) {
        System.err.println("worldline slots: " + label + " starts at CPU pressure " + pressure + "% after "
            + PSI_PATIENCE_MILLIS / 1000 + " s");
        return;
      }
      if (!logged) {
        System.err.println("worldline slots: " + label + " waits for CPU pressure " + pressure + "% to fall to "
            + max + "% (" + PSI_ENV + ")");
        logged = true;
      }
      BoundedSleep.millis(1000);
    }
  }

  static Path directory() {
    String value = System.getenv(DIR_ENV);
    return value != null && !value.isBlank() ? Path.of(value).toAbsolutePath().normalize()
        : Path.of(System.getProperty("user.home"), ".cache", "worldline", "slots");
  }

  /** Reserves {@code weight} slots for the JVMs this thread starts next and holds them until close. */
  static Reservation reserve(int weight, String label) throws IOException {
    Reservation reservation = acquire(weight, label);
    CURRENT.set(reservation);
    return reservation;
  }

  /** Starts a game JVM on a slot: the thread's reservation if it has room, else a new slot until exit. */
  static Process start(ProcessBuilder builder, String label) throws IOException {
    Reservation reservation = CURRENT.get();
    if (reservation != null && reservation.unused > 0) {
      reservation.unused--;
      return builder.start();
    }
    Reservation own = acquire(1, label);
    try {
      Process process = builder.start();
      process.onExit().whenComplete((ended, error) -> {
        try {
          own.close();
        } catch (IOException ignored) { // the channel closes with this JVM at the latest
        }
      });
      return process;
    } catch (IOException | RuntimeException error) { // builder.start throws no InterruptedException
      own.close();
      throw error;
    }
  }

  /** Blocks until {@code weight} slots are free; an interrupt ends the wait as an InterruptedIOException. */
  private static Reservation acquire(int weight, String label) throws IOException {
    QueueClock clock = CLOCK.get();
    if (clock != null) clock.waiting(true);
    try {
      return take(weight, label);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new java.io.InterruptedIOException(label + " was interrupted while waiting for a game JVM slot");
    } finally {
      if (clock != null) clock.waiting(false);
    }
  }

  private static Reservation take(int weight, String label) throws IOException, InterruptedException {
    int slots = slots();
    if (weight < 1 || weight > slots)
      throw new IllegalArgumentException(label + " needs " + weight + " game JVMs, more than " + ENV + "="
          + slots);
    Path directory = Files.createDirectories(directory());
    LOCAL.lockInterruptibly();
    try (FileChannel alloc = FileChannel.open(directory.resolve("alloc.lock"), StandardOpenOption.CREATE,
        StandardOpenOption.WRITE)) {
      alloc.lock(); // released when the channel closes
      awaitPressure(label); // under alloc.lock, so waiting starts are admitted one at a time
      List<FileLock> locks = new ArrayList<>();
      List<Integer> indices = new ArrayList<>();
      boolean logged = false;
      while (true) {
        for (int index = 0; index < slots && locks.size() < weight; index++) {
          synchronized (HELD) {
            if (HELD[index])
              continue;
            FileChannel channel = FileChannel.open(directory.resolve("slot-" + index + ".lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock lock = channel.tryLock();
            if (lock == null) {
              channel.close();
              continue;
            }
            HELD[index] = true;
            locks.add(lock);
            indices.add(index);
          }
        }
        if (locks.size() == weight)
          return new Reservation(locks, indices);
        if (!logged) {
          System.err.println("worldline slots: " + label + " waits for " + weight + " of " + slots
              + " game JVM slots in " + directory);
          logged = true;
        }
        BoundedSleep.millis(100);
      }
    } finally {
      LOCAL.unlock();
    }
  }
}
