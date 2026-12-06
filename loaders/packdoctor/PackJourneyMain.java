import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * RenderLauncher entry point for the optimization lab's frame journey on headless Mesa (llvmpipe): one client
 * process loads a pack scene, then follows the camera poses of SCENE.journey (`camera-journey 1`, written by
 * worldline.profiling.CameraJourney) one tick and one frame per pose. Per frame it writes `journey.timing`
 * (`t TICK TICK_NS FRAME_NS FINISH_NS`: the game tick with its chunk and light work, the frame through
 * updateCameraAndRender, and glFinish, which waits for llvmpipe's rasterization) and `journey.trace` (one
 * SHA-256 of the frame's pixels per tick, read after the timed part), the behaviour the lab compares.
 */
public final class PackJourneyMain {
  private static final String MC = "net/minecraft/client/Minecraft";
  /**
   * The real System.nanoTime. RenderLauncher rewrites every direct call to it (this class's too) into the
   * deterministic RenderClock, which would time every frame at exactly one tick; a method handle is not rewritten.
   */
  private static final MethodHandle WALL;

  static {
    try {
      WALL = MethodHandles.lookup().findStatic(System.class, "nanoTime", MethodType.methodType(long.class));
    } catch (ReflectiveOperationException error) {
      throw new ExceptionInInitializerError(error);
    }
  }

  private PackJourneyMain() {}

  public static void runScene(String scenePath, String outDir, String dumpDir, String clientJarSha)
      throws Exception {
    List<String[]> poses = poses(Paths.get(scenePath + ".journey"));
    RenderScene scene = RenderSceneParser.parse(Paths.get(scenePath));
    RenderClock.reset();
    org.lwjgl.input.Keyboard.worldlineReset();
    OfficialPackRenderGame game = new OfficialPackRenderGame();
    RenderRandom.configure(game);
    Path out = Paths.get(outDir);
    Path runDir = out.resolve("run-" + scene.name);
    Files.createDirectories(runDir);
    RenderNoWindow.verify();
    StringBuilder timing = new StringBuilder("journey-timing 1\n");
    StringBuilder trace = new StringBuilder("journey-trace 1\nclient-jar " + clientJarSha + "\n");
    try {
      game.boot(runDir, scene);
      game.loadWorld(runDir, scene);
      game.applyWorldEdits(scene);
      game.applyTimeAndWeather(scene);
      game.setupPlayer(scene);
      game.spawnEntities(scene);
      game.openScreen(scene);
      game.settle(scene);
      game.prepareRender(scene);
      RenderNames names = RenderNames.load();
      Object mc = game.client();
      ByteBuffer pixels = BufferUtils.createByteBuffer(RenderGame.WIDTH * RenderGame.HEIGHT * 4);
      byte[] raw = new byte[pixels.capacity()];
      MessageDigest sha = MessageDigest.getInstance("SHA-256");
      for (String[] pose : poses) {
        int tick = Integer.parseInt(pose[1]);
        step(tick);
        long start = wall();
        place(names, mc, pose);
        game.advanceTick(scene);
        place(names, mc, pose); // the tick's physics moved the player: the frame shows the journey's pose
        long ticked = wall();
        game.renderPartial(0.0F);
        long framed = wall();
        GL11.glFinish();
        long finished = wall();
        timing.append("t ").append(tick).append(' ').append(ticked - start).append(' ').append(framed - ticked)
            .append(' ').append(finished - framed).append('\n');
        int error = GL11.glGetError();
        if (error != GL11.GL_NO_ERROR) {
          throw new IllegalStateException("OpenGL error 0x" + Integer.toHexString(error) + " at tick " + tick);
        }
        pixels.clear();
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadBuffer(GL11.GL_FRONT); // where RenderDriver reads its frames on the offscreen surface
        GL11.glReadPixels(0, 0, RenderGame.WIDTH, RenderGame.HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        pixels.get(raw);
        trace.append("frame ").append(tick).append(' ').append(pose[2]).append(' ').append(hex(sha.digest(raw)))
            .append('\n');
      }
      RenderNoWindow.Proof proof = RenderNoWindow.verify();
      trace.append("no-window ").append(proof.summaryLine()).append('\n');
      timing.append("renderer ").append(proof.glRenderer().replace(' ', '_')).append('\n');
    } finally {
      game.shutdown();
    }
    Files.write(out.resolve("journey.timing"), timing.toString().getBytes(StandardCharsets.UTF_8));
    Files.write(out.resolve("journey.trace"), trace.toString().getBytes(StandardCharsets.UTF_8));
  }

  private static long wall() {
    try {
      return (long) WALL.invokeExact();
    } catch (Throwable impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  /** One journey step; empty on purpose: the phase clock's mark rule counts its entries. */
  static void step(int tick) {}

  /** Puts the camera player at the pose (feet x y z, yaw, pitch) with no motion and no interpolation. */
  private static void place(RenderNames names, Object mc, String[] pose) {
    sn player = (sn) names.get(mc, MC, "thePlayer");
    double x = Double.parseDouble(pose[3]), y = Double.parseDouble(pose[4]), z = Double.parseDouble(pose[5]);
    float yaw = Float.parseFloat(pose[6]), pitch = Float.parseFloat(pose[7]);
    player.c(x, y, z, yaw, pitch);
    player.aP = 0.0D;
    player.aQ = 0.0D;
    player.aR = 0.0D;
    player.aJ = player.aM;
    player.aK = player.aN;
    player.aL = player.aO;
    player.bl = player.aM;
    player.bm = player.aN;
    player.bn = player.aO;
    player.aS = yaw;
    player.aU = yaw;
    player.aT = pitch;
    player.aV = pitch;
    player.bt = 0;
    if (player instanceof ls) {
      ls living = (ls) player;
      living.H = yaw;
      living.I = yaw;
      living.Y = 20; // the journey may pass through blocks: the camera never dies
    }
  }

  private static List<String[]> poses(Path file) throws Exception {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    if (lines.isEmpty() || !lines.get(0).equals("camera-journey 1")) {
      throw new IllegalArgumentException(file + ": not a camera-journey 1 file");
    }
    List<String[]> out = new ArrayList<>();
    for (String line : lines) {
      String[] cells = line.trim().split(" +");
      if (cells[0].equals("pose")) {
        if (cells.length != 8) {
          throw new IllegalArgumentException(file + ": bad pose line: " + line);
        }
        out.add(cells);
      }
    }
    if (out.isEmpty()) {
      throw new IllegalArgumentException(file + ": no poses");
    }
    return out;
  }

  private static String hex(byte[] bytes) {
    StringBuilder out = new StringBuilder();
    for (byte b : bytes) {
      out.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
    }
    return out.toString();
  }
}
