package net.minecraft.src;

import java.awt.Canvas;
import java.io.File;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;
import org.lwjgl.opengl.GL11;

/**
 * {@code @ TICK fault part NAME} for {@code Minecraft.run}, the loop the lockstep drives by hand elsewhere:
 * {@code loop-menu} without a world, {@code loop-world} with the script's world, {@code loop-ends} each way
 * out of it, {@code loop-window} the sizes of the window, full screen and the pictures F2 writes.
 */
final class ClientstepPartLoop {
  private static final int F2 = 60, F7 = 65;

  private ClientstepPartLoop() {
  }

  static String apply(net.minecraft.client.Minecraft mc, File runDir, String name) {
    String folder = "@f:net/minecraft/client/Minecraft:minecraftDir";
    Object before = get(null, folder), current = get(null, "@f:net/minecraft/client/Minecraft:theMinecraft");
    set(null, folder, runDir);
    try {
      switch (name) {
        case "loop-menu":
          return menu(mc);
        case "loop-world":
          return world(mc);
        case "loop-ends":
          return ends(mc);
        case "loop-window":
          return window(mc, runDir);
        default:
          return null;
      }
    } finally {
      set(null, folder, before);
      set(null, "@f:net/minecraft/client/Minecraft:theMinecraft", current);
    }
  }

  private static Object get(Object game, String field) {
    return ClientstepReflect.get(game, net.minecraft.client.Minecraft.class, field);
  }

  private static void set(Object game, String field, Object value) {
    ClientstepReflect.set(game, net.minecraft.client.Minecraft.class, field, value);
  }

  /** Keys, a GL error, a window without focus, a second gone by, and at last the window's close button. */
  private static String menu(net.minecraft.client.Minecraft mc) {
    ClientstepPartGame game = new ClientstepPartGame(null, null, 854, 480, false).share(mc);
    game.displayGuiScreen(new GuiScreen());
    boolean debug = mc.gameSettings.showDebugInfo;
    String end = game.play(frame -> {
      if (frame == 2) {
        Keyboard.worldlinePush(F2, true);
        GL11.worldlineError = GL11.GL_INVALID_OPERATION;
      }
      if (frame == 4) {
        Keyboard.worldlinePush(F2, false);
        GL11.worldlineError = GL11.GL_NO_ERROR;
        Keyboard.worldlinePush(F7, true);
      }
      if (frame == 6)
        Keyboard.worldlinePush(F7, false);
      if (frame == 7) {
        Display.worldlineActive = false;
        set(game, "@f:net/minecraft/client/Minecraft:fullscreen", Boolean.TRUE);
      }
      if (frame == 10)
        Display.worldlineActive = true;
      game.gameSettings.showDebugInfo = frame >= 11 && frame <= 13;
      if (frame == 30)
        Display.worldlineClose = true;
    });
    mc.gameSettings.showDebugInfo = debug;
    return end + " fps=" + game.debug.replace(' ', '_') + " full="
        + get(game, "@f:net/minecraft/client/Minecraft:fullscreen");
  }

