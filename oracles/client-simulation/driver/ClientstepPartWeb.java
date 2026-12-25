package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * {@code @ TICK fault part NAME} for what the game asks of servers that no longer exist: the sound files, a
 * player's skin, and whether the copy is paid. A stand-in on this host answers; nothing leaves it.
 */
final class ClientstepPartWeb {
  private static int paidAnswer;

  private ClientstepPartWeb() {
  }

  static String apply(net.minecraft.client.Minecraft mc, File runDir, String name) throws IOException {
    switch (name) {
      case "resource-thread":
        return resources(mc, new File(runDir, "part-resources"));
      case "skins":
        return skins(mc);
      case "paid":
        return paid(mc);
      default:
        return null;
    }
  }

  /** Answers every request with the bytes kept under the end of its path, or with 404. */
  private static final class Web extends Thread implements AutoCloseable {
    private final Map<String, byte[]> files = new TreeMap<>();
    private final StringBuilder asked = new StringBuilder();
    private final ServerSocket server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));

    Web() throws IOException {
      super("worldline-part-web");
      setDaemon(true);
    }

    @Override
    public void run() {
      while (!server.isClosed()) {
        try (Socket socket = server.accept()) {
          ByteArrayOutputStream head = new ByteArrayOutputStream();
          InputStream in = socket.getInputStream();
          while (!new String(head.toByteArray(), StandardCharsets.US_ASCII).endsWith("\r\n\r\n"))
            head.write(in.read());
          String path = new String(head.toByteArray(), StandardCharsets.US_ASCII).split(" ")[1];
          path = path.substring(path.lastIndexOf("part:") < 0 ? path.indexOf('/', 8) + 1 : 0);
          byte[] body = files.get(path);
          asked.append(path).append(body == null ? "! " : " ");
          socket.getOutputStream().write(("HTTP/1.0 " + (body == null ? "404 None" : "200 OK")
              + "\r\nContent-Length: " + (body == null ? 0 : body.length) + "\r\n\r\n")
              .getBytes(StandardCharsets.US_ASCII));
          if (body != null)
            socket.getOutputStream().write(body);
        } catch (IOException ended) {
          // closed: the part is over
        }
      }
    }

    @Override
    public void close() throws IOException {
      server.close();
      ClientstepPartWeb.join(this);
    }
  }

  static void join(Thread thread) {
    try {
      thread.join(20000L);
      ClientstepScript.require(!thread.isAlive(), "the thread does not end: " + thread.getName());
    } catch (InterruptedException error) {
      throw new IllegalStateException(error);
    }
  }

  private static String resources(net.minecraft.client.Minecraft mc, File dir) throws IOException {
    ProxySelector before = ProxySelector.getDefault();
    File blocked = new File(dir.getParentFile(), "part-blocked");
    Files.write(blocked.toPath(), new byte[1]);
    String refused = "made";
    try {
      new ThreadDownloadResources(blocked, mc);
    } catch (RuntimeException error) {
      refused = "refused";
    }
    try (Web web = new Web()) {
      final InetSocketAddress at = (InetSocketAddress) web.server.getLocalSocketAddress();
      ProxySelector.setDefault(new ProxySelector() {
        @Override
        public List<Proxy> select(URI uri) {
          return Collections.singletonList(new Proxy(Proxy.Type.HTTP, at));
        }

        @Override
        public void connectFailed(URI uri, SocketAddress address, IOException error) {
        }
      });
      web.files.put("MinecraftResources/", ("<List><Contents><Key>sound/</Key><Size>0</Size></Contents>"
          + entry("sound/part/a b1.ogg", 9000) + entry("newsound/part/c1.ogg", 3) + entry("music/part1.ogg", 4)
          + entry("music/part2.ogg", 5) + "</List>").getBytes(StandardCharsets.US_ASCII));
      web.files.put("MinecraftResources/sound/part/a%20b1.ogg", new byte[9000]);
      web.files.put("MinecraftResources/newsound/part/c1.ogg", new byte[3]);
      web.files.put("MinecraftResources/music/part1.ogg", new byte[4]);
      web.files.put("MinecraftResources/music/part2.ogg", new byte[4]); // another size than the list says
      web.start();
      StringBuilder out = new StringBuilder(refused);
      for (int start = 0; start < 4; start++) {
        ThreadDownloadResources thread = new ThreadDownloadResources(dir, mc);
        if (start == 2) { // the game closes while the first file comes in
          Files.delete(new File(thread.resourcesFolder, "sound/part/a b1.ogg").toPath());
          thread.closeMinecraft();
        }
        if (start == 3)
          System.setProperty("javax.xml.parsers.DocumentBuilderFactory", ClientstepPartXml.class.getName());
        thread.run();
        out.append(" | ").append(web.asked.toString().replace("MinecraftResources/", "").trim());
        web.asked.setLength(0);
      }
      return out + " | first=" + new File(dir, "resources/sound/part/a b1.ogg").length();
    } finally {
      System.clearProperty("javax.xml.parsers.DocumentBuilderFactory");
      ProxySelector.setDefault(before);
    }
  }

  private static String entry(String key, int size) {
    return "<Contents><Key>" + key + "</Key><Size>" + size + "</Size></Contents>";
  }

  private static String skins(net.minecraft.client.Minecraft mc) throws IOException {
    StringBuilder out = new StringBuilder();
    ImageBufferDownload reader = new ImageBufferDownload();
    out.append(reader.parseUserSkin(null) == null ? "none" : "picture");
    for (int kind = 0; kind < 5; kind++) {
      int[] pixels = reader.parseUserSkin(skin(kind)).getRGB(0, 0, 64, 32, null, 0, 64);
      out.append(' ').append(Integer.toHexString(java.util.Arrays.hashCode(pixels)));
    }
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    javax.imageio.ImageIO.write(skin(1), "png", png);
    RenderEngine engine = new RenderEngine(mc.texturePackList, mc.gameSettings);
    try (Web web = new Web()) {
      web.files.put("/skin.png", png.toByteArray());
      web.start();
      String url = "http://127.0.0.1:" + web.server.getLocalPort() + "/skin.png";
      out.append(" other=").append(engine.getTextureForDownloadableImage(url, null));
      engine.obtainImageData(url, reader);
      for (Thread thread : Thread.getAllStackTraces().keySet())
        if (thread instanceof ThreadDownloadImage)
          join(thread);
      for (int look = 0; look < 3; look++) {
        out.append(engine.getTextureForDownloadableImage(url, null) >= 0 ? " drawn" : " none");
        if (look == 1)
          engine.refreshTextures();
      }
      ThreadDownloadImageData again = engine.obtainImageData(url, reader);
      out.append(" uses=").append(again.referenceCount);
      engine.releaseImageData(url);
      engine.releaseImageData(url);
      engine.releaseImageData(url); // nobody holds it now
      out.append(" left=").append(again.referenceCount);
      engine.obtainImageData(url, reader);
      engine.releaseImageData(url); // let go before it was drawn once
    }
    return out.toString();
  }

  /** Solid; one clear pixel in the hat; a clear hat; twice the size and clear; one clear pixel below the hat. */
  private static BufferedImage skin(int kind) {
    int scale = kind == 3 ? 2 : 1;
    BufferedImage image = new BufferedImage(64 * scale, 32 * scale, BufferedImage.TYPE_INT_ARGB);
    for (int x = 0; x < image.getWidth(); x++)
      for (int y = 0; y < image.getHeight(); y++)
        image.setRGB(x, y, (kind == 3 || kind == 2 && x >= 32 && y < 16 ? 0 : 0xFF000000) | x << 8 | y);
    if (kind == 1)
      image.setRGB(40, 8, 0x00123456);
    if (kind == 4)
      image.setRGB(40, 20, 0x00123456);
    return image;
  }

  /** The login server answers 400 to an unpaid copy; then the screen says so. */
  private static String paid(net.minecraft.client.Minecraft mc) {
    URL.setURLStreamHandlerFactory(protocol -> !protocol.equals("https") ? null : new URLStreamHandler() {
      @Override
      protected URLConnection openConnection(URL url) {
        return new HttpURLConnection(url) {
          @Override public void connect() {}
          @Override public void disconnect() {}
          @Override public boolean usingProxy() { return false; }
          @Override public int getResponseCode() { return paidAnswer; }
        };
      }
    });
    StringBuilder out = new StringBuilder("unpaid=");
    boolean debug = mc.gameSettings.showDebugInfo;
    mc.gameSettings.showDebugInfo = true; // the line stands among these
    long before = net.minecraft.client.Minecraft.hasPaidCheckTime;
    for (int answer : new int[] {200, 400}) {
      paidAnswer = answer;
      new ThreadCheckHasPaid(mc).run();
      out.append(net.minecraft.client.Minecraft.hasPaidCheckTime);
      mc.guiAchievement.updateAchievementWindow();
      mc.ingameGUI.renderGameOverlay(0F, false, 0, 0);
      out.append(' ');
    }
    mc.gameSettings.showDebugInfo = debug;
    net.minecraft.client.Minecraft.hasPaidCheckTime = before;
    return out.toString().trim();
  }
}
