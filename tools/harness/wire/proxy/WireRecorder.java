import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Transparent bidirectional TCP proxy for Minecraft Beta 1.7.3 (Protocol 14) and Minecraft 1.2.5
 * (Protocol 29). Supports single-client and multi-client concurrent TCP sessions, framing every
 * C2S and S2C packet with exact raw-wire SHA-256 and forwarding bytes untouched.
 */
public final class WireRecorder implements AutoCloseable {
  private final String targetHost;
  private final int targetPort;
  private final int protocol;
  private final int expectedClients;
  private final boolean tagClients;
  private final boolean loginMarker;
  private final ServerSocket listenSocket;
  private final List<WirePacket> captured = Collections.synchronizedList(new ArrayList<>());
  private final java.util.Map<Integer, Long> arrival = new java.util.concurrent.ConcurrentHashMap<>();
  private final List<String> errors = Collections.synchronizedList(new ArrayList<>());
  private final List<Socket> openSockets = Collections.synchronizedList(new ArrayList<>());
  private final AtomicInteger globalSeq = new AtomicInteger(0);
  private final AtomicInteger untaggedC2sSeq = new AtomicInteger(0);
  private final AtomicInteger untaggedS2cSeq = new AtomicInteger(0);
  private final CountDownLatch done;
  private volatile boolean closed;

  public WireRecorder(String targetHost, int targetPort) throws IOException {
    this(targetHost, targetPort, 14, 1);
  }

  public WireRecorder(String targetHost, int targetPort, int protocol, int expectedClients)
      throws IOException {
    this(targetHost, targetPort, protocol, expectedClients, expectedClients > 1, false);
  }

  WireRecorder(String targetHost, int targetPort, int protocol, int expectedClients,
      boolean tagClients, boolean loginMarker) throws IOException {
    this.tagClients = tagClients;
    this.loginMarker = loginMarker;
    this.targetHost = targetHost;
    this.targetPort = targetPort;
    this.protocol = protocol;
    this.expectedClients = expectedClients;
    this.done = new CountDownLatch(expectedClients);
    this.listenSocket = new ServerSocket(0, Math.max(4, expectedClients * 2),
        InetAddress.getByName("127.0.0.1"));
  }

  public int listenPort() {
    return listenSocket.getLocalPort();
  }

  public void start() {
    Thread acceptThread = new Thread(this::acceptLoop, "wire-recorder-accept");
    acceptThread.setDaemon(true);
    acceptThread.start();
  }

  private void acceptLoop() {
    int accepted = 0;
    try {
      for (int i = 0; i < expectedClients; i++) {
        Socket client = listenSocket.accept();
        client.setTcpNoDelay(true);
        openSockets.add(client);
        String tag = tagClients ? "C" + (i + 1) : "";
        accepted++;
        Thread conn = new Thread(() -> handleConnection(client, tag),
            "wire-conn-" + (tag.isEmpty() ? "1" : tag));
        conn.setDaemon(true);
        conn.start();
      }
    } catch (Exception error) {
      if (!closed) {
        errors.add("accept error: " + error.getMessage());
      }
      while (accepted < expectedClients) {
        accepted++;
        done.countDown();
      }
    }
  }

  private void handleConnection(Socket client, String tag) {
    Socket server = null;
    try {
      server = new Socket(InetAddress.getByName(targetHost), targetPort);
      server.setTcpNoDelay(true);
      openSockets.add(server);
      Socket srv = server;
      String prefix = tag.isEmpty() ? "wire" : "wire-" + tag;
      Thread c2s = new Thread(() -> pump(client, srv, WireDecoder.C2S, tag), prefix + "-c2s");
      Thread s2c = new Thread(() -> pump(srv, client, WireDecoder.S2C, tag), prefix + "-s2c");
      c2s.setDaemon(true);
      s2c.setDaemon(true);
      c2s.start();
      s2c.start();
      c2s.join();
      s2c.join();
    } catch (Exception error) {
      if (!closed) {
        errors.add((tag.isEmpty() ? "" : tag + " ") + "connect error: " + error.getMessage());
      }
    } finally {
      closeQuietly(client);
      closeQuietly(server);
      done.countDown();
    }
  }

