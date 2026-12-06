package net.minecraft.src;

import java.awt.BorderLayout;
import java.awt.Canvas;
import java.awt.Dimension;
import java.awt.Frame;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Real-window driver: runs a {@code client-script 1} through the vanilla Minecraft.run loop with the
 * real LWJGL Display, Keyboard, Mouse and OpenAL, inside the private X display the runner started
 * (ClientstepWindowDisplay). It builds the window exactly as Minecraft.startMainThread does (a
 * Frame with an 854 x 480 Canvas, the game on "Minecraft main thread" at priority 10), and
 * ClientstepWindowHooks drives each frame. The same bytecode, remapped, drives the official JAR.
 *
 * <p>Usage (through ClientstepLauncher with {@code -Dclientstep.window=1}):
 * {@code ClientstepWindowMain SCRIPT TRACE RUN_DIR [scene]}. With {@code scene} no world loads:
 * the title screen renders after one tick and its framebuffer is written instead of a trace.
 */
public final class ClientstepWindowMain {
  private ClientstepWindowMain() {
  }

  /** Minecraft with the vanilla canvas window; a crash report fails the run. */
  static final class Client extends net.minecraft.client.Minecraft {
    private final ClientstepWindowHooks hooks;

    Client(Frame frame, Canvas canvas, ClientstepWindowHooks hooks, SoundManager sound) {
      super(frame, canvas, null, ClientstepBoundaries.Client.WIDTH, ClientstepBoundaries.Client.HEIGHT, false);
      this.hooks = hooks;
      sndManager = sound; // before startGame, so loadSoundSettings opens the recording SoundManager
    }

    @Override
    public void startGame() throws org.lwjgl.LWJGLException {
      try {
        super.startGame();
        hooks.started();
      } catch (java.io.IOException | InterruptedException error) {
        throw new IllegalStateException("window start failed", error);
      }
    }

    @Override
    public void displayUnexpectedThrowable(UnexpectedThrowable error) {
      ClientstepWindowHooks.fail(new IllegalStateException("client crashed: " + error.description, error.exception));
    }
  }

  public static void main(String[] arguments) throws Exception {
    ClientstepScript.require(arguments.length == 3 || arguments.length == 4
        && java.util.Arrays.asList("scene", "click", "control").contains(arguments[3]),
        "usage: SCRIPT TRACE RUN_DIR [scene|click|control]");
    boolean scene = arguments.length == 4;
    ClientstepScript.require(javaFeature() >= 8, "the client lockstep requires JDK 8+");
    ClientstepScript.require("1".equals(System.getProperty("clientstep.window")),
        "the launcher is not in window mode");
    privateDisplay();
    byte[] bytes = Files.readAllBytes(Paths.get(arguments[0]));
    ClientstepScript script = ClientstepScript.parse(new String(bytes, StandardCharsets.UTF_8));
    ClientstepScript.require(script.render.equals("frames"), "the real loop always renders: use render frames");
    ClientstepScript.require(script.trace <= 4, "trace 5 (stats files) is headless only");
    for (int tick = 0; tick <= script.ticks; tick++)
      for (String[] op : script.inputs(tick))
        ClientstepScript.require(!op[0].equals("rejoin"), "rejoin is headless only");
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
    ClientstepReflect.math().setSeed(script.mathSeed);
    ClientstepRandom.configure(script);
    // a scene starts at the render oracle's instant (RenderClock), so the title splash is not a dated one
    ClientstepClock.window(scene ? 1310040000000L : ClientstepClock.START);
    ClientstepScript.require(new File(arguments[2]).isDirectory(), "the run directory is missing");
    ClientstepWindowHooks hooks = new ClientstepWindowHooks(script, bytes, Paths.get(arguments[1]),
        scene ? arguments[3] : "");
    // Minecraft.startMainThread, with the fixed session name of the headless driver
    Frame frame = new Frame("Minecraft");
    Canvas canvas = new Canvas();
    frame.setLayout(new BorderLayout());
    frame.add(canvas, "Center");
    canvas.setPreferredSize(new Dimension(ClientstepBoundaries.Client.WIDTH, ClientstepBoundaries.Client.HEIGHT));
    frame.pack();
    frame.setLocationRelativeTo(null);
    Client mc = new Client(frame, canvas, hooks, hooks.sound);
    hooks.bind(mc);
    Thread thread = new Thread(mc, "Minecraft main thread");
    thread.setPriority(10);
    mc.minecraftUri = "www.minecraft.net";
    mc.session = new Session("Worldline", "-");
    thread.setUncaughtExceptionHandler((failed, error) -> ClientstepWindowHooks.fail(error));
    frame.setVisible(true);
    thread.start();
    thread.join();
    ClientstepWindowHooks.fail(new IllegalStateException("Minecraft.run returned before the script ended"));
  }

  /**
   * Fails closed unless DISPLAY is the private display the runner started and named in
   * WORLDLINE_PRIVATE_DISPLAY, and no Wayland display is reachable.
   */
  private static void privateDisplay() {
    String display = System.getenv("DISPLAY"), marker = System.getenv("WORLDLINE_PRIVATE_DISPLAY");
    ClientstepScript.require(display != null && display.equals(marker),
        "DISPLAY is not the runner's private display");
    ClientstepScript.require(display.matches(":9[0-9]"), "the private display is :90 to :99");
    ClientstepScript.require(System.getenv("WAYLAND_DISPLAY") == null, "WAYLAND_DISPLAY is set");
    ClientstepScript.require(!java.awt.GraphicsEnvironment.isHeadless(), "AWT is headless");
  }

  private static int javaFeature() {
    String spec = System.getProperty("java.specification.version", "0");
    return Integer.parseInt(spec.startsWith("1.") ? spec.substring(2) : spec);
  }
}
