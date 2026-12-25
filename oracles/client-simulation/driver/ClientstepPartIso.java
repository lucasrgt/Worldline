package net.minecraft.src;

import java.awt.BufferCapabilities;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferStrategy;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import worldline.direct.DirectHeld;

/**
 * {@code @ TICK fault part iso-window}: the isometric map window of the game's JAR, a canvas with its own keys,
 * mouse, folders and threads, used without a desktop. {@code iso-folders}: where it and the game keep their
 * files under each operating system, with and without the variable Windows sets.
 */
final class ClientstepPartIso {
  private static File home;

  private ClientstepPartIso() {
  }

  static String apply(World world, File runDir, String name) throws IOException {
    switch (name) {
      case "iso-window":
        home = new File(runDir, "part-iso");
        return window();
      case "iso-terrain":
        return terrain(world);
      case "iso-folders":
        return folders(new File(runDir, "part-folders"));
      default:
        return null;
    }
  }

  /** The canvas in a folder of its own; a picture stands in for the two buffers of a real window. */
  private static final class Window extends CanvasIsomPreview {
    private static final long serialVersionUID = 1L;
    private transient BufferStrategy strategy;
    private int shown;

    @Override
    public File getMinecraftDir() {
      return home;
    }

    @Override
    public void createBufferStrategy(int buffers) {
      strategy = new Picture();
    }

    @Override
    public BufferStrategy getBufferStrategy() {
      return strategy;
    }

    private final class Picture extends BufferStrategy {
      private final BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);

      @Override public Graphics getDrawGraphics() { return image.createGraphics(); }
      @Override public BufferCapabilities getCapabilities() { return null; }
      @Override public boolean contentsLost() { return false; }
      @Override public boolean contentsRestored() { return false; }