  private void pump(Socket src, Socket dst, String dir, String tag) {
    int dirSeq = 0;
    try {
      WireDecoder.RecordingStream rec =
          new WireDecoder.RecordingStream(new BufferedInputStream(src.getInputStream(), 16384));
      DataInputStream in = new DataInputStream(rec);
      OutputStream out = dst.getOutputStream();
      while (true) {
        int nextSeq = nextDirSeq(dir, tag, dirSeq);
        WireDecoder.FramedPacket framed;
        try {
          framed = protocol == 29
              ? WireDecoder29.readNext(rec, in, dir, nextSeq, 0)
              : WireDecoder.readNext(rec, in, dir, nextSeq, 0);
        } catch (EOFException eof) {
          break;
        }
        if (framed == null) {
          break;
        }
        if (loginMarker && WireDecoder.C2S.equals(dir) && framed.packet.packetId() == 1) {
          framed = WireLoginMarker.mark(framed, nextSeq);
        }
        dirSeq = commitDirSeq(dir, tag, nextSeq);
        int gSeq = globalSeq.incrementAndGet();
        WirePacket indexed = framed.packet.withMeta(tag, dirSeq, gSeq);
        arrival.put(gSeq, System.nanoTime());
        captured.add(indexed);
        out.write(framed.rawBytes);
        out.flush();
        if (indexed.unknown()) {
          errors.add((tag.isEmpty() ? "" : tag + " ") + "flagged unknown/invalid packet: "
              + indexed.rawFields());
          forwardRemainder(src, out);
          break;
        }
      }
    } catch (SocketException expectedClose) {
      // Peer closed socket cleanly during disconnect.
    } catch (IOException error) {
      if (!closed) {
        errors.add((tag.isEmpty() ? "" : tag + ":") + dir + " stream error after " + dirSeq
            + " packets: " + error.getMessage());
      }
    } finally {
      try {
        dst.shutdownOutput();
      } catch (IOException ignored) {
      }
    }
  }

  private int nextDirSeq(String dir, String tag, int current) {
    if (!tag.isEmpty()) {
      return current + 1;
    }
    return (WireDecoder.C2S.equals(dir) ? untaggedC2sSeq : untaggedS2cSeq).get() + 1;
  }

  private int commitDirSeq(String dir, String tag, int seq) {
    if (tag.isEmpty()) {
      (WireDecoder.C2S.equals(dir) ? untaggedC2sSeq : untaggedS2cSeq).set(seq);
    }
    return seq;
  }

  private static void forwardRemainder(Socket src, OutputStream out) {
    try {
      byte[] buf = new byte[4096];
      int n;
      while ((n = src.getInputStream().read(buf)) > 0) {
        out.write(buf, 0, n);
        out.flush();
      }
    } catch (IOException ignored) {
    }
  }

  public boolean awaitFinished(long seconds) throws InterruptedException {
    return done.await(seconds, TimeUnit.SECONDS);
  }

  public List<WirePacket> packets() {
    synchronized (captured) {
      return List.copyOf(captured);
    }
  }

  /**
   * Free-running runs: each packet's 50 ms slot by its arrival at the proxy, counted from the
   * first packet. Two runs agree on it only up to the phase of the server and client clocks.
   */
  public List<WirePacket> packetsWithArrivalTicks() {
    List<WirePacket> packets = packets();
    if (packets.isEmpty()) {
      return packets;
    }
    long first = arrival.get(packets.get(0).globalSeq());
    List<WirePacket> tagged = new ArrayList<>(packets.size());
    for (WirePacket p : packets) {
      tagged.add(p.withTick(1 + (int) ((arrival.get(p.globalSeq()) - first) / 50_000_000L)));
    }
    return tagged;
  }

  /** Free-running latency check: each packet's arrival (System.nanoTime) at the proxy. */
  public void writeArrivals(java.nio.file.Path file) throws IOException {
    StringBuilder sb = new StringBuilder();
    for (WirePacket p : packets()) {
      sb.append(p.globalSeq()).append('\t').append(p.direction()).append('\t')
          .append(WirePacket.hexId(p.packetId())).append('\t').append(arrival.get(p.globalSeq()))
          .append('\n');
    }
    java.nio.file.Files.writeString(file, sb.toString());
  }

  public List<String> errors() {
    synchronized (errors) {
      return List.copyOf(errors);
    }
  }

  private static void closeQuietly(Socket socket) {
    if (socket != null) {
      try {
        socket.close();
      } catch (IOException ignored) {
      }
    }
  }

  @Override
  public void close() {
    closed = true;
    try {
      listenSocket.close();
    } catch (IOException ignored) {
    }
    synchronized (openSockets) {
      for (Socket s : openSockets) {
        closeQuietly(s);
      }
      openSockets.clear();
    }
  }
}
