package net.minecraft.src;

import java.awt.Canvas;
import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.MinecraftApplet;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

/**
 * {@code @ TICK fault part NAME}: {@code start-modes} runs the vanilla {@code Minecraft.startGame} in each kind of
 * window, {@code start-applet} the page that holds the game, {@code start-main} its command line,
 * {@code unfocused} a tick and a frame while the window has no focus, {@code frame-limits} the waits of a
 * limited frame rate, and {@code closing-load} a loading screen while the window closes.
 */
final class ClientstepPartStart {
  private ClientstepPartStart() {
  }

  static String apply(net.minecraft.client.Minecraft mc, File runDir, String name) {
    Object current = get(null, "@f:net/minecraft/client/Minecraft:theMinecraft");
    try {
      switch (name) {
        case "start-modes":
          return modes(ClientstepPartGame.folder(runDir, "part-start"));
        case "start-applet":
          return applet(mc);
        case "start-main":
          return main();
        case "unfocused":
          return unfocused(mc, ClientstepPartGame.folder(runDir, "part-reload"));
        case "frame-limits":
          return limits(mc);
        case "closing-load":
          return closing(mc);
        default:
          return null;
      }
    } finally {
      set(null, "@f:net/minecraft/client/Minecraft:theMinecraft", current);
      Display.worldlineReset();
    }
  }

  private static Object get(Object game, String field) {
    return ClientstepReflect.get(game, net.minecraft.client.Minecraft.class, field);
  }

  private static void set(Object game, String field, Object value) {
    ClientstepReflect.set(game, net.minecraft.client.Minecraft.class, field, value);
  }

  /** A canvas that has a picture to draw on, or none yet. */
  private static final class Shown extends Canvas {
    private static final long serialVersionUID = 1L;
    private final boolean ready;

    Shown(boolean ready) {
      this.ready = ready;
    }

