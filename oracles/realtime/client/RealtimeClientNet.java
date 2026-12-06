import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Times the official Beta 1.7.3 client's own connection class ({@code pf}, NetworkManager) against
 * a loopback peer: how long a silent server is kept before the client drops it (its socket read
 * timeout), and how long the client keeps the socket open after quitting (its close timer). Prints
 * {@code client.read-timeout-ms=N} and {@code client.close-ms=N}.
 */
public final class RealtimeClientNet {
  private RealtimeClientNet() {
  }

  public static void main(String[] arguments) throws Exception {
    try (ServerSocket listener = new ServerSocket(0, 2, InetAddress.getLoopbackAddress())) {
      Socket silentSide = new Socket(InetAddress.getLoopbackAddress(), listener.getLocalPort());
      Peer silent = new Peer(listener.accept());
      long opened = System.nanoTime();
      new pf(silentSide, "realtime-silent", new RealtimeClientHandler());
      Socket quitSide = new Socket(InetAddress.getLoopbackAddress(), listener.getLocalPort());
      Peer quit = new Peer(listener.accept());
      pf net = new pf(quitSide, "realtime-quit", new RealtimeClientHandler());
      net.a(new yr("Quitting"));
      long quitting = System.nanoTime();
      net.c();
      quit.join(20_000);
      silent.join(60_000);
      System.out.println("client.close-ms=" + millis(quit.closed - quitting));
      System.out.println("client.read-timeout-ms=" + millis(silent.closed - opened));
    }
    System.exit(0);
  }

  private static String millis(long nanos) {
    return nanos <= 0 ? "120000" : Double.toString(nanos / 1e6);
  }

  /** Reads one side of a connection until the client closes it, and remembers when. */
  private static final class Peer extends Thread {
    private final Socket socket;
    private volatile long closed;

    Peer(Socket socket) {
      this.socket = socket;
      setDaemon(true);
      start();
    }

    @Override
    public void run() {
      try (InputStream in = socket.getInputStream()) {
        byte[] buffer = new byte[4096];
        while (in.read(buffer) >= 0) {
          // drain whatever the client sends
        }
      } catch (IOException reset) {
        // a reset closes the connection as well
      }
      closed = System.nanoTime();
    }
  }
}
