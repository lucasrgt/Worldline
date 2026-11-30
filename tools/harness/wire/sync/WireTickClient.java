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
      sleepMillis(50);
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
    return s2cCounts;
  }

  public void stepSingle(WireNetCounter counter, Runnable drainOnce, int realTimeMs)
      throws IOException {
    if (socket != null && counter != null) {
      counter.awaitSendDrained(15_000);
      long[] r = step(counter.sentCount());
      counter.awaitRead(r[0], 30_000);
      drainAll(counter, drainOnce);
    } else {
      sleepMillis(realTimeMs);
    }
  }

  public static void drainAll(WireNetCounter counter, Runnable drainOnce) {
    drainOnce.run();
    if (counter != null) {
      for (int i = 0; i < 64 && counter.hasQueuedReads() && !counter.isTerminated(); i++) {
        drainOnce.run();
      }
    }
  }

  public void logoutSingle(WireNetCounter counter, Runnable sendQuit, Runnable closeNet)
      throws IOException {
    sendQuit.run();
    if (socket != null && counter != null) {
      counter.awaitSendDrained(5_000);
      step(counter.sentCount());
      closeNet.run();
      drop(0);
    } else {
      sleepMillis(120);
      closeNet.run();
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
