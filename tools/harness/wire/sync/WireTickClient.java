import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Client half of the deterministic per-tick server barrier. When connected to a
 * {@link WireTickServer} control port, advances the official server exactly one tick per
 * {@link #step(long...)} call; when created via {@link #realtime()}, falls back to 50 ms pacing
 * for external {@code --server} crossplay binaries.
 */
public final class WireTickClient implements AutoCloseable {
  /** ThreadCloseConnection and ThreadMonitorConnection sleep 2000 ms: 40 ticks. */
  public static final int CLOSE_TIMER_TICKS = 40;
  private final Socket socket;
  private final BufferedReader in;
  private final PrintWriter out;

  private WireTickClient(Socket socket, BufferedReader in, PrintWriter out) {
    this.socket = socket;
    this.in = in;
    this.out = out;
  }

  public static WireTickClient connect(int stepPort) throws IOException {
    if (stepPort <= 0) {
      return realtime();
    }
    Socket sock = new Socket(InetAddress.getByName("127.0.0.1"), stepPort);
    sock.setTcpNoDelay(true);
    sock.setSoTimeout(60_000);
    BufferedReader reader = new BufferedReader(
        new InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8));
    PrintWriter writer = new PrintWriter(
        new OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8), true);
    return new WireTickClient(sock, reader, writer);
  }

  public static WireTickClient realtime() {
    return new WireTickClient(null, null, null);
  }

  public boolean isLockstep() {
    return socket != null;
  }

  public void accept(int slot) throws IOException {
    if (socket == null) {
      return;
    }
    out.println("ACCEPT " + slot);
    String reply = in.readLine();
    if (!"OK".equals(reply)) {
      throw new IOException("WireTickServer ACCEPT failed: " + reply);
    }
  }

  public long[] step(long... expectedC2sCounts) throws IOException {
    if (socket == null) {
      pace();
      long[] none = new long[expectedC2sCounts.length];
      for (int i = 0; i < none.length; i++) {
        none[i] = -1L;
      }
      return none;
    }
    StringBuilder cmd = new StringBuilder("STEP");
    for (long c : expectedC2sCounts) {
      cmd.append(' ').append(c);
    }
    out.println(cmd.toString());
    String reply = in.readLine();
    if (reply == null || !reply.startsWith("OK")) {
      throw new IOException("WireTickServer STEP failed: " + reply);
    }
    String[] parts = reply.trim().split("\\s+");
    if (parts.length != expectedC2sCounts.length + 1) {
      throw new IOException("WireTickServer STEP reply arity mismatch: " + reply);
    }
    long[] s2cCounts = new long[expectedC2sCounts.length];
    for (int i = 0; i < s2cCounts.length; i++) {
      s2cCounts[i] = Long.parseLong(parts[i + 1]);
    }
    steps++;
    return s2cCounts;
  }

  /**
   * One client tick: the game tick itself ({@code runTick} or, before the world exists, the
   * {@code GuiConnecting.updateScreen} packet pump), then the server tick, then the wait for the
   * packets the server's writer has put on the socket. The client processes them in its next
   * tick, as the real client does.
   */
  public void stepSingle(WireNetCounter counter, Runnable gameTick, int realTimeMs)
      throws IOException {
    counter.newTick();
    gameTick.run();
    counter.endTick();
    if (socket != null && counter.isModeled()) {
      long[] r = step(counter.delivered());
      counter.awaitRead(r[0], 30_000);
    } else {
      pace();
    }
  }

  /**
   * Quit as GuiIngameMenu does: Packet255 through quitWithPacket / func_28142_c, then no more
   * client ticks. The game's close timer (ThreadCloseConnection / ThreadMonitorConnection) wakes
   * the writer and shuts the connection down 2 s later; the server ticks 40 times meanwhile.
   */
  public void logoutSingle(WireNetCounter counter, Runnable sendQuit)
      throws IOException {
    counter.newTick();
    sendQuit.run();
    if (socket != null && counter.isModeled()) {
      for (int i = 0; i < CLOSE_TIMER_TICKS; i++) {
        step(counter.delivered());
      }
      counter.closeTimer();
      step(counter.delivered());
      step(counter.delivered());
      drop(0);
    } else {
      sleepMillis(CLOSE_TIMER_TICKS * 50 + 200);
    }
  }

  private long nextTick;
  private long steps;

  /** Finish a scripted run at a predeclared server tick after the client has disconnected. */
  public long finishAt(int stopTick) throws IOException {
    if (socket == null || steps > stopTick)
      throw new IOException("cannot finish at tick " + stopTick + " after " + steps);
    long active = steps;
    while (steps < stopTick) step();
    return active;
  }
  /** -Dwire.tickLog=FILE: free-running client tick ends (System.nanoTime), for latency checks. */
  private static final java.util.List<Long> TICK_LOG =
      System.getProperty("wire.tickLog") == null ? null : new java.util.ArrayList<>();

  /** Free-running: the client Timer's 20 ticks per second, on an absolute schedule. */
  private void pace() throws IOException {
    long now = System.nanoTime();
    if (TICK_LOG != null) {
      TICK_LOG.add(now);
    }
    if (nextTick == 0L) {
      nextTick = now;
    }
    nextTick += 50_000_000L;
    long wait = (nextTick - now) / 1_000_000L;
    if (wait > 0) {
      sleepMillis((int) wait);
    }
  }

  private static void sleepMillis(int millis) throws IOException {
    try {
      BoundedSleep.millis(millis);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IOException("interrupted during real-time tick pace", interrupted);
    }
  }

  public void drop(int slot) throws IOException {
    if (socket == null) {
      return;
    }
    out.println("DROP " + slot);
    String reply = in.readLine();
    if (!"OK".equals(reply)) {
      throw new IOException("WireTickServer DROP failed: " + reply);
    }
  }

  @Override
  public void close() {
    if (TICK_LOG != null) {
      try {
        StringBuilder sb = new StringBuilder();
        for (long t : TICK_LOG) {
          sb.append(t).append('\n');
        }
        java.nio.file.Files.write(java.nio.file.Paths.get(System.getProperty("wire.tickLog")),
            sb.toString().getBytes(StandardCharsets.UTF_8));
      } catch (IOException ignored) {
      }
    }
    if (socket == null) {
      return;
    }
    try {
      out.println("QUIT");
      in.readLine();
    } catch (IOException ignored) {
    } finally {
      try {
        socket.close();
      } catch (IOException ignored) {
      }
    }
  }
}