    @Override
    public Graphics getGraphics() {
      return ready ? new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB).createGraphics() : null;
    }
  }

  /** The sound server is out of reach here, so the thread that asks it only reads the local folder. */
  private static String modes(File folder) {
    Object before = get(null, "@f:net/minecraft/client/Minecraft:minecraftDir");
    ItemRenderer hand = RenderManager.instance.itemRenderer;
    ProxySelector proxy = ProxySelector.getDefault();
    ProxySelector.setDefault(new ProxySelector() {
      @Override
      public List<Proxy> select(URI uri) {
        return Collections.singletonList(new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", 9)));
      }

      @Override
      public void connectFailed(URI uri, SocketAddress address, IOException error) {
      }
    });
    set(null, "@f:net/minecraft/client/Minecraft:minecraftDir", folder);
    StringBuilder out = new StringBuilder();
    Object[][] tries = {{new Shown(true), 854, 480}, {new Shown(false), 854, 480}, {null, 1280, 720}, {null, 0, 720},
        {null, 1280, 0}, {null, 854, 480}};
    try {
      for (int one = 0; one < tries.length; one++) {
        boolean full = one >= 2 && one <= 4;
        ClientstepPartGame game = new ClientstepPartGame((Canvas) tries[one][0], null, 854, 480, full);
        game.starts = true;
        Display.worldlineDesktop = new DisplayMode((Integer) tries[one][1], (Integer) tries[one][2]);
        Display.worldlineRefuse = one == 5 ? 1 : 0; // the second try, a second later, succeeds
        if (one == 1)
          game.setServer("127.0.0.1", 9); // straight to a server, which is not there
        game.startGame();
        out.append(game.displayWidth).append('x').append(game.displayHeight);
        for (Thread thread : Thread.getAllStackTraces().keySet())
          if (thread instanceof ThreadDownloadResources || thread instanceof ThreadConnectToServer)
            ClientstepPartWeb.join(thread);
        out.append(game.currentScreen instanceof GuiMainMenu ? "menu "
            : game.currentScreen instanceof GuiConnectFailed ? "failed " : "other ");
      }
    } catch (org.lwjgl.LWJGLException error) {
      throw new IllegalStateException(error);
    } finally {
      set(null, "@f:net/minecraft/client/Minecraft:minecraftDir", before);
      RenderManager.instance.itemRenderer = hand;
      ProxySelector.setDefault(proxy);
    }
    return out.toString().trim();
  }

  private static String applet(net.minecraft.client.Minecraft mc) {
    StringBuilder out = new StringBuilder();
    for (String alone : new String[] {"a=b", "stand-alone=true", "stand-alone=false"}) {
      ClientstepPartGame game = new ClientstepPartGame(null, ClientstepPartGame.Applet.create(true, 0, alone), 854,
          480,
          false);
      out.append(game.hideQuitButton ? 1 : 0);
    }
    String[][] pages = {{"a=b"}, {"fullscreen=true", "username=part", "server=part"},
        {"fullscreen=no", "username=part", "sessionid=1", "server=part", "port=5"},
        {"username=part", "sessionid=1", "mppass=2"}};
    for (int page = 0; page < pages.length; page++) {
      MinecraftApplet applet = ClientstepPartGame.Applet.create(true, page == 1 ? 80 : -1, pages[page]);
      try {
        applet.init();
      } catch (NullPointerException last) {
        // its last lines put the canvas into the page, and there is no page
      }
      net.minecraft.client.Minecraft made = game(applet);
      out.append(' ').append(made.minecraftUri).append('/').append(made.session.username).append('/')
          .append(made.session.mpPassParameter).append('/')
          .append(get(made, "@f:net/minecraft/client/Minecraft:serverName")).append('/')
          .append(get(made, "@f:net/minecraft/client/Minecraft:fullscreen"));
    }
    MinecraftApplet applet = ClientstepPartGame.Applet.create(true, 0);
    applet.start(); // the page has not made the game yet
    applet.stop();
    ClientstepPartGame game = new ClientstepPartGame(null, null, 854, 480, false).share(mc);
    game.refuses = new IllegalStateException("part");
    ClientstepReflect.set(applet, MinecraftApplet.class, "@f:net/minecraft/client/MinecraftApplet:mc", game);
    applet.stop();
    out.append(" paused=").append(game.isGamePaused);
    applet.start();
    out.append(',').append(game.isGamePaused);
    applet.startMainThread();
    applet.startMainThread(); // it runs already
    applet.shutdown();
    applet.shutdown(); // it has ended
    return out + " crashes=" + game.crashes;
  }

  private static net.minecraft.client.Minecraft game(MinecraftApplet applet) {
    return (net.minecraft.client.Minecraft) ClientstepReflect.get(applet, MinecraftApplet.class,
        "@f:net/minecraft/client/MinecraftApplet:mc");
  }

  /** The command line is read; then this host has no desktop for the frame. */
  private static String main() {
    StringBuilder out = new StringBuilder("main=");
    for (String[] words : new String[][] {{}, {"part"}, {"part", "1"}})
      try {
        net.minecraft.client.Minecraft.main(words);
        out.append("open ");
      } catch (java.awt.HeadlessException none) {
        out.append("headless ");
      }
    return out.toString().trim();
  }

  private static String unfocused(net.minecraft.client.Minecraft mc, File folder) {
    StringBuilder out = new StringBuilder();
    SoundManager sounds = mc.sndManager;
    Display.worldlineActive = false;
    mc.inGameHasFocus = false;
    mc.setIngameFocus();
    out.append("focus=").append(mc.inGameHasFocus);
    Mouse.worldlinePush(0, true, 0, 10, 10); // with the button down, but not in the game
    mc.runTick();
    Mouse.worldlinePush(1, true, 0, 10, 10);
    set(mc, "@f:net/minecraft/client/Minecraft:mouseTicksRan", Integer.valueOf(-100));
    Mouse.worldlinePush(1, false, 0, 10, 10);
    mc.runTick();
    Mouse.worldlinePush(1, true, 0, 10, 10);
    set(mc, "@f:net/minecraft/client/Minecraft:systemTime", Long.valueOf(ClientstepClock.millis() - 1000L));
    mc.runTick(); // the event is late, so it is dropped
    Mouse.worldlinePush(0, false, 0, 10, 10);
    Mouse.worldlinePush(1, false, 0, 10, 10);
    mc.runTick();
    out.append(',').append(mc.inGameHasFocus);
    ClientstepReflect.set(mc.entityRenderer, EntityRenderer.class,
        "@f:net/minecraft/src/EntityRenderer:prevFrameTime", Long.valueOf(ClientstepClock.millis()));
    mc.entityRenderer.updateCameraAndRender(1F); // not yet half a second
    out.append(mc.currentScreen == null ? " open" : " paused");
    ClientstepReflect.set(mc.entityRenderer, EntityRenderer.class,
        "@f:net/minecraft/src/EntityRenderer:prevFrameTime", Long.valueOf(ClientstepClock.millis() - 501L));
    for (int again = 0; again < 2; again++)
      mc.entityRenderer.updateCameraAndRender(1F);
    out.append(mc.currentScreen == null ? " open" : " paused");
    Display.worldlineActive = true;
    for (int again = 0; again < 2; again++) { // F11 in a screen, and in the game
      Keyboard.worldlinePush(87, true);
      Keyboard.worldlinePush(87, false);
      mc.runTick();
      out.append(" full=").append(get(mc, "@f:net/minecraft/client/Minecraft:fullscreen"));
      mc.displayGuiScreen(null);
    }
    ThreadDownloadResources reader = new ThreadDownloadResources(folder, mc);
    set(mc, "@f:net/minecraft/client/Minecraft:downloadResourcesThread", reader);
    int[] keys = {61, 31}; // F3 held, then S
    for (int key : keys)
      Keyboard.worldlinePush(key, true);
    mc.runTick();
    for (int key : keys)
      Keyboard.worldlinePush(key, false);
    mc.gameSettings.showDebugInfo = false;
    out.append(" sounds=").append(mc.sndManager == sounds ? "same" : "new");
    mc.sndManager = sounds;
    set(mc, "@f:net/minecraft/client/Minecraft:downloadResourcesThread", null);
    mc.setIngameFocus();
    return out.toString();
  }

  /** The clock stands still here, so each wait is the one the vanilla sum gives. */
  private static String limits(net.minecraft.client.Minecraft mc) {
    int limit = mc.gameSettings.limitFramerate;
    World world = mc.theWorld;
    EntityRenderer renderer = mc.entityRenderer;
    long now = ClientstepClock.nanos();
    long[] last = {0L, -1000000000L, -30000000L, 1000000000L, 2000000000L};
    StringBuilder out = new StringBuilder("waits=");
    for (int side = 0; side < 2; side++) {
      mc.theWorld = side == 0 ? world : null;
      for (int rate = 0; rate <= 2; rate++) {
        mc.gameSettings.limitFramerate = rate;
        for (long ago : last) {
          if (side == 0)
            world.markBlocksDirty(-16, 60, -16, 16, 70, 16); // sections wait to be drawn again
          ClientstepReflect.set(renderer, EntityRenderer.class, "@f:net/minecraft/src/EntityRenderer:field_28133_I",
              Long.valueOf(now + ago));
          renderer.updateCameraAndRender(1F);
          out.append((Long) ClientstepReflect.get(renderer, EntityRenderer.class,
              "@f:net/minecraft/src/EntityRenderer:field_28133_I") == now ? 1 : 0);
        }
      }
    }
    mc.theWorld = world;
    mc.gameSettings.limitFramerate = limit;
    return out.toString();
  }

  /** Three loading screens in a closed window: those before a save run stops end it, the later ones wait. */
  private static String closing(net.minecraft.client.Minecraft mc) {
    boolean running = mc.running;
    StringBuilder out = new StringBuilder("closing=");
    try {
      for (int saving = 0; saving < 2; saving++) {
        LoadingScreenRenderer screen = new LoadingScreenRenderer(mc);
        mc.running = true;
        if (saving == 0)
          screen.printText("part");
        else
          screen.func_594_b("part");
        screen.displayLoadingString("part");
        mc.running = false;
        for (int call = 0; call < 3; call++)
          try {
            if (call == 0)
              screen.func_597_c("part");
            else if (call == 1)
              screen.displayLoadingString("part");
            else
              screen.setLoadingProgress(5);
            out.append(0);
          } catch (MinecraftError ended) {
            out.append(1);
          }
      }
    } finally {
      mc.running = running;
    }
    return out.toString();
  }
}
