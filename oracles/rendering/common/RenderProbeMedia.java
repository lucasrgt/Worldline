import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Name-independent probe ops for downloadable skin/cloak textures (served strictly over
 * localhost {@code 127.0.0.1} with first-party procedural PNGs and deferred main-thread
 * {@code ThreadDownloadImage} drain), remote-player sleeping pose, and wall-sign edit screens.
 */
final class RenderProbeMedia {
  private static final String MC = RenderProbe.MC;
  private static final String SRC = "net/minecraft/src/";
  private final RenderProbe probe;
  private final Map<String, String> urls = new HashMap<String, String>();

  RenderProbeMedia(RenderProbe probe) {
    this.probe = probe;
  }

  boolean apply(String[] op) throws Exception {
    switch (op[0]) {
      case "download-skin":
        downloadSkin(op[1], op[2]);
        break;
      case "release-skin":
        releaseSkin(op[1], op[2]);
        break;
      case "sleep-other":
        sleepOther(op[1], Integer.parseInt(op[2]), Integer.parseInt(op[3]),
            Integer.parseInt(op[4]));
        break;
      case "edit-sign-at":
        editSignAt(Integer.parseInt(op[1]), Integer.parseInt(op[2]), Integer.parseInt(op[3]));
        break;
      default:
        return false;
    }
    return true;
  }

  private void downloadSkin(String who, String kind) throws Exception {
    boolean skin = "skin".equals(kind);
    if (!skin && !"cloak".equals(kind)) {
      throw new IllegalArgumentException("download-skin kind must be skin or cloak: " + kind);
    }
    Object player = findPlayer(who);
    byte[] png = proceduralPng(skin);
    ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
    int port = server.getLocalPort();
    String url = "http://127.0.0.1:" + port + "/" + kind + ".png";
    Thread responder = startLoopbackServer(server, png);
    try {
      Object engine = probe.names.get(probe.mc, MC, "renderEngine");
      Object buffer = skin ? probe.names.cls(SRC + "ImageBufferDownload")
          .getDeclaredConstructor().newInstance() : null;
      probe.names.call(engine, SRC + "RenderEngine", "obtainImageData",
          "(Ljava/lang/String;L" + SRC + "ImageBuffer;)L" + SRC + "ThreadDownloadImageData;",
          url, buffer);
      RenderDeferred.drain();
    } finally {
      responder.join(5000L);
      server.close();
    }
    if (skin) {
      probe.names.set(player, SRC + "Entity", "skinUrl", url);
    } else {
      probe.names.set(player, SRC + "EntityPlayer", "playerCloakUrl", url);
    }
    urls.put(who + ":" + kind, url);
    probe.lines.add("media download-skin " + who + " " + kind + " bytes=" + png.length);
  }

  private void releaseSkin(String who, String kind) {
    String url = urls.remove(who + ":" + kind);
    if (url == null) {
      throw new IllegalStateException("no downloaded url for " + who + ":" + kind);
    }
    Object engine = probe.names.get(probe.mc, MC, "renderEngine");
    probe.names.call(engine, SRC + "RenderEngine", "releaseImageData",
        "(Ljava/lang/String;)V", url);
    probe.lines.add("media release-skin " + who + " " + kind);
  }

  private void sleepOther(String username, int bx, int by, int bz) {
    Object player = findPlayer(username);
    Object status = probe.names.call(player, SRC + "EntityPlayer", "sleepInBedAt",
        "(III)L" + SRC + "EnumStatus;", bx, by, bz);
    probe.lines.add("media sleep-other " + username + " at=" + bx + "," + by + "," + bz
        + " status=" + status);
  }

  private void editSignAt(int x, int y, int z) throws Exception {
    Object world = probe.names.get(probe.mc, MC, "theWorld");
    Object tile = probe.names.call(world, SRC + "World", "getBlockTileEntity",
        "(III)L" + SRC + "TileEntity;", x, y, z);
    if (tile == null) {
      throw new IllegalStateException("no tile entity at " + x + "," + y + "," + z);
    }
    Object gui = probe.names.cls(SRC + "GuiEditSign")
        .getConstructor(probe.names.cls(SRC + "TileEntitySign"))
        .newInstance(tile);
    probe.names.call(probe.mc, MC, "displayGuiScreen", "(L" + SRC + "GuiScreen;)V", gui);
    probe.lines.add("media edit-sign-at " + x + "," + y + "," + z);
    probe.dump();
  }

  private Object findPlayer(String who) {
    if ("camera".equals(who)) {
      return probe.names.get(probe.mc, MC, "thePlayer");
    }
    Object world = probe.names.get(probe.mc, MC, "theWorld");
    List<?> entities = (List<?>) probe.names.get(world, SRC + "World", "loadedEntityList");
    for (Object entity : entities) {
      if (probe.names.isInstance(SRC + "EntityPlayer", entity)) {
        Object name = probe.names.get(entity, SRC + "EntityPlayer", "username");
        if (who.equals(name)) {
          return entity;
        }
      }
    }
    throw new IllegalStateException("player not found: " + who);
  }

  private static Thread startLoopbackServer(final ServerSocket server, final byte[] png) {
    Thread thread = new Thread(new Runnable() {
      @Override
      public void run() {
        try {
          server.setSoTimeout(5000);
          try (Socket sock = server.accept()) {
            InputStream in = sock.getInputStream();
            byte[] buf = new byte[512];
            int prev = 0;
            int crlf = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
              for (int i = 0; i < n; i++) {
                int b = buf[i] & 0xFF;
                if (prev == '\r' && b == '\n') {
                  crlf++;
                  if (crlf >= 2) {
                    break;
                  }
                } else if (b != '\r') {
                  crlf = 0;
                }
                prev = b;
              }
              if (crlf >= 2) {
                break;
              }
            }
            OutputStream out = sock.getOutputStream();
            String header = "HTTP/1.0 200 OK\r\nContent-Type: image/png\r\nContent-Length: "
                + png.length + "\r\nConnection: close\r\n\r\n";
            out.write(header.getBytes(StandardCharsets.US_ASCII));
            out.write(png);
            out.flush();
          }
        } catch (Exception ignored) {
          // Socket closed or timed out after drain.
        }
      }
    }, "worldline-loopback-png");
    thread.setDaemon(true);
    thread.start();
    return thread;
  }

  /** First-party geometric 64x32 procedural PNG (cloak banner or skin/ears pattern). */
  private static byte[] proceduralPng(boolean skin) throws Exception {
    BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < 32; y++) {
      for (int x = 0; x < 64; x++) {
        int argb;
        if (skin) {
          boolean ears = x >= 24 && x < 38 && y < 14;
          int r = ears ? 220 : (((x / 4 + y / 4) & 1) == 0 ? 64 : 184);
          int g = ears ? 48 : (((x / 4 + y / 4) & 1) == 0 ? 128 : 160);
          int b = ears ? 48 : 210;
          argb = 0xFF000000 | (r << 16) | (g << 8) | b;
        } else {
          boolean stripe = ((x + y) / 3 & 1) == 0;
          int r = stripe ? 180 : 32;
          int g = stripe ? 32 : 80;
          int b = stripe ? 48 : 200;
          argb = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        image.setRGB(x, y, argb);
      }
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(image, "png", out);
    return out.toByteArray();
  }
}
