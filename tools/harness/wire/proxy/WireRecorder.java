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
  private final ServerSocket listenSocket;
  private final List<WirePacket> captured = Collections.synchronizedList(new ArrayList<>());
  private final List<String> errors = Collections.synchronizedList(new ArrayList<>());
  private final List<Socket> openSockets = Collections.synchronizedList(new ArrayList<>());
  private final AtomicInteger globalSeq = new AtomicInteger(0);
  private final CountDownLatch done;
  private volatile boolean closed;

  public WireRecorder(String targetHost, int targetPort) throws IOException {
    this(targetHost, targetPort, 14, 1);
  }

  public WireRecorder(String targetHost, int targetPort, int protocol, int expectedClients)
      throws IOException {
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
        String tag = expectedClients == 1 ? "" : "C" + (i + 1);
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
        WireDecoder.FramedPacket framed;
        try {
          framed = protocol == 29
              ? WireDecoder29.readNext(rec, in, dir, dirSeq + 1, 0)
              : WireDecoder.readNext(rec, in, dir, dirSeq + 1, 0);
        } catch (EOFException eof) {
          break;
        }
        if (framed == null) {
          break;
        }
        dirSeq++;
        int gSeq = globalSeq.incrementAndGet();
        WirePacket indexed = framed.packet.withMeta(tag, dirSeq, gSeq);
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
