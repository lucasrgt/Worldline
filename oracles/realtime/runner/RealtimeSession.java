import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

/**
 * The scripted timeline of one real-time session against a running server. Six probes log in at
 * fixed offsets:
 * <ul>
 *   <li>observer: a still player sending Flying every 50 ms and an out-of-reach Place every 10 ms,
 *       so every server tick answers it and its packet bursts mark the ticks;
 *   <li>chunks: sends Flying every 5 ms until its 49 view chunks arrived, then every 50 ms;
 *   <li>walker: climbs 20 blocks, then walks along x at 0.1 block per 50 ms, turning every 8 s;
 *   <li>silent: sends Flying for 2 s, then nothing (the server's read timeout);
 *   <li>login-only: repeats the handshake every 5 s and never logs in (the login timeout);
 *   <li>kicked: logs in with protocol 13 and is refused (the 2 s close after a kick).
 * </ul>
 * After 40 s the server is frozen for 500 ms and later for 3000 ms, each stall placed in the middle
 * of a walker leg; the session ends 5 s after the second stall.
 */
final class RealtimeSession {
  static final long MS = 1_000_000L;
  static final int VIEW_CHUNKS = 49;
  static final long LEG_TICKS = 160;
  RealtimeProbe observer;
  RealtimeProbe chunks;
  RealtimeProbe walker;
  RealtimeProbe silent;
  RealtimeProbe loginOnly;
  RealtimeProbe kicked;
  /** Each walker move: {nanos, x}. */
  final List<double[]> walkerMoves = Collections.synchronizedList(new ArrayList<>());
  long start;
  long walkStart;
  long[] shortStall;
  long[] longStall;
  private volatile boolean done;
  private final List<Thread> loops = new ArrayList<>();

  void run(RealtimeServer server) throws Exception {
    start = System.nanoTime();
    int port = server.port;
    observer = RealtimeProbe.login("RtObserver", port, 30_000);
    observer.sendAtOnce();
    double[] spawn = observer.position();
    int pingX = (int) Math.floor(spawn[0]), pingZ = (int) Math.floor(spawn[2]);
    loop("observer-flying", 50, () -> observer.flying(true));
    loop("observer-ping", 10, () -> observer.place(pingX, 120, pingZ));
    waitUntil(start + 500 * MS);
    chunks = RealtimeProbe.login("RtChunks", port, 30_000);
    long chunkStart = System.nanoTime();
    thread("chunks", () -> {
      for (long next = System.nanoTime(); !done && chunks.eofNanos() == 0;) {
        chunks.flying(true);
        boolean flood = fullChunks(chunks) < VIEW_CHUNKS && next - chunkStart < 6_000 * MS;
        next += (flood ? 5 : 50) * MS;
        waitUntil(next);
      }
    });
    waitUntil(start + 1_000 * MS);
    walker = RealtimeProbe.login("RtWalker", port, 30_000);
    walkStart = System.nanoTime() + 40 * 50 * MS;
    thread("walker", this::walk);
    waitUntil(start + 1_500 * MS);
    silent = RealtimeProbe.login("RtSilent", port, 30_000);
    long silence = System.nanoTime() + 2_000 * MS;
    thread("silent", () -> {
      for (long next = System.nanoTime(); next < silence; next += 50 * MS) {
        silent.flying(true);
        waitUntil(next + 50 * MS);
      }
    });
    waitUntil(start + 2_000 * MS);
    loginOnly = RealtimeProbe.connect("RtLoginOnly", port);
    loop("login-only", 5_000, loginOnly::handshake);
    waitUntil(start + 2_500 * MS);
    kicked = RealtimeProbe.connect("RtKicked", port);
    kicked.handshake();
    kicked.loginWithProtocol(13);
    long longAt = walkStart + 2_000 * MS;
    while (longAt < start + 46_000 * MS)
      longAt += LEG_TICKS * 50 * MS;
    waitUntil(longAt - 5_500 * MS);
    shortStall = server.stall(500);
    waitUntil(longAt);
    longStall = server.stall(3_000);
    waitUntil(longStall[1] + 5_000 * MS);
    done = true;
    for (Thread loop : loops)
      loop.join(2_000);
    for (RealtimeProbe probe : List.of(observer, chunks, walker, silent, loginOnly, kicked))
      probe.close();
  }

  /** Climbs 0.5 block per move for 40 moves, then walks 0.1 block per move, turning every 8 s. */
  private void walk() throws IOException {
    double[] origin = walker.position();
    double x = origin[0], y = origin[1];
    long next = walkStart - 40 * 50 * MS;
    for (long move = 0; !done && walker.eofNanos() == 0; move++, next += 50 * MS) {
      waitUntil(next);
      if (move < 40)
        y += 0.5;
      else
        x += ((move - 40) / LEG_TICKS % 2 == 0 ? 0.1 : -0.1);
      walker.moveTo(x, y, origin[2]);
      walkerMoves.add(new double[] {System.nanoTime(), x});
    }
  }

  private static int fullChunks(RealtimeProbe probe) {
    int count = 0;
    for (RealtimeProbe.Arrival arrival : probe.arrivals())
      count += RealtimeMeasures.fullChunk(arrival) ? 1 : 0;
    return count;
  }

  static int count(RealtimeProbe probe, int id) {
    int count = 0;
    for (RealtimeProbe.Arrival arrival : probe.arrivals())
      if (arrival.id() == id)
        count++;
    return count;
  }

  private interface Action {
    void run() throws IOException;
  }

  /** Runs {@code action} on an absolute schedule every {@code periodMillis} until the session ends. */
  private void loop(String name, long periodMillis, Action action) {
    thread(name, () -> {
      for (long next = System.nanoTime(); !done; next += periodMillis * MS) {
        action.run();
        waitUntil(next + periodMillis * MS);
      }
    });
  }

  /** A probe thread; a probe the server disconnected simply stops. */
  private void thread(String name, Action body) {
    Thread thread = new Thread(() -> {
      try {
        body.run();
      } catch (IOException closed) {
        // the server closed this probe's connection
      }
    }, "realtime-" + name);
    thread.setDaemon(true);
    loops.add(thread);
    thread.start();
  }

  static void waitUntil(long nanos) {
    for (long left = nanos - System.nanoTime(); left > 0; left = nanos - System.nanoTime())
      LockSupport.parkNanos(left);
  }
}
