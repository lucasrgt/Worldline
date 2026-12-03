import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Drives any {@link RenderScene} identically across mapped and official client twins, captures
 * raw RGBA framebuffer pixels, enforces no-window invariants, and writes {@code render-evidence 1}
 * (still) or {@code render-evidence 2} (animation sequence).
 */
public final class RenderDriver {
  private RenderDriver() {
  }

  public static void runScene(RenderGame game, String scenePathText, String outDirText,
      String dumpDirText, String clientJarSha) throws Exception {
    Path scenePath = Paths.get(scenePathText);
    byte[] sceneBytes = Files.readAllBytes(scenePath);
    String sceneSha = HexDigest.sha256Hex(sceneBytes);
    RenderScene scene = RenderSceneParser.parse(scenePath);
    RenderClock.reset();
    org.lwjgl.input.Keyboard.worldlineReset();
    RenderRandom.configure(game);
    Path outDir = Paths.get(outDirText);
    Files.createDirectories(outDir);
    Path runDir = outDir.resolve("run-" + scene.name);
    Files.createDirectories(runDir);
    RenderNoWindow.verify();
    try {
      game.boot(runDir, scene);
      if (scene.hasWorld()) {
        game.loadWorld(runDir, scene);
        game.applyWorldEdits(scene);
        game.applyTimeAndWeather(scene);
        game.setupPlayer(scene);
        game.spawnEntities(scene);
      }
      RenderProbe probe = scene.hasProbe()
          ? new RenderProbe(RenderNames.load(), game.client(), runDir) : null;
      for (String line : scene.probesBefore) {
        probe.applyLine(line);
      }
      game.openScreen(scene);
      game.settle(scene);
      for (String line : scene.probes) {
        probe.applyLine(line);
      }
      if (scene.isSequence()) {
        runSequence(game, scene, probe, sceneSha, outDir, dumpDirText, clientJarSha);
      } else {
        runStill(game, scene, probe, sceneSha, outDir, dumpDirText, clientJarSha);
      }
    } finally {
      game.shutdown();
    }
  }

  private static void runStill(RenderGame game, RenderScene scene, RenderProbe probe,
      String sceneSha, Path outDir, String dumpDirText, String clientJarSha) throws Exception {
    if (probe != null) {
      probe.state.beforeFrame(scene.partialTicks);
    }
    if (probe == null || !probe.files.replacesFrame) {
      game.renderFrame(scene);
    }
    finishAndCheckGl(scene.name);
    if (probe != null) {
      for (String line : scene.probesAfter) {
        probe.applyLine(line);
      }
    }
    RenderNoWindow.Proof proof = RenderNoWindow.verify();
    ByteBuffer rgba = captureRgba(RenderGame.WIDTH, RenderGame.HEIGHT);
    List<String> roiLines = new ArrayList<>();
    if (!scene.rois.isEmpty()) {
      byte[] raw = RenderRoi.raw(rgba, RenderGame.WIDTH, RenderGame.HEIGHT);
      for (RenderRoi.Region region : scene.rois) {
        roiLines.add(RenderRoi.line(region, -1, raw, RenderGame.WIDTH, RenderGame.HEIGHT));
      }
    }
    String evidence = withProbe(RenderRoi.withLines(RenderStats.buildEvidence(
        scene.name, sceneSha, RenderGame.WIDTH, RenderGame.HEIGHT, proof, clientJarSha, rgba),
        roiLines), probe);
    Files.write(outDir.resolve(scene.name + ".evidence"),
        evidence.getBytes(StandardCharsets.UTF_8));
    if (!"-".equals(dumpDirText)) {
      RenderPng.writeRgbPng(
          Paths.get(dumpDirText).resolve(scene.name + ".png"),
          RenderGame.WIDTH, RenderGame.HEIGHT, rgba);
    }
  }

  private static void runSequence(RenderGame game, RenderScene scene, RenderProbe probe,
      String sceneSha, Path outDir, String dumpDirText, String clientJarSha) throws Exception {
    game.prepareRender(scene);
    List<RenderSequenceStats.FrameMetrics> frames = new ArrayList<>();
    List<String> roiLines = new ArrayList<>();
    byte[] prevRaw = null;
    int[][] prevLuma = null;
    Path seqDumpDir = "-".equals(dumpDirText) ? null : Paths.get(dumpDirText).resolve(scene.name);
    int frameIndex = 0;
    for (int tick = 0; tick < scene.seqTicks; tick++) {
      for (RenderScene.EventOp event : scene.events) {
        if (event.tick() == tick && "probe".equals(event.action())) {
          probe.applyLine(String.join(" ", event.args()));
        } else if (event.tick() == tick) {
          game.applyEvent(scene, event);
        }
      }
      game.advanceTick(scene);
      if (tick < scene.seqFrom || (tick - scene.seqFrom) % scene.seqStep != 0) {
        continue;
      }
      for (float partial : scene.seqPartials) {
        if (probe != null) {
          probe.state.beforeFrame(partial);
        }
        game.renderPartial(partial);
        finishAndCheckGl(scene.name + " frame " + frameIndex);
        ByteBuffer rgba = captureRgba(RenderGame.WIDTH, RenderGame.HEIGHT);
        RenderSequenceStats.FrameResult analyzed = RenderSequenceStats.analyze(
            frameIndex, tick, partial, RenderGame.WIDTH, RenderGame.HEIGHT,
            rgba, prevRaw, prevLuma);
        if (analyzed.metrics().nonBlack() <= 0) {
          throw new IllegalStateException(
              "sequence " + scene.name + " frame " + frameIndex + " rendered completely black");
        }
        frames.add(analyzed.metrics());
        for (RenderRoi.Region region : scene.rois) {
          roiLines.add(RenderRoi.line(region, frameIndex, analyzed.raw(),
              RenderGame.WIDTH, RenderGame.HEIGHT));
        }
        prevRaw = analyzed.raw();
        prevLuma = analyzed.metrics().lumaGrid();
        if (seqDumpDir != null) {
          String png = String.format(Locale.ROOT,
              "f%03d_t%02d_p%02d.png", frameIndex, tick, Math.round(partial * 100.0F));
          RenderPng.writeRgbPng(seqDumpDir.resolve(png), RenderGame.WIDTH, RenderGame.HEIGHT, rgba);
        }
        frameIndex++;
      }
    }
    RenderNoWindow.Proof proof = RenderNoWindow.verify();
    String evidence = withProbe(RenderRoi.withLines(RenderSequenceStats.buildEvidence(
        scene, sceneSha, RenderGame.WIDTH, RenderGame.HEIGHT, proof, clientJarSha, frames),
        roiLines), probe);
    Files.write(outDir.resolve(scene.name + ".evidence"),
        evidence.getBytes(StandardCharsets.UTF_8));
  }

  /** Inserts the probe lines before the {@code end} line and recounts it; no probe, no change. */
  static String withProbe(String evidence, RenderProbe probe) {
    if (probe == null || probe.lines.isEmpty()) {
      return evidence;
    }
    int end = evidence.lastIndexOf("\nend ") + 1;
    StringBuilder out = new StringBuilder(evidence.substring(0, end));
    for (String line : probe.lines) {
      out.append(line).append('\n');
    }
    int count = RenderStats.countLines(out) + 1;
    return out.append("end ").append(count).append('\n').toString();
  }

  private static void finishAndCheckGl(String label) {
    GL11.glFinish();
    int glError = GL11.glGetError();
    if (glError != GL11.GL_NO_ERROR) {
      throw new IllegalStateException(
          "OpenGL error after rendering " + label + ": 0x" + Integer.toHexString(glError));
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
