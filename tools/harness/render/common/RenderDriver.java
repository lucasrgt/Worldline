import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Drives any {@link RenderScene} identically across mapped and official client twins, captures
 * raw RGBA framebuffer pixels, enforces no-window invariants, and writes {@code render-evidence 1}.
 */
public final class RenderDriver {
  private RenderDriver() {
  }

  public static void runScene(RenderGame game, String scenePathText, String outDirText,
      String dumpDirText, String clientJarSha) throws Exception {
    Path scenePath = Path.of(scenePathText);
    byte[] sceneBytes = Files.readAllBytes(scenePath);
    String sceneSha = HexDigest.sha256Hex(sceneBytes);
    RenderScene scene = RenderSceneParser.parse(scenePath);
    RenderClock.reset();
    RenderRandom.configure(game);
    Path outDir = Path.of(outDirText);
    Files.createDirectories(outDir);
    Path runDir = outDir.resolve("run-" + scene.name);
    Files.createDirectories(runDir);
    RenderNoWindow.Proof proof = RenderNoWindow.verify();
    try {
      game.boot(runDir, scene);
      if (scene.hasWorld()) {
        game.loadWorld(runDir, scene);
        game.applyWorldEdits(scene);
        game.applyTimeAndWeather(scene);
        game.setupPlayer(scene);
        game.spawnEntities(scene);
      }
      game.openScreen(scene);
      game.renderFrame(scene);
      GL11.glFinish();
      int glError = GL11.glGetError();
      if (glError != GL11.GL_NO_ERROR) {
        throw new IllegalStateException("OpenGL error after rendering " + scene.name
            + ": 0x" + Integer.toHexString(glError));
      }
      proof = RenderNoWindow.verify();
      ByteBuffer rgba = captureRgba(RenderGame.WIDTH, RenderGame.HEIGHT);
      String evidence = RenderStats.buildEvidence(
          scene.name, sceneSha, RenderGame.WIDTH, RenderGame.HEIGHT, proof, clientJarSha, rgba);
      Files.writeString(
          outDir.resolve(scene.name + ".evidence"), evidence, StandardCharsets.UTF_8);
      if (!"-".equals(dumpDirText)) {
        RenderPng.writeRgbPng(
            Path.of(dumpDirText).resolve(scene.name + ".png"),
            RenderGame.WIDTH, RenderGame.HEIGHT, rgba);
      }
    } finally {
      game.shutdown();
    }
  }

  private static ByteBuffer captureRgba(int width, int height) {
    ByteBuffer pixels = BufferUtils.createByteBuffer(width * height * 4);
    GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
    GL11.glReadBuffer(GL11.GL_FRONT);
    GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
    int glError = GL11.glGetError();
    if (glError != GL11.GL_NO_ERROR) {
      throw new IllegalStateException(
          "OpenGL error during glReadPixels: 0x" + Integer.toHexString(glError));
    }
    pixels.position(0).limit(width * height * 4);
    return pixels;
  }
}