      @Override
      public void show() {
        if (++shown == 2)
          exit();
      }
    }
  }

  private static Object get(CanvasIsomPreview window, String field) {
    return ClientstepReflect.get(window, CanvasIsomPreview.class, field);
  }

  private static String window() {
    Window window = new Window();
    window.setSize(64, 64);
    StringBuilder out = new StringBuilder("zoom=");
    for (int clicks = 1; clicks <= 2; clicks++) {
      window.mouseClicked(new MouseEvent(window, MouseEvent.MOUSE_CLICKED, 0L, 0, 0, 0, clicks, false));
      out.append(get(window, "@f:net/minecraft/src/CanvasIsomPreview:zoomLevel"));
    }
    int[] keys = {112, 113, 114, 115, 116, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57, 32, 27, 27, 27, 65};
    out.append(" keys=");
    for (int key : keys) {
      window.keyPressed(new KeyEvent(window, KeyEvent.KEY_PRESSED, 0L, 0, key, KeyEvent.CHAR_UNDEFINED));
      World world = (World) get(window, "@f:net/minecraft/src/CanvasIsomPreview:worldObj");
      boolean help = (Boolean) get(window, "@f:net/minecraft/src/CanvasIsomPreview:displayHelpText");
      out.append(world.skylightSubtracted).append(help ? "h " : " ");
    }
    draw(window); // without its help line
    Object rows = get(window, "@f:net/minecraft/src/CanvasIsomPreview:imageBuffers");
    for (IsoImageBuffer[] row : (IsoImageBuffer[][]) rows)
      for (IsoImageBuffer buffer : row)
        buffer.field_1352_e = buffer.field_1351_f = true; // worked out, and there is nothing to see
    draw(window);
    new ThreadRunIsoClient(window).run(); // makes the buffers, shows two pictures and ends
    out.append("shown=").append(window.shown);
    idle(window);
    Set<Thread> before = new HashSet<>(Thread.getAllStackTraces().keySet());
    window.func_1272_b(); // the window is closed, so its nine threads end at once
    Set<Thread> started = new HashSet<>(Thread.getAllStackTraces().keySet());
    started.removeAll(before);
    started.forEach(ClientstepPartWeb::join);
    return out.append(" saves=").append(new File(home, "saves").list().length).toString();
  }

  /** One turn of the drawing thread's loop with nothing to draw, in every run: the empty list ends the loop. */
  private static void idle(CanvasIsomPreview window) {
    String running = "@f:net/minecraft/src/CanvasIsomPreview:running";
    String list = "@f:net/minecraft/src/CanvasIsomPreview:imageBufferList";
    int[] asked = new int[1];
    Object kept = get(window, list);
    ClientstepReflect.set(window, CanvasIsomPreview.class, list, new java.util.AbstractList<Object>() {
      @Override
      public Object get(int index) {
        throw new IllegalStateException("an empty list was read");
      }

      @Override
      public int size() {
        asked[0]++;
        ClientstepReflect.set(window, CanvasIsomPreview.class, running, false);
        return 0;
      }
    });
    ClientstepReflect.set(window, CanvasIsomPreview.class, running, true);
    window.run();
    ClientstepReflect.set(window, CanvasIsomPreview.class, list, kept);
    ClientstepScript.require(asked[0] == 1, "the idle loop asked its list " + asked[0] + " times");
  }

  /** The picture of one chunk, drawn twice, and of a place whose chunk is not loaded. */
  private static String terrain(World world) {
    TerrainTextureManager painter = new TerrainTextureManager();
    StringBuilder out = new StringBuilder("pictures=");
    for (int place : new int[] {0, 100000}) {
      IsoImageBuffer buffer = new IsoImageBuffer(world, place, place);
      for (int turn = 0; turn < 2; turn++)
        painter.func_799_a(buffer);
      out.append(buffer.field_1351_f ? "empty" : Integer.toHexString(java.util.Arrays.hashCode(
          buffer.field_1348_a.getRGB(0, 0, 32, 160, null, 0, 32)))).append(' ');
    }
    return out.toString().trim();
  }

  private static void draw(CanvasIsomPreview window) {
    Graphics2D graphics = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB).createGraphics();
    window.drawScreen(graphics);
  }

  private static String folders(File dir) throws IOException {
    String system = System.getProperty("os.name"), user = System.getProperty("user.home");
    Files.createDirectories(dir.toPath());
    String appData = System.getenv("APPDATA");
    StringBuilder out = new StringBuilder();
    try {
      System.setProperty("user.home", dir.getPath());
      CanvasIsomPreview window = new CanvasIsomPreview(); // asks for its folder first
      out.append(name(dir, window.getMinecraftDir()));
      for (String os : new String[] {"Mac OS X", "Solaris", "SunOS", "Linux", "Unix", "Plan 9"}) {
        System.setProperty("os.name", os);
        out.append(' ').append(name(dir, window.getAppDir("part")));
      }
      System.setProperty("os.name", "Windows 7");
      for (String value : new String[] {null, new File(dir, "Roaming").getPath()}) {
        environment("APPDATA", value);
        out.append(' ').append(name(dir, window.getAppDir("win")));
        out.append(' ').append(name(dir, net.minecraft.client.Minecraft.getAppDir("game")));
      }
      File blocked = new File(dir, "blocked");
      Files.write(blocked.toPath(), new byte[1]);
      environment("APPDATA", blocked.getPath());
      try {
        window.getAppDir("win");
        out.append(" made");
      } catch (RuntimeException error) {
        out.append(" refused");
      }
    } finally {
      environment("APPDATA", appData);
      System.setProperty("os.name", system);
      System.setProperty("user.home", user);
    }
    return out.toString();
  }

  private static String name(File dir, File folder) {
    return dir.toPath().relativize(folder.toPath()).toString().replace(' ', '_') + (folder.isDirectory() ? "" : "!");
  }

  /** Changes this process's copy of the environment, which {@code System.getenv(NAME)} answers from. */
  private static void environment(String name, String value) {
    try {
      Map<String, String> shown = System.getenv();
      Field inner = shown.getClass().getDeclaredField("m");
      inner.setAccessible(true);
      Map<?, ?> kept = (Map<?, ?>) inner.get(shown);
      if (value == null)
        kept.remove(name);
      else
        DirectHeld.put(kept, name, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("the environment is unwritable", error);
    }
  }
}
