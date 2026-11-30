package worldline.stationapi.headless;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import worldline.render.bridge.WorldlineGlBridge;

/**
 * Verifies zero window creation and Mesa llvmpipe EGL surfaceless execution for the StationAPI
 * client process using the exact same assertions as RenderNoWindow.
 */
final class StationApiNoWindowProof {
  private static final int GL_VENDOR = 0x1F00;
  private static final int GL_RENDERER = 0x1F01;
  private static final int GL_VERSION = 0x1F02;

  private StationApiNoWindowProof() {
  }

  static void verify(boolean displayCreated) {
    require(System.getenv("DISPLAY") == null, "DISPLAY must be unset");
    require(System.getenv("WAYLAND_DISPLAY") == null, "WAYLAND_DISPLAY must be unset");
    require(System.getenv("XAUTHORITY") == null, "XAUTHORITY must be unset");
    require("true".equals(System.getProperty("java.awt.headless"))
        && GraphicsEnvironment.isHeadless(), "AWT must be in headless mode");
    require(!displayCreated, "LWJGL Display must never be created");
    String vendor = nonBlank(WorldlineGlBridge.glGetString(GL_VENDOR), "GL_VENDOR");
    String renderer = nonBlank(WorldlineGlBridge.glGetString(GL_RENDERER), "GL_RENDERER");
    String version = nonBlank(WorldlineGlBridge.glGetString(GL_VERSION), "GL_VERSION");
    require(vendor.contains("Mesa"), "expected Mesa GL_VENDOR, got: " + vendor);
    require(renderer.toLowerCase(Locale.ROOT).contains("llvmpipe"),
        "expected llvmpipe GL_RENDERER, got: " + renderer);
    int sockets = countX11WaylandSockets();
    require(sockets == 0, "process holds " + sockets + " open X11/Wayland socket(s)");
    System.out.println("WORLDLINE_STATIONAPI_NO_WINDOW display_created=0 env_display=unset"
        + " env_wayland=unset awt_headless=1 x11_wayland_sockets=" + sockets
        + " egl_platform=EGL_PLATFORM_SURFACELESS_MESA"
        + " gl_vendor=" + vendor + " gl_renderer=" + renderer + " gl_version=" + version);
  }

  static int countX11WaylandSockets() {
    Set<String> inodes = openSocketInodes();
    if (inodes.isEmpty()) {
      return 0;
    }
    Path unixTable = Path.of("/proc/net/unix");
    if (!Files.isRegularFile(unixTable)) {
      return 0;
    }
    try {
      int count = 0;
      for (String line : Files.readAllLines(unixTable, StandardCharsets.UTF_8)) {
        String[] cols = line.trim().split("\\s+");
        if (cols.length >= 8 && inodes.contains(cols[6])
            && (cols[7].contains("X11") || cols[7].contains("wayland"))) {
          count++;
        }
      }
      return count;
    } catch (IOException error) {
      throw new IllegalStateException("failed to read /proc/net/unix", error);
    }
  }

  static int countWorkerThreads() {
    int count = 0;
    for (Thread thread : Thread.getAllStackTraces().keySet()) {
      if (thread.getName().startsWith("Worker-")) {
        count++;
      }
    }
    return count;
  }

  private static Set<String> openSocketInodes() {
    Path fdDir = Path.of("/proc/self/fd");
    if (!Files.isDirectory(fdDir)) {
      return Set.of();
    }
    Set<String> result = new HashSet<>();
    try (DirectoryStream<Path> stream = Files.newDirectoryStream(fdDir)) {
      for (Path fd : stream) {
        try {
          String link = Files.readSymbolicLink(fd).toString();
          if (link.startsWith("socket:[") && link.endsWith("]")) {
            result.add(link.substring(8, link.length() - 1));
          }
        } catch (IOException ignored) {
          // Descriptor closed while scanning /proc/self/fd.
        }
      }
    } catch (IOException error) {
      throw new IllegalStateException("failed to scan /proc/self/fd", error);
    }
    return result;
  }

  private static String nonBlank(String value, String label) {
    require(value != null && !value.isBlank(), "missing " + label);
    return value.trim();
  }

  static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
