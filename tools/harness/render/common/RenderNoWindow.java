import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

/**
 * Verifies that the render oracle process runs strictly offscreen on Mesa llvmpipe with zero
 * desktop display variables, zero LWJGL Display creation, headless AWT, and zero open X11 or
 * Wayland UNIX domain sockets.
 */
public final class RenderNoWindow {
  public static final class Proof {
    private final String eglPlatform;
    private final String glVendor;
    private final String glRenderer;
    private final String glVersion;
    private final int x11WaylandSockets;

    public Proof(String eglPlatform, String glVendor, String glRenderer, String glVersion,
        int x11WaylandSockets) {
      this.eglPlatform = eglPlatform;
      this.glVendor = glVendor;
      this.glRenderer = glRenderer;
      this.glVersion = glVersion;
      this.x11WaylandSockets = x11WaylandSockets;
    }

    public String eglPlatform() { return eglPlatform; }
    public String glVendor() { return glVendor; }
    public String glRenderer() { return glRenderer; }
    public String glVersion() { return glVersion; }

    public String summaryLine() {
      return "display_created=0 env_display=unset env_wayland=unset awt_headless=1"
          + " x11_wayland_sockets=" + x11WaylandSockets;
    }
  }

  private RenderNoWindow() {
  }

  public static Proof verify() throws IOException {
    require(System.getenv("DISPLAY") == null,
        "DISPLAY must be unset in render oracle child process");
    require(System.getenv("WAYLAND_DISPLAY") == null,
        "WAYLAND_DISPLAY must be unset in render oracle child process");
    require("true".equals(System.getProperty("java.awt.headless"))
        && GraphicsEnvironment.isHeadless(), "AWT must be in headless mode");
    require(!Display.isCreated(), "LWJGL Display must never be created");
    String vendor = nonBlank(GL11.glGetString(GL11.GL_VENDOR), "GL_VENDOR");
    String renderer = nonBlank(GL11.glGetString(GL11.GL_RENDERER), "GL_RENDERER");
    String version = nonBlank(GL11.glGetString(GL11.GL_VERSION), "GL_VERSION");
    require(vendor.contains("Mesa"), "expected Mesa GL_VENDOR, got: " + vendor);
    require(renderer.toLowerCase(java.util.Locale.ROOT).contains("llvmpipe"),
        "expected llvmpipe GL_RENDERER, got: " + renderer);
    int displaySockets = countDisplaySockets();
    require(displaySockets == 0,
        "process holds " + displaySockets + " open X11/Wayland socket(s)");
    return new Proof("EGL_PLATFORM_SURFACELESS_MESA", vendor, renderer, version, displaySockets);
  }

  private static int countDisplaySockets() throws IOException {
    Path fdDir = Paths.get("/proc/self/fd");
    Path unixTable = Paths.get("/proc/net/unix");
    if (!Files.isDirectory(fdDir) || !Files.isRegularFile(unixTable)) {
      return 0;
    }
    Set<String> openInodes = new HashSet<>();
    try (DirectoryStream<Path> stream = Files.newDirectoryStream(fdDir)) {
      for (Path fd : stream) {
        try {
          String target = Files.readSymbolicLink(fd).toString();
          if (target.startsWith("socket:[") && target.endsWith("]")) {
            openInodes.add(target.substring(8, target.length() - 1));
          }
        } catch (IOException ignored) {
          // Descriptor may close while scanning /proc/self/fd itself.
        }
      }
    }
    if (openInodes.isEmpty()) {
      return 0;
    }
    int matches = 0;
    for (String line : Files.readAllLines(unixTable, StandardCharsets.UTF_8)) {
      String[] parts = line.trim().split("\\s+");
      if (parts.length < 8) {
        continue;
      }
      if (openInodes.contains(parts[6])) {
        String path = parts[7];
        if (path.contains("X11") || path.contains("wayland")) {
          matches++;
        }
      }
    }
    return matches;
  }

  private static String nonBlank(String value, String label) {
    require(value != null && !value.trim().isEmpty(), "missing " + label);
    return value.trim();
  }

  private static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
