package net.minecraft.src;

import java.awt.Canvas;
import java.io.File;
import java.net.URL;
import java.util.function.IntConsumer;
import net.minecraft.client.MinecraftApplet;
import org.lwjgl.opengl.Display;

/**
 * A second game object for the parts that play {@code Minecraft.run} and {@code startGame} themselves
 * ({@link ClientstepPartLoop}, {@link ClientstepPartStart}). The window is the headless stand-in for LWJGL's
 * Display, so a part decides when it closes, loses focus or changes size; the exit the game asks for is refused.
 */
final class ClientstepPartGame extends net.minecraft.client.Minecraft {
  boolean starts; // startGame runs the vanilla body
  RuntimeException refuses;
  Runnable tick;
  int crashes, ticks;

  ClientstepPartGame(Canvas canvas, MinecraftApplet applet, int width, int height, boolean full) {
    super(null, canvas, applet, width, height, full);
    session = new Session("Worldline", "-");
  }

  @Override
  public void startGame() throws org.lwjgl.LWJGLException {
    if (refuses != null)
      throw refuses;
    if (starts)
      super.startGame();
  }

  @Override
  public void runTick() {
    ticks++;
    if (tick != null)
      tick.run();
  }

  @Override
  public void displayUnexpectedThrowable(UnexpectedThrowable error) {
    crashes++;
  }

  /** What the running client has already made; the world only when a part asks for it. */
  ClientstepPartGame share(net.minecraft.client.Minecraft mc) {
    gameSettings = mc.gameSettings;
    texturePackList = mc.texturePackList;
    renderEngine = mc.renderEngine;
    fontRenderer = mc.fontRenderer;
    entityRenderer = new EntityRenderer(this);
    statFileWriter = mc.statFileWriter;
    mouseHelper = mc.mouseHelper;
    renderGlobal = mc.renderGlobal;
    effectRenderer = mc.effectRenderer;
    ingameGUI = new GuiIngame(this);
    return this;
  }

  /**
   * {@code Minecraft.run} with a clock of its own that goes one tick further at each frame. {@code frames} hears
   * each poll of the window, counted from 1. The answer is E when the game asked to end the process.
   */
  String play(IntConsumer frames) {
    long[] clock = ClientstepClock.apart(ClientstepClock.START, 0L);
    int[] frame = {0};
    SecurityManager guard = System.getSecurityManager();
    Display.worldlineFrame = () -> {
      ClientstepClock.advance();
      ClientstepScript.require(++frame[0] < 200, "the loop does not end");
      frames.accept(frame[0]);
    };
    System.setSecurityManager(new NoExit());
    String end = "returned";
    try {
      run();
    } catch (Exit asked) {
      end = "exit";
    } finally {
      System.setSecurityManager(guard);
      Display.worldlineReset();
      ClientstepClock.restore(clock);
    }
    return end + "/" + frame[0] + "/" + ticks;
  }

  static final class Exit extends SecurityException {
    private static final long serialVersionUID = 1L;
  }

  static final class NoExit extends SecurityManager {
    @Override
    public void checkPermission(java.security.Permission permission) {
    }

    @Override
    public void checkExit(int status) {
      throw new Exit();
    }
  }

  /** The page's applet, made without a desktop: only its answers to the game are used. */
  static final class Applet extends MinecraftApplet {
    private static final long serialVersionUID = 1L;
    private java.util.HashMap<String, String> parameters;
    private boolean active;
    private int port;

    static Applet create(boolean active, int port, String... parameters) {
      Applet applet = ClientstepReflect.allocate(Applet.class);
      applet.active = active;
      applet.port = port;
      applet.parameters = new java.util.HashMap<>();
      for (String parameter : parameters)
        applet.parameters.put(parameter.split("=")[0], parameter.split("=")[1]);
      return applet;
    }

    @Override
    public boolean isActive() {
      return active;
    }

    @Override
    public String getParameter(String name) {
      return parameters.get(name);
    }

    @Override
    public URL getDocumentBase() {
      try {
        return new URL("http", "127.0.0.1", port, "/");
      } catch (java.net.MalformedURLException error) {
        throw new IllegalStateException(error);
      }
    }
  }

  static File folder(File runDir, String name) {
    File folder = new File(runDir, name);
    ClientstepScript.require(folder.isDirectory() || folder.mkdirs(), "cannot create " + folder);
    return folder;
  }
}
