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
 * Transparent bidirectional TCP proxy for Minecraft Beta 1.7.3 Protocol 14.
 *
 * <p>Accepts one client connection on an ephemeral loopback port, opens an upstream connection to
 * the target server, frames every C2S and S2C packet using {@link WireDecoder}, records its
 * decoded fields and raw-wire SHA-256, and forwards the exact bytes untouched.
 */
public final class WireRecorder implements AutoCloseable {
  private final String targetHost;
  private final int targetPort;
  private final ServerSocket listenSocket;
  private final List<WirePacket> captured = Collections.synchronizedList(new ArrayList<>());
  private final List<String> errors = Collections.synchronizedList(new ArrayList<>());
  private final AtomicInteger globalSeq = new AtomicInteger(0);
  private final CountDownLatch done = new CountDownLatch(1);
  private volatile boolean closed;
  private Thread acceptThread;
  private volatile Socket clientSocket;
  private volatile Socket serverSocket;

  public WireRecorder(String targetHost, int targetPort) throws IOException {
    this.targetHost = targetHost;
    this.targetPort = targetPort;
    this.listenSocket = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
  }

  public int listenPort() {
    return listenSocket.getLocalPort();
  }

  public void start() {
    acceptThread = new Thread(this::acceptLoop, "wire-recorder-accept");
    acceptThread.setDaemon(true);
    acceptThread.start();
  }

  private void acceptLoop() {
    try {
      Socket client = listenSocket.accept();
      client.setTcpNoDelay(true);
      this.clientSocket = client;
      Socket server = new Socket(InetAddress.getByName(targetHost), targetPort);
      server.setTcpNoDelay(true);
      this.serverSocket = server;
      Thread c2s = new Thread(() -> pump(client, server, WireDecoder.C2S), "wire-c2s");
      Thread s2c = new Thread(() -> pump(server, client, WireDecoder.S2C), "wire-s2c");
      c2s.setDaemon(true);
      s2c.setDaemon(true);
      c2s.start();
      s2c.start();
      c2s.join();
      s2c.join();
    } catch (Exception error) {
      if (!closed) {
        errors.add("accept/connect error: " + error.getMessage());
      }
    } finally {
      closeSockets();
      done.countDown();
    }
  }

  private void pump(Socket src, Socket dst, String dir) {
    int dirSeq = 0;
    try {
      WireDecoder.RecordingStream rec =
          new WireDecoder.RecordingStream(new BufferedInputStream(src.getInputStream(), 16384));
      DataInputStream in = new DataInputStream(rec);
      OutputStream out = dst.getOutputStream();
      while (true) {
        WireDecoder.FramedPacket framed;
        try {
          framed = WireDecoder.readNext(rec, in, dir, dirSeq + 1, 0);
        } catch (EOFException eof) {
          break;
        }
        if (framed == null) {
          break;
        }
        dirSeq++;
        int gSeq = globalSeq.incrementAndGet();
        WirePacket rawPkt = framed.packet;
        WirePacket indexed = new WirePacket(rawPkt.direction(), dirSeq, gSeq, rawPkt.packetId(),
            rawPkt.name(), rawPkt.rawFields(), rawPkt.rawSha256(), rawPkt.rawLength(),
            rawPkt.unknown(), rawPkt.chunkKey(), rawPkt.chunkDecompSha(), rawPkt.chunkDecompLen(),
            rawPkt.timeValue(), rawPkt.onGround());
        captured.add(indexed);
        out.write(framed.rawBytes);
        out.flush();
        if (indexed.unknown()) {
          errors.add("flagged unknown/invalid packet: " + indexed.rawFields());
          forwardRemainder(src, out);
          break;
        }
      }
    } catch (SocketException expectedClose) {
      // Peer closed socket cleanly during disconnect.
    } catch (IOException error) {
      if (!closed) {
        errors.add(dir + " stream error after " + dirSeq + " packets: " + error.getMessage());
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

  private void closeSockets() {
    closeQuietly(clientSocket);
    closeQuietly(serverSocket);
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
    closeSockets();
  }
}
