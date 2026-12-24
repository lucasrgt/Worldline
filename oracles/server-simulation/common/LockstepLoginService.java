import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

/**
 * The login service of an {@code online-mode 1} script. ThreadLoginVerifier asks
 * {@code www.minecraft.net} whether a player really logged in; a proxy inside this JVM answers in its
 * place, so no script reaches the network. {@code login-service yes|no|error} sets the answer to the
 * next questions: the page's YES or NO, or status 500. The verifier runs in a thread of its own, so
 * the driver waits for it after every network phase and the trace has its result in that tick.
 */
final class LockstepLoginService {
  private static volatile String answer = "yes";

  private LockstepLoginService() {
  }

  static void start() throws IOException {
    ServerSocket socket = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
    Thread service = new Thread(() -> serve(socket), "lockstep-login-service");
    service.setDaemon(true);
    service.start();
    Proxy proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", socket.getLocalPort()));
    ProxySelector.setDefault(new ProxySelector() {
      @Override
      public List<Proxy> select(URI uri) {
        return Collections.singletonList(proxy);
      }

      @Override
      public void connectFailed(URI uri, SocketAddress address, IOException error) {
      }
    });
  }

  static String answer(String value) {
    LockstepScript.require(value.equals("yes") || value.equals("no") || value.equals("error"),
        "login-service is yes, no or error");
    answer = value;
    return "i login-service " + value + " 1";
  }

  /** Waits for the game threads that the network phase started. */
  static void finish(LockstepGame game) throws InterruptedException {
    ClassLoader loader = game.getClass().getClassLoader();
    for (Thread thread : Thread.getAllStackTraces().keySet())
      if (thread.getClass().getClassLoader() == loader && !thread.isDaemon())
        thread.join(60_000L);
  }

  private static void serve(ServerSocket socket) {
    while (true) {
      try (Socket client = socket.accept()) {
        BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(),
            StandardCharsets.US_ASCII));
        String request = in.readLine();
        while (!in.readLine().isEmpty())
          continue;
        LockstepScript.require(request.startsWith("GET http://www.minecraft.net/game/checkserver.jsp?user="),
            "unexpected question to the login service: " + request);
        String body = answer.equals("yes") ? "YES" : "NO";
        String head = answer.equals("error") ? "HTTP/1.0 500 Internal Server Error" : "HTTP/1.0 200 OK";
        client.getOutputStream().write((head + "\r\nConnection: close\r\nContent-Length: " + body.length()
            + "\r\n\r\n" + body).getBytes(StandardCharsets.US_ASCII));
        client.getOutputStream().flush();
      } catch (IOException error) {
        throw new IllegalStateException(error);
      }
    }
  }
}