  private static String world(net.minecraft.client.Minecraft mc) {
    World world = mc.theWorld;
    ClientstepPartGame game = new ClientstepPartGame(null, null, 854, 480, false).share(mc);
    game.theWorld = world;
    game.thePlayer = mc.thePlayer;
    game.renderViewEntity = mc.thePlayer;
    game.playerController = mc.playerController;
    game.skipRenderWorld = true;
    boolean third = mc.gameSettings.thirdPersonView, online = world.multiplayerWorld;
    int x = MathHelper.floor_double(mc.thePlayer.posX), z = MathHelper.floor_double(mc.thePlayer.posZ);
    int y = MathHelper.floor_double(mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
    StringBuilder out = new StringBuilder();
    String end = game.play(frame -> {
      if (frame == 2) {
        for (int up = -1; up <= 1; up++)
          world.setBlockWithNotify(x, y + up, z, Block.stone.blockID); // the player's head is in stone
        mc.gameSettings.thirdPersonView = true;
      }
      if (frame == 4) {
        out.append("third=").append(mc.gameSettings.thirdPersonView);
        for (int up = -1; up <= 1; up++)
          world.setBlockWithNotify(x, y + up, z, 0);
        game.displayGuiScreen(new GuiIngameMenu()); // it pauses the game
      }
      if (frame == 7)
        world.multiplayerWorld = true; // the same screen over a server's world
      if (frame == 9) {
        out.append(" paused=").append(game.isGamePaused);
        world.multiplayerWorld = online;
        game.displayGuiScreen(new GuiScreen() { // this one does not, like a chest's
          @Override
          public boolean doesGuiPauseGame() {
            return false;
          }
        });
      }
      if (frame == 11) {
        game.skipRenderWorld = false;
        game.playerController = null;
      }
      if (frame == 12)
        game.playerController = mc.playerController;
      if (frame == 13) {
        game.theWorld = null;
        game.thePlayer = null;
        game.running = false;
      }
    });
    mc.gameSettings.thirdPersonView = third;
    world.multiplayerWorld = online;
    return out + " " + end;
  }

  /** The game cannot start; a frame or a tick fails in each way the loop knows; the page stops the applet. */
  private static String ends(net.minecraft.client.Minecraft mc) {
    StringBuilder out = new StringBuilder();
    ClientstepPartGame none = new ClientstepPartGame(null, null, 854, 480, false).share(mc);
    none.refuses = new IllegalStateException("part");
    out.append(none.play(frame -> { })).append(" crashes=").append(none.crashes);
    Throwable[] thrown = {new MinecraftException("part"), new OutOfMemoryError("part"), new MinecraftError(),
        new IllegalStateException("part")};
    for (Throwable one : thrown) {
      one.setStackTrace(new StackTraceElement[0]);
      ClientstepPartGame game = new ClientstepPartGame(null, null, 854, 480, false).share(mc);
      String end = game.play(frame -> {
        if (frame == 2)
          throw ClientstepPartLoop.<RuntimeException>sneak(one);
        if (frame == 5)
          game.running = false;
      });
      out.append(' ').append(end).append(' ').append(screen(game)).append(" crashes=").append(game.crashes);
    }
    ClientstepPartGame ticking = new ClientstepPartGame(null, null, 854, 480, false).share(mc);
    ticking.tick = () -> {
      ticking.tick = null;
      throw new MinecraftException("part");
    };
    out.append(' ').append(ticking.play(frame -> ticking.running = frame < 4)).append(' ').append(screen(ticking));
    for (boolean active : new boolean[] {false, true}) {
      ClientstepPartGame game = new ClientstepPartGame(null, ClientstepPartGame.Applet.create(active, 0), 854, 480,
          false).share(mc);
      set(game, "@f:net/minecraft/client/Minecraft:hasCrashed", Boolean.TRUE); // no exit then
      set(game, "@f:net/minecraft/client/Minecraft:downloadResourcesThread", new ThreadDownloadResources(
          (File) get(null, "@f:net/minecraft/client/Minecraft:minecraftDir"), game));
      out.append(active ? " page=" : " left=").append(game.play(frame -> game.running = frame < 3));
    }
    return out.toString();
  }

  private static String screen(ClientstepPartGame game) {
    return game.currentScreen instanceof GuiConflictWarning ? "conflict"
        : game.currentScreen instanceof GuiErrorScreen ? "memory" : game.currentScreen == null ? "-" : "other";
  }

  @SuppressWarnings("unchecked")
  private static <T extends Throwable> T sneak(Throwable error) throws T {
    throw (T) error;
  }

  /** A canvas whose size the part sets, as the user does with the window. */
  private static final class Sized extends Canvas {
    private static final long serialVersionUID = 1L;
    private int wide = 854, high = 480;

    @Override public int getWidth() { return wide; }
    @Override public int getHeight() { return high; }
  }

  private static String window(net.minecraft.client.Minecraft mc, File runDir) {
    StringBuilder out = new StringBuilder();
    Sized canvas = new Sized();
    ClientstepPartGame game = new ClientstepPartGame(canvas, null, 854, 480, false).share(mc);
    int[][] sizes = {{854, 480}, {600, 480}, {600, 300}, {0, 300}, {600, 0}, {1000, 100}, {854, 480}};
    out.append(game.play(frame -> {
      out.append(game.displayWidth).append('x').append(game.displayHeight).append(' ');
      canvas.wide = sizes[frame % 7][0];
      canvas.high = sizes[frame % 7][1];
      if (frame == 8)
        game.displayGuiScreen(new GuiScreen());
      if (frame == 10 || frame == 12)
        set(game, "@f:net/minecraft/client/Minecraft:fullscreen", frame == 10);
      if (frame == 16)
        game.running = false;
    }));
    DisplayMode[] desktops = {new DisplayMode(1280, 720), new DisplayMode(0, 720), new DisplayMode(1280, 0)};
    for (int frame = 0; frame < 3; frame++) { // with a canvas, and without one
      for (Canvas shown : new Canvas[] {canvas, null}) {
        canvas.wide = desktops[frame].getWidth() / 2;
        canvas.high = desktops[frame].getHeight() / 2;
        ClientstepPartGame full = new ClientstepPartGame(shown, null, canvas.wide, canvas.high, false).share(mc);
        set(full, "@f:net/minecraft/client/Minecraft:tempDisplayWidth", Integer.valueOf(canvas.wide));
        Display.worldlineDesktop = desktops[frame];
        for (int turn = 0; turn < 2; turn++) {
          full.toggleFullscreen();
          out.append(' ').append(full.displayWidth).append('x').append(full.displayHeight);
          full.currentScreen = shown == null ? null : new GuiScreen();
        }
      }
    }
    Display.worldlineReset();
    ClientstepReflect.set(null, ScreenShotHelper.class, "@f:net/minecraft/src/ScreenShotHelper:buffer", null);
    for (int size : new int[] {64, 64, 16, 256}) // F2 twice in one second, then in a smaller and a larger window
      out.append(' ').append(ScreenShotHelper.saveScreenshot(runDir, size, size).replaceAll(".*\\.[0-9]+", ""));
    ScaledResolution low = new ScaledResolution(mc.gameSettings, 1000, 300);
    return out + " low=" + low.getScaledWidth() + "x" + low.getScaledHeight();
  }
}
