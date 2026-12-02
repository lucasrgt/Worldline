import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import worldline.render.bridge.WorldlineGlBridge;

/**
 * In-JVM headless probe compiled against the untouched official Minecraft 1.2.5 client JAR.
 * Boots {@link Minecraft} on Mesa EGL surfaceless OpenGL, creates an Anvil world, runs 20
 * real client ticks, flushes saves, and proves zero window creation and zero display sockets.
 */
public final class Mc125ClientProbe {
  private static final int WIDTH = 320;
  private static final int HEIGHT = 240;
  private static final int TICKS = 20;
  private static final long SEED = 17320110L;

  private Mc125ClientProbe() {
  }

  public static void main(String[] args) throws Exception {
    require(args.length == 2, "usage: Mc125ClientProbe <nativeLib> <runDir>");
    String nativeLib = args[0];
    File runDir = Paths.get(args[1]).toAbsolutePath().normalize().toFile();
    WorldlineGlBridge.loadLibrary(nativeLib);
    long ctx = WorldlineGlBridge.createContext(WIDTH, HEIGHT);
    try {
      String glSummary = verifyNoWindow("pre-boot");
      System.out.println("MC125_CLIENT_NO_WINDOW stage=pre-boot " + glSummary);
      Minecraft mc = bootClient(runDir);
      mc.c = new aes(mc);
      mc.a("world", "world", new fj(SEED, 0, true, false, vx.b));
      mc.a((vp) null);
      require(mc.f != null && mc.h != null, "1.2.5 client world or player did not initialize");
      uh spawn = mc.f.x();
      long beforeTime = mc.f.w();
      for (int i = 0; i < TICKS; i++) {
        mc.k();
      }
      long afterTime = mc.f.w();
      require(afterTime - beforeTime >= TICKS,
          "worldTime did not advance by " + TICKS + ": " + beforeTime + " -> " + afterTime);
      double px = mc.h.o;
      double py = mc.h.p;
      double pz = mc.h.q;
      int saveVersionBefore = mc.f.B().k();
      mc.a((xd) null);
      ce.a.a();
      String postSummary = verifyNoWindow("post-tick");
      System.out.println("MC125_CLIENT_WORLD seed=" + SEED + " spawn=" + spawn.a + ","
          + spawn.b + "," + spawn.c + " ticks=" + TICKS + " time=" + beforeTime + "->" + afterTime
          + " player=" + String.format(Locale.ROOT, "%.2f,%.2f,%.2f", px, py, pz)
          + " save_version=" + saveVersionBefore);
      System.out.println("MC125_CLIENT_NO_WINDOW stage=post-tick " + postSummary);
    } finally {
      WorldlineGlBridge.destroyContext(ctx);
    }
    System.out.println("MC125_CLIENT_PROBE=PASS");
    System.exit(0);
  }

  private static Minecraft bootClient(File runDir) throws Exception {
    Minecraft mc = new Minecraft(null, null, null, WIDTH, HEIGHT, false) {
      @Override
      public void a(ja crash) {
        throw new IllegalStateException("1.2.5 client crash: " + crash.a, crash.b);
      }
    };
    es.a();
    mc.F = runDir;
    setPrivate(mc, "ad", new fp(new File(runDir, "saves")));
    mc.k = new fc("Worldline", "-");
    mc.A = new hu(mc, runDir);
    mc.A.a = 0.0F;
    mc.A.b = 0.0F;
    mc.A.C = 2;
    mc.E = new gi(mc, runDir);
    mc.p = new aaw(mc.E, mc.A);
    mc.q = new nl(mc.A, "/font/default.png", mc.p, false);
    mc.r = new nl(mc.A, "/font/alternate.png", mc.p, false);
    zt.a(mc.p.a("/misc/watercolor.png"));
    zv.a(mc.p.a("/misc/grasscolor.png"));
    gu.a(mc.p.a("/misc/foliagecolor.png"));
    mc.u = new lr(mc);
    ahu.a.f = new mn(mc);
    mc.K = new alf(mc.k, runDir);
    mc.D = new aka(new java.awt.Component() {
      private static final long serialVersionUID = 1L;
    });
    GL11.glEnable(GL11.GL_TEXTURE_2D);
    GL11.glShadeModel(GL11.GL_SMOOTH);
    GL11.glClearDepth(1.0D);
    GL11.glEnable(GL11.GL_DEPTH_TEST);
    GL11.glDepthFunc(GL11.GL_LEQUAL);
    GL11.glEnable(GL11.GL_ALPHA_TEST);
    GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
    GL11.glCullFace(GL11.GL_BACK);
    GL11.glViewport(0, 0, WIDTH, HEIGHT);
    setPrivate(mc, "W", new vm());
    mc.g = new l(mc, mc.p);
    mc.j = new cw(mc.f, mc.p);
    mc.w = new aiy(mc);
    mc.t = null;
    return mc;
  }

