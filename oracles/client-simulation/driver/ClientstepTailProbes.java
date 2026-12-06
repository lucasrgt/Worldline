package net.minecraft.src;

import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/**
 * Two tail probes of the official JAR. {@code tail isom-run SEED SIZE}: the isometric preview
 * canvas renders a fresh save with the given seed through its own worker loop
 * ({@code CanvasIsomPreview.run}, which builds the vanilla {@code TerrainTextureManager}); the loop
 * runs on the main thread and a daemon watcher ends it once the canvas queue is empty, so every
 * queued buffer is rendered or dropped as stale exactly as the vanilla worker decides.
 * {@code tail os-dirs}: {@code Minecraft.getAppDir} under each operating-system name.
 */
final class ClientstepTailProbes {
  private static File nextDir;

  private ClientstepTailProbes() {
  }

  static String run(File dir, long seed, int size) {
    ClientstepScript.require(dir.isDirectory() || dir.mkdirs(), "cannot create " + dir);
    SaveHandler handler = new SaveHandler(new File(dir, "saves"), "world", false);
    handler.saveWorldInfo(new WorldInfo(seed, "world"));
    nextDir = dir;
    BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    Canvas blank = new Canvas();
    blank.setSize(size, size);
    draw(blank, image); // no world loaded: every queued buffer has a null world
    work(blank);
    Canvas isom = new Canvas();
    isom.setSize(size, size);
    isom.loadWorld("world");
    draw(isom, image);
    isom.mousePressed(new MouseEvent(isom, MouseEvent.MOUSE_PRESSED, 0L, 0, 0, 0, 1, false));
    isom.mouseDragged(new MouseEvent(isom, MouseEvent.MOUSE_DRAGGED, 0L, 0, size / 2, size / 4, 1, false));
    draw(isom, image);
    draw(isom, image); // buffers only the first view queued are now two frames old
    work(isom);
    draw(isom, image);
    int rendered = 0, empty = 0;
    IsoImageBuffer[][] buffers = (IsoImageBuffer[][]) ClientstepReflect.get(isom, CanvasIsomPreview.class,
        "@f:net/minecraft/src/CanvasIsomPreview:imageBuffers");
    for (IsoImageBuffer[] row : buffers)
      for (IsoImageBuffer buffer : row) {
        rendered += buffer.field_1352_e ? 1 : 0;
        empty += buffer.field_1351_f ? 1 : 0;
      }
    return "tail isom-run rendered=" + rendered + " empty=" + empty;
  }

  /**
   * The {@code tail os-dirs} op: {@code Minecraft.getAppDir} under each operating-system name the
   * vanilla {@code getOs} tells apart, and once under a path a plain file blocks. {@code os.name}
   * is restored afterwards; {@code user.home} is the run directory.
   */
  static String osDirs(File runDir) {
    String saved = System.getProperty("os.name");
    StringBuilder out = new StringBuilder("tail os-dirs");
    String[] names = {"Windows 7", "Mac OS X", "Solaris", "SunOS", "Linux", "Unix", "Plan 9"};
    try {
      for (int i = 0; i < names.length; i++) {
        System.setProperty("os.name", names[i]);
        File dir = net.minecraft.client.Minecraft.getAppDir("wl-os-" + i);
        out.append(' ').append(runDir.toPath().relativize(dir.toPath()));
      }
      File block = new File(runDir, "wl-os-block"); // under the last name getAppDir uses no dot
      ClientstepScript.require(block.createNewFile(), "cannot create " + block);
      try {
        net.minecraft.client.Minecraft.getAppDir("wl-os-block/inner");
        out.append(" blocked=0");
      } catch (RuntimeException refused) {
        out.append(" blocked=1");
      }
    } catch (java.io.IOException error) {
      throw new IllegalStateException("os-dirs failed", error);
    } finally {
      System.setProperty("os.name", saved);
    }
    return out.toString();
  }

  private static void draw(CanvasIsomPreview isom, BufferedImage image) {
    Graphics2D graphics = image.createGraphics();
    isom.drawScreen(graphics); // drawScreen disposes the graphics
  }

  /** CanvasIsomPreview.run on this thread until the watcher sees an empty queue; once per canvas. */
  private static void work(CanvasIsomPreview isom) {
    List<?> queue = (List<?>) ClientstepReflect.get(isom, CanvasIsomPreview.class,
        "@f:net/minecraft/src/CanvasIsomPreview:imageBufferList");
    Thread watcher = new Thread(() -> {
      while (!queue.isEmpty()) // the driver classes live in the game's class loader, without BoundedSleep
        java.util.concurrent.locks.LockSupport.parkNanos(5_000_000L);
      isom.exit();
    }, "worldline-isom-watch");
    watcher.setDaemon(true);
    watcher.start();
    isom.run();
    try {
      watcher.join();
    } catch (InterruptedException error) {
      throw new IllegalStateException("isom watcher interrupted", error);
    }
  }

  private static final class Canvas extends CanvasIsomPreview {
    private static final long serialVersionUID = 1L;

    @Override
    public File getMinecraftDir() {
      return nextDir;
    }
  }
}
