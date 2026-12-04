import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;

/** Loopback {@code 127.0.0.1} HTTP PNG server so skin download paths stay strictly offline. */
final class RenderLocalSkin implements AutoCloseable {
  private final ServerSocket server;
  private final byte[] png;
  private final Thread worker;
  private final Object lock = new Object();
  private volatile boolean closed;
  private int served;

  private RenderLocalSkin(ServerSocket server, byte[] png) {
    this.server = server;
    this.png = png;
    this.worker = new Thread(this::serveLoop, "worldline-local-skin");
    this.worker.setDaemon(true);
    this.worker.start();
  }

  static RenderLocalSkin start() throws IOException {
    byte[] png = buildSkinPng();
    ServerSocket socket = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
    return new RenderLocalSkin(socket, png);
  }

  String url(String username) {
    return "http://127.0.0.1:" + server.getLocalPort() + "/" + username + ".png";
  }

  void awaitServed() throws InterruptedException {
    long deadline = System.currentTimeMillis() + 5000L;
    synchronized (lock) {
      while (served == 0) {
        long wait = deadline - System.currentTimeMillis();
        if (wait <= 0L) {
          throw new IllegalStateException("timed out waiting for local skin HTTP fetch");
        }
        lock.wait(wait);
      }
    }
  }

  private void serveLoop() {
    while (!closed) {
      try (Socket client = server.accept()) {
        BufferedReader in = new BufferedReader(
            new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
        for (String line = in.readLine(); line != null && !line.isEmpty(); line = in.readLine()) {
          // drain request headers
        }
        String header = "HTTP/1.0 200 OK\r\n"
            + "Content-Type: image/png\r\n"
            + "Content-Length: " + png.length + "\r\n"
            + "Connection: close\r\n\r\n";
        OutputStream out = client.getOutputStream();
        out.write(header.getBytes(StandardCharsets.US_ASCII));
        out.write(png);
        out.flush();
        synchronized (lock) {
          served++;
          lock.notifyAll();
        }
      } catch (IOException ignored) {
        if (!closed) {
          break;
        }
      }
    }
  }

  private static byte[] buildSkinPng() throws IOException {
    BufferedImage img = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < 32; y++) {
      for (int x = 0; x < 64; x++) {
        // Fill all pixels opaque so ImageBufferDownload executes func_885_a on [32..64, 0..32].
        int rgb = ((x ^ y) & 1) == 0 ? 0xFF282828 : 0xFF3E3E3E;
        if (x < 32 && y < 16) {
          rgb = ((x + y) & 2) == 0 ? 0xFFF2C14E : 0xFFE09F3E;
        }
        if (x >= 24 && x < 39 && y < 7) {
          rgb = ((x + y) & 1) == 0 ? 0xFFD90429 : 0xFFFFCCD5;
        }
        if (x >= 32) {
          rgb = 0xFF4A6FA5;
        }
        img.setRGB(x, y, rgb);
      }
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    if (!ImageIO.write(img, "png", out)) {
      throw new IOException("failed to encode procedural skin PNG");
    }
    return out.toByteArray();
  }

  @Override
  public void close() throws IOException {
    closed = true;
    server.close();
    try {
      worker.join(2000L);
    } catch (InterruptedException ignored) {
      Thread.currentThread().interrupt();
    }
  }
}
