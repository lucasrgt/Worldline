package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

/**
 * Tail ops for state an earlier step left behind. {@code tail stats-received}: a
 * player without unsent statistics whose stats folder holds what the service last sent, so the
 * received numbers meet a session that has none of them. {@code tail second-start}:
 * {@code Minecraft.startGame} builds its save loader over a saves folder that is there already.
 * {@code tail textures-again NAME...}: a vanilla texture engine loads the named textures and then
 * loads them all once more, as the 3D-glasses switch asks.
 */
final class ClientstepTailAgain {
  private ClientstepTailAgain() {
  }

  static String statsReceived(File dir) {
    File stats = new File(dir, "stats");
    ClientstepScript.require(stats.isDirectory() || stats.mkdirs(), "cannot create " + stats);
    try {
      Files.write(new File(stats, "stats_worldline.dat").toPath(), StatFileWriter.func_27185_a("Worldline", "local",
          Collections.singletonMap(StatList.startGameStat, Integer.valueOf(3))).getBytes(StandardCharsets.UTF_8));
      StatFileWriter writer = new StatFileWriter(new Session("Worldline", ""), dir);
      ClientstepPaidCheck.join(ThreadStatSyncherReceive.class);
      writer.func_27178_d();
      return "tail stats-received stat=" + writer.writeStat(StatList.startGameStat);
    } catch (IOException | InterruptedException error) {
      throw new IllegalStateException("stats-received failed", error);
    }
  }

  static String textures(net.minecraft.client.Minecraft mc, String[] names) {
    RenderEngine engine = new RenderEngine(mc.texturePackList, mc.gameSettings);
    StringBuilder out = new StringBuilder("tail textures-again");
    for (String name : names) {
      out.append(' ').append(engine.getTexture(name));
    }
    engine.refreshTextures();
    return out.toString();
  }

  static String secondStart(File directory) {
    File saves = new File(directory, "saves");
    ClientstepScript.require(saves.isDirectory(), "the first start left no saves");
    return "tail second-start worlds=" + new SaveConverterMcRegion(saves).func_22176_b().size();
  }
}
