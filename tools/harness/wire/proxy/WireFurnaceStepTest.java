import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Exercises the candidate control connection with real saved worlds before opening a furnace session. */
final class WireFurnaceStepTest {
  interface Server {
    WireServerHandle open(Path dir, Path input) throws Exception;
  }

  static void run(Path report, Path input, Server server) throws Exception {
    Path first = check(report.resolve("quit"), input, server, true);
    check(report.resolve("eof"), first, server, false);
  }

  private static Path check(Path dir, Path input, Server factory, boolean issueTick) throws Exception {
    Files.createDirectories(dir);
    long initial = WireFurnaceSave.levelTime(input);
    var reservation = GameSlots.reserve(1, "furnace lifecycle");
    try (var server = factory.open(dir.resolve("server"), input);
         var control = connect(server.stepPort());
         var peer = connect(server.port())) {
      var in = new BufferedReader(new InputStreamReader(control.getInputStream(), StandardCharsets.UTF_8));
      var out = new PrintWriter(control.getOutputStream(), true, StandardCharsets.UTF_8);
      if (!issueTick) {
        server.closeConsole();
        BoundedSleep.millis(250);
      }
      request(out, in, "ACCEPT 0", "OK");
      if (issueTick) request(out, in, "DROP 0", "OK");
      try (var next = issueTick ? connect(server.port()) : null) {
        if (next != null) {
          request(out, in, "ACCEPT 0", "OK");
          sendHandshake(next);
          assertQuiet(next);
          out.print("ST");
          out.flush();
          BoundedSleep.millis(250);
          request(out, in, "EP 1", "OK 0");
          assertQuiet(next);
          request(out, in, "STEP 1", "OK 1");
          readHandshake(next);
          request(out, in, "QUIT", "OK");
        } else {
          control.shutdownOutput();
        }
        server.finishSave(dir.resolve("server-output.log"));
        if (peer.getInputStream().read() != -1) throw new IllegalStateException("live peer after shutdown");
        if (next != null && next.getInputStream().read() != -1)
          throw new IllegalStateException("live replacement peer after shutdown");
      }
    } finally {
      reservation.close();
    }
    Path saved = dir.resolve("server/world");
    long time = WireFurnaceSave.levelTime(saved);
    long expected = initial + (issueTick ? 2 : 0);
    if (time != expected)
      throw new IllegalStateException("lifecycle expected " + expected + ", saved " + time);
    Files.writeString(dir.resolve("ticks"), "start=" + initial + " stop=" + time + "\n");
    return saved;
  }

  private static void sendHandshake(Socket peer) throws Exception {
    var out = new DataOutputStream(peer.getOutputStream());
    String username = "WirePlayer";
    out.writeByte(2);
    out.writeShort(username.length());
    out.writeChars(username);
    out.flush();
  }

  private static void readHandshake(Socket peer) throws Exception {
    var in = new DataInputStream(peer.getInputStream());
    if (in.readUnsignedByte() != 2 || in.readUnsignedShort() != 1 || in.readChar() != '-')
      throw new IllegalStateException("expected offline handshake on replacement connection");
  }

  private static void assertQuiet(Socket peer) throws Exception {
    int timeout = peer.getSoTimeout();
    peer.setSoTimeout(500);
    try {
      int value = peer.getInputStream().read();
      throw new IllegalStateException("expected no handshake yet, read " + value);
    } catch (SocketTimeoutException expected) {
      // The peer has sent its handshake but the server has not written a reply yet.
    } finally {
      peer.setSoTimeout(timeout);
    }
  }

  private static Socket connect(int port) throws Exception {
    Socket socket = new Socket(InetAddress.getByName("127.0.0.1"), port);
    socket.setSoTimeout(5_000);
    return socket;
  }

  private static void request(PrintWriter out, BufferedReader in, String command, String expected) throws Exception {
    out.println(command);
    String reply = in.readLine();
    if (!expected.equals(reply))
      throw new IllegalStateException(command + " expected " + expected + ", got " + reply);
  }

  private WireFurnaceStepTest() {}
}