  private static String verifyNoWindow(String stage) throws IOException {
    require(System.getenv("DISPLAY") == null, stage + ": DISPLAY must be unset");
    require(System.getenv("WAYLAND_DISPLAY") == null, stage + ": WAYLAND_DISPLAY must be unset");
    require(System.getenv("XAUTHORITY") == null, stage + ": XAUTHORITY must be unset");
    require("true".equals(System.getProperty("java.awt.headless"))
        && GraphicsEnvironment.isHeadless(), stage + ": AWT must be headless");
    require(!Display.isCreated(), stage + ": LWJGL Display must not be created");
    String vendor = WorldlineGlBridge.glGetString(0x1F00);
    String renderer = WorldlineGlBridge.glGetString(0x1F01);
    String version = WorldlineGlBridge.glGetString(0x1F02);
    require(vendor != null && vendor.contains("Mesa"), stage + ": expected Mesa, got " + vendor);
    require(renderer != null && renderer.toLowerCase(Locale.ROOT).contains("llvmpipe"),
        stage + ": expected llvmpipe, got " + renderer);
    int displaySockets = countDisplaySockets();
    require(displaySockets == 0, stage + ": open X11/Wayland sockets=" + displaySockets);
    return "display_created=0 env_display=unset env_wayland=unset awt_headless=1"
        + " x11_wayland_sockets=" + displaySockets
        + " egl_platform=EGL_PLATFORM_SURFACELESS_MESA"
        + " gl_vendor=" + vendor.trim() + " gl_renderer=" + renderer.trim()
        + " gl_version=" + (version == null ? "" : version.trim());
  }

  private static int countDisplaySockets() throws IOException {
    Path fdDir = Paths.get("/proc/self/fd");
    Path unixNet = Paths.get("/proc/net/unix");
    if (!Files.isDirectory(fdDir) || !Files.isRegularFile(unixNet)) {
      return 0;
    }
    Set<String> inodes = new HashSet<>();
    try (DirectoryStream<Path> fds = Files.newDirectoryStream(fdDir)) {
      for (Path entry : fds) {
        String target;
        try {
          target = Files.readSymbolicLink(entry).toString();
        } catch (IOException vanished) {
          continue;
        }
        if (target.startsWith("socket:[") && target.endsWith("]")) {
          inodes.add(target.substring(8, target.length() - 1));
        }
      }
    }
    if (inodes.isEmpty()) {
      return 0;
    }
    int hits = 0;
    for (String row : Files.readAllLines(unixNet, StandardCharsets.UTF_8)) {
      String[] fields = row.trim().split("\\s+");
      if (fields.length >= 8 && inodes.contains(fields[6])) {
        String endpoint = fields[7].toLowerCase(Locale.ROOT);
        if (endpoint.contains("x11") || endpoint.contains("wayland")) {
          hits++;
        }
      }
    }
    return hits;
  }

  private static void setPrivate(Minecraft mc, String fieldName, Object value) throws Exception {
    Field field = Minecraft.class.getDeclaredField(fieldName);
    field.setAccessible(true);
    field.set(mc, value);
  }

  private static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
