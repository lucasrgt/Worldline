import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Relays the {@code WireTickServer} control channel and keeps the tick axis of the session. A
 * {@code STEP c1 c2} carries the C2S packets each client's writer has put on the socket before
 * server tick r, and its {@code OK s1 s2} reply the S2C packets the server's writers have put on
 * the socket by the end of tick r. A packet's tick is the first round whose count covers it, so
 * the axis does not depend on when the proxy threads happen to see the bytes.
 */
final class WireStepRelay implements AutoCloseable {
  private final int targetPort;
  private final ServerSocket listen;
  private final List<long[]> c2s = Collections.synchronizedList(new ArrayList<>());
  private final List<long[]> s2c = Collections.synchronizedList(new ArrayList<>());
  private final long[] baseC2s = new long[4];
  private final long[] baseS2c = new long[4];
  private volatile boolean stepPending;

  WireStepRelay(int targetPort) throws IOException {
    this.targetPort = targetPort;
    this.listen = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"));
    Thread accept = new Thread(this::serve, "wire-step-relay");
    accept.setDaemon(true);
    accept.start();
  }

  int port() {
    return listen.getLocalPort();
  }

  private void serve() {
    try (Socket client = listen.accept();
        Socket server = new Socket(InetAddress.getByName("127.0.0.1"), targetPort)) {
      client.setTcpNoDelay(true);
      server.setTcpNoDelay(true);
      Thread back = new Thread(() -> pump(server, client, false), "wire-step-relay-s2c");
      back.setDaemon(true);
      back.start();
      pump(client, server, true);
      back.join();
    } catch (IOException | InterruptedException closed) {
      // the session ended
    }
  }

  private void pump(Socket from, Socket to, boolean commands) {
    try {
      BufferedReader in = new BufferedReader(
          new InputStreamReader(from.getInputStream(), StandardCharsets.UTF_8));
      PrintWriter out = new PrintWriter(
          new OutputStreamWriter(to.getOutputStream(), StandardCharsets.UTF_8), true);
      String line;
      while ((line = in.readLine()) != null) {
        if (commands && line.startsWith("STEP")) {
          c2s.add(addBase(counts(line), baseC2s));
          stepPending = true;
        } else if (commands && line.startsWith("DROP ")) {
          int slot = Integer.parseInt(line.trim().split("\\s+")[1]);
          if (slot >= 0 && slot < baseC2s.length) {
            if (!c2s.isEmpty() && slot < c2s.get(c2s.size() - 1).length) {
              long last = c2s.get(c2s.size() - 1)[slot];
              if (last >= 0) {
                baseC2s[slot] = last;
              }
            }
            if (!s2c.isEmpty() && slot < s2c.get(s2c.size() - 1).length) {
              long last = s2c.get(s2c.size() - 1)[slot];
              if (last >= 0) {
                baseS2c[slot] = last;
              }
            }
          }
        } else if (!commands && stepPending && line.startsWith("OK")) {
          s2c.add(addBase(counts(line), baseS2c));
          stepPending = false;
        }
        out.println(line);
      }
      to.shutdownOutput();
    } catch (IOException closed) {
      // the peer closed the control channel
    }
  }

  private static long[] addBase(long[] values, long[] base) {
    for (int i = 0; i < values.length && i < base.length; i++) {
      if (values[i] >= 0) {
        values[i] += base[i];
      }
    }
    return values;
  }

  private static long[] counts(String line) {
    String[] parts = line.trim().split("\\s+");
    long[] values = new long[parts.length - 1];
    for (int i = 1; i < parts.length; i++) {
      values[i - 1] = Long.parseLong(parts[i]);
    }
    return values;
  }

  /** Server tick (1-based) of a packet; rounds + 1 for bytes sent after the last round. */
  int tick(WirePacket packet) {
    String tag = packet.clientTag();
    int slot = tag.isEmpty() ? 0 : Integer.parseInt(tag.substring(1)) - 1;
    List<long[]> rounds = WireDecoder.C2S.equals(packet.direction()) ? c2s : s2c;
    synchronized (rounds) {
      for (int r = 0; r < rounds.size(); r++) {
        long[] counts = rounds.get(r);
        if (slot < counts.length && counts[slot] >= packet.dirSeq()) {
          return r + 1;
        }
      }
      return rounds.size() + 1;
    }
  }

  /** Tags every packet with the server tick that first sees it. */
  static List<WirePacket> tag(List<WirePacket> packets, WireStepRelay relay) {
    List<WirePacket> tagged = new ArrayList<>(packets.size());
    for (WirePacket packet : packets) {
      tagged.add(packet.withTick(relay.tick(packet)));
    }
    return tagged;
  }

  @Override
  public void close() {
    try {
      listen.close();
    } catch (IOException ignored) {
    }
  }
}
