package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Harness-boundary client fault ops ({@code @ TICK fault SUB ...}): mutates files the client
 * opens ({@code options.txt}, {@code saves/}, {@code stats/}, {@code texturepacks/}), inspects
 * error screens, and hosts a loopback HTTP auth stub for offline handshake tests. Never modifies
 * game classes; always restores read-only permissions and proxy hooks via {@link #restoreAll()}.
 */
final class ClientstepFaults {
  private static final List<File> READ_ONLY = new ArrayList<File>();
  private static ProxySelector savedProxy;
  private static ServerSocket authServer;
  private static Thread authThread;

  private ClientstepFaults() {
  }

  static void trackReadOnly(File file) {
    READ_ONLY.add(file);
  }

  static void restoreAll() {
    for (int i = READ_ONLY.size() - 1; i >= 0; i--) {
      READ_ONLY.get(i).setWritable(true);
    }
    READ_ONLY.clear();
    stopAuthProxy();
  }

  static String apply(net.minecraft.client.Minecraft mc, File runDir, ClientstepConnect connect,
      String[] op) {
    ClientstepScript.require(op.length >= 2, "fault expects a sub-command");
    String echo = "i " + String.join(" ", op);
    try {
      switch (op[1]) {
        case "options":
          return echo + " " + options(mc, runDir, op);
        case "save":
          return echo + " " + ClientstepFaultSaves.apply(mc, runDir, op);
        case "stats":
          return echo + " " + ClientstepFaultStats.apply(runDir, op);
        case "texpack":
          return echo + " " + ClientstepFaultTexpack.apply(mc, runDir, op);
        case "screen-info":
          return echo + " " + screenInfo(mc);
        case "auth-proxy":
          return echo + " " + authProxy(op);
        case "part":
          return echo + " " + part(mc, runDir, op);
        case "connect":
          ClientstepScript.require(connect != null, "fault connect requires world connect");
          return echo + " " + connect.fault(op);
        default:
          throw new IllegalArgumentException("unknown fault sub-command: " + op[1]);
      }
    } catch (IOException error) {
      throw new IllegalStateException("fault op failed: " + echo, error);
    }
  }

  private static String part(net.minecraft.client.Minecraft mc, File runDir, String[] op) throws IOException {
    ClientstepScript.require(op.length >= 3, "fault part needs a name");
    if (op[2].equals("direct") || op[2].equals("craft"))
      return ClientstepPartOdd.direct(mc, op);
    String line = ClientstepPartFiles.apply(mc, runDir, op[2]);
    line = line == null ? ClientstepPartNet.apply(mc, op[2]) : line;
    line = line == null ? ClientstepPartData.apply(mc, op[2]) : line;
    line = line == null ? ClientstepPartSaves.apply(mc, op[2]) : line;
    line = line == null ? ClientstepPartSound.apply(mc, runDir, op[2]) : line;
    line = line == null ? ClientstepPartWeb.apply(mc, runDir, op[2]) : line;
    line = line == null ? ClientstepPartIso.apply(mc.theWorld, runDir, op[2]) : line;
    line = line == null ? ClientstepPartLoop.apply(mc, runDir, op[2]) : line;
    line = line == null ? ClientstepPartStart.apply(mc, runDir, op[2]) : line;
    line = line == null ? ClientstepPartOdd.apply(mc, op[2]) : line;
    ClientstepScript.require(line != null, "unknown fault part: " + op[2]);
    return line;
  }

  private static String options(net.minecraft.client.Minecraft mc, File runDir, String[] op)
      throws IOException {
    ClientstepScript.require(op.length >= 3, "fault options needs mode");
    File file = new File(runDir, "options.txt");
    File aside = new File(runDir, "options.txt.worldline-fault");
    switch (op[2]) {
      case "missing":
        return deleteOrBlock(file, aside, false) ? "1" : "0";
      case "corrupt": {
        if (file.isDirectory()) {
          Files.delete(file.toPath());
        }
        String bad = "no_colon_line\n"
            + "music:not_a_float\n"
            + "sound:false\n"
            + "music:true\n"
            + "mouseSensitivity:0.75\n"
            + "invertYMouse:true\n"
            + "viewDistance:not_an_int\n"
            + "viewDistance:1\n"
            + "guiScale:2\n"
            + "bobView:false\n"
            + "anaglyph3d:false\n"
            + "advancedOpengl:false\n"
            + "fpsLimit:1\n"
            + "difficulty:2\n"
            + "fancyGraphics:true\n"
            + "ao:true\n"
            + "skin:Default\n"
            + "lastServer:\n"
            + "lastServer:127.0.0.1_25565\n"
            + "unknownOption:42\n"
            + "key_key.forward:bad_key\n"
            + "key_key.forward:17\n";
        Files.write(file.toPath(), bad.getBytes(StandardCharsets.UTF_8));
        return "1";
      }
      case "block":
        return deleteOrBlock(file, aside, true) ? "1" : "0";
      case "restore":
        if (!file.isDirectory()) {
          return "0";
        }
        Files.delete(file.toPath());
        if (aside.exists()) {
          Files.move(aside.toPath(), file.toPath());
        }
        return "1";
      case "reload": {
        mc.gameSettings.loadOptions();
        GameSettings o = mc.gameSettings;
        return "music=" + Float.floatToRawIntBits(o.musicVolume)
            + " sound=" + Float.floatToRawIntBits(o.soundVolume)
            + " sens=" + Float.floatToRawIntBits(o.mouseSensitivity)
            + " inv=" + (o.invertMouse ? 1 : 0) + " dist=" + o.renderDistance
            + " scale=" + o.guiScale + " last=" + (o.lastServer.isEmpty() ? "-" : o.lastServer);
      }
      case "save":
        mc.gameSettings.saveOptions();
        return "1";
      default:
        throw new IllegalArgumentException("unknown fault options mode: " + op[2]);
    }
  }

  private static boolean deleteOrBlock(File file, File aside, boolean block) throws IOException {
    if (block) {
      if (file.isDirectory()) {
        return false;
      }
      if (file.exists()) {
        Files.deleteIfExists(aside.toPath());
        Files.move(file.toPath(), aside.toPath());
      }
      Files.createDirectories(file.toPath());
      return true;
    }
    if (file.isDirectory()) {
      Files.delete(file.toPath());
      return true;
    }
    return Files.deleteIfExists(file.toPath());
  }

  static void clearTree(File dir) throws IOException {
    File[] children = dir.listFiles();
    if (children == null) {
      return;
    }
    for (File child : children) {
      child.setWritable(true);
      if (child.isDirectory()) {
        clearTree(child);
      }
      Files.deleteIfExists(child.toPath());
    }
  }

  private static String screenInfo(net.minecraft.client.Minecraft mc) {
    GuiScreen screen = mc.currentScreen;
    if (screen == null) {
      return "-";
    }
    if (screen instanceof GuiConnectFailed) {
      String msg = String.valueOf(ClientstepReflect.get(screen, GuiConnectFailed.class,
          "@f:net/minecraft/src/GuiConnectFailed:errorMessage"));
      String detail = String.valueOf(ClientstepReflect.get(screen, GuiConnectFailed.class,
          "@f:net/minecraft/src/GuiConnectFailed:errorDetail"));
      detail = detail.replaceAll("127\\.0\\.0\\.1:[0-9]+", "127.0.0.1:PORT")
          .replaceAll("serverId=[0-9a-fA-F-]+", "serverId=HASH");
      return "connectfailed|" + msg.replace(' ', '_') + "|" + detail.replace(' ', '_');
    }
    if (screen instanceof GuiMainMenu) {
      return "mainmenu";
    }
    if (screen instanceof GuiConnecting) {
      return "connecting";
    }
    if (screen instanceof GuiDownloadTerrain) {
      return "terrain";
    }
    if (screen instanceof GuiSelectWorld) {
      return "selectworld";
    }
    if (screen instanceof GuiMultiplayer) {
      return "multiplayer";
    }
    if (screen instanceof GuiTexturePacks) {
      return "texpacks";
    }
    return "other";
  }

  private static String authProxy(String[] op) throws IOException {
    ClientstepScript.require(op.length >= 3, "fault auth-proxy needs ok|deny|error|off");
    stopAuthProxy();
    if ("off".equals(op[2])) {
      return "off";
    }
    final String response;
    if ("ok".equals(op[2])) {
      response = "HTTP/1.0 200 OK\r\nConnection: close\r\n\r\nOK\r\n";
    } else if ("deny".equals(op[2])) {
      response = "HTTP/1.0 200 OK\r\nConnection: close\r\n\r\nBad login\r\n";
    } else if ("error".equals(op[2])) {
      response = "HTTP/1.0 500 Error\r\nConnection: close\r\n\r\n";
    } else {
      throw new IllegalArgumentException("unknown auth-proxy mode: " + op[2]);
    }
    savedProxy = ProxySelector.getDefault();
    final ServerSocket server = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
    authServer = server;
    authThread = new Thread(new Runnable() {
      @Override
      public void run() {
        try {
          Socket sock = server.accept();
          try {
            OutputStream out = sock.getOutputStream();
            out.write(response.getBytes(StandardCharsets.US_ASCII));
            out.flush();
          } finally {
            sock.close();
          }
        } catch (IOException ignored) {
          // stopped
        }
      }
    }, "worldline-auth-stub");
    authThread.setDaemon(true);
    authThread.start();
    final InetSocketAddress addr = new InetSocketAddress("127.0.0.1", server.getLocalPort());
    ProxySelector.setDefault(new ProxySelector() {
      @Override
      public List<Proxy> select(URI uri) {
        return Collections.singletonList(new Proxy(Proxy.Type.HTTP, addr));
      }

      @Override
      public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
      }
    });
    return op[2];
  }

  private static void stopAuthProxy() {
    if (authServer != null) {
      try {
        authServer.close();
      } catch (IOException ignored) {
      }
      authServer = null;
    }
    if (authThread != null) {
      try {
        authThread.join(2000L);
      } catch (InterruptedException ignored) {
        Thread.currentThread().interrupt();
      }
      authThread = null;
    }
    if (savedProxy != null) {
      ProxySelector.setDefault(savedProxy);
      savedProxy = null;
    }
  }
}
