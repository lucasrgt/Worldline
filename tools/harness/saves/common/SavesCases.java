import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Deterministic save-format oracle cases executed identically against both server twins across
 * Beta 1.7.3's three real save paths: console save-all, server stop, and in-tick autosave.
 */
final class SavesCases {
  private SavesCases() {
  }

  static void execute(String caseName, SavesGame game, File runDirectory) throws IOException {
    switch (caseName) {
      case "fresh-world":
        freshWorld(game, runDirectory, false);
        return;
      case "fresh-world-stop":
        freshWorld(game, runDirectory, true);
        return;
      case "scripted-world":
        scriptedWorld(game, runDirectory, false);
        return;
      case "scripted-world-stop":
        scriptedWorld(game, runDirectory, true);
        return;
      case "roundtrip-reload":
        roundtripReload(game, runDirectory, false);
        return;
      case "roundtrip-reload-stop":
        roundtripReload(game, runDirectory, true);
        return;
      case "autosave-unload-reload":
        autosaveUnloadReload(game, runDirectory);
        return;
      default:
        throw new IllegalArgumentException("unknown save case: " + caseName);
    }
  }

  private static void writeProperties(File runDirectory, boolean allowNether) throws IOException {
    Files.writeString(new File(runDirectory, "server.properties").toPath(),
        "view-distance=3\nallow-nether=" + allowNether + "\n", StandardCharsets.UTF_8);
  }

  private static void finishSave(SavesGame game, boolean useStop) {
    if (useStop) {
      game.stopServer();
    } else {
      game.runSaveAll();
    }
  }

  private static void freshWorld(SavesGame game, File runDirectory, boolean useStop)
      throws IOException {
    writeProperties(runDirectory, false);
    game.create(runDirectory, SavesRandom.WORLD_SEED);
    SavesFixtures.preloadAroundSpawn(game, SavesGame.OVERWORLD, 32);
    finishSave(game, useStop);
  }

  private static void scriptedWorld(SavesGame game, File runDirectory, boolean useStop)
      throws IOException {
    writeProperties(runDirectory, true);
    game.create(runDirectory, SavesRandom.WORLD_SEED);
    SavesFixtures.populateScriptedWorld(game);
    finishSave(game, useStop);
  }

  private static void roundtripReload(SavesGame game, File runDirectory, boolean useStop)
      throws IOException {
    writeProperties(runDirectory, true);
    File worldDir = new File(runDirectory, "world");
    List<int[]> overworldChunks = SavesRegionScan.presentChunks(new File(worldDir, "region"));
    List<int[]> netherChunks =
        SavesRegionScan.presentChunks(new File(new File(worldDir, "DIM-1"), "region"));
    if (overworldChunks.isEmpty() || netherChunks.isEmpty()) {
      throw new IllegalStateException("roundtrip-reload requires populated scripted world");
    }
    game.create(runDirectory, SavesRandom.WORLD_SEED);
    for (int[] coords : overworldChunks) {
      game.preloadChunk(SavesGame.OVERWORLD, coords[0], coords[1]);
      game.markChunkModified(SavesGame.OVERWORLD, coords[0], coords[1]);
    }
    for (int[] coords : netherChunks) {
      game.preloadChunk(SavesGame.NETHER, coords[0], coords[1]);
      game.markChunkModified(SavesGame.NETHER, coords[0], coords[1]);
    }
    game.reloadAndLoginPlayer("tester");
    finishSave(game, useStop);
  }

  private static void autosaveUnloadReload(SavesGame game, File runDirectory) throws IOException {
    writeProperties(runDirectory, false);
    game.create(runDirectory, SavesRandom.WORLD_SEED);
    int[] spawn = game.spawnPoint(SavesGame.OVERWORLD);
    SavesFixtures.preloadAroundSpawn(game, SavesGame.OVERWORLD, 32);
    int baseX = spawn[0];
    int baseZ = spawn[2];
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD,
        baseX - 3, baseX + 4, baseZ - 3, baseZ + 4, 80, 1);
    game.setBlock(SavesGame.OVERWORLD, baseX + 2, 81, baseZ + 2, 62, 2);
    game.setFurnaceSlot(SavesGame.OVERWORLD, baseX + 2, 81, baseZ + 2, 0, 15, 4, 0);
    game.setFurnaceSlot(SavesGame.OVERWORLD, baseX + 2, 81, baseZ + 2, 1, 263, 2, 0);
    game.configureFurnace(SavesGame.OVERWORLD, baseX + 2, 81, baseZ + 2, 200, 1600, 10);
    int[][] anchorInv = {{0, 4, 64, 0}, {5, 257, 1, 19}};
    game.createAndLoginPlayer("anchor", baseX + 0.5, 81.0, baseZ + 0.5, 0F, 0F, 0.0, 0.0, 0.0,
        20, 0F, null, anchorInv, new int[0][]);

    int farCx = (baseX >> 4) + 12;
    int farCz = (baseZ >> 4) + 12;
    for (int cx = farCx; cx <= farCx + 1; cx++) {
      for (int cz = farCz; cz <= farCz + 1; cz++) {
        game.preloadChunk(SavesGame.OVERWORLD, cx, cz);
      }
    }
    int fx = farCx * 16 + 4;
    int fz = farCz * 16 + 4;
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD,
        fx - 2, fx + 4, fz - 2, fz + 4, 80, 1);
    game.setBlock(SavesGame.OVERWORLD, fx, 81, fz, 54, 0);
    game.setChestSlot(SavesGame.OVERWORLD, fx, 81, fz, 0, 4, 64, 0);
    game.setChestSlot(SavesGame.OVERWORLD, fx, 81, fz, 4, 257, 1, 50);
    game.setBlock(SavesGame.OVERWORLD, fx + 2, 81, fz, 63, 0);
    game.configureSign(SavesGame.OVERWORLD, fx + 2, 81, fz,
        new String[] {"Far chunk", "", "Unload test", "123456789012345"});
    game.spawnMob(SavesGame.OVERWORLD, "Pig", fx + 0.5, 81.0, fz + 2.5, 45F, 10, false);
    game.spawnDroppedItem(SavesGame.OVERWORLD, fx + 2.5, 81.5, fz + 2.5, 265, 8, 0, 5, 10);
    game.drainLighting(SavesGame.OVERWORLD);

    for (int tick = 0; tick < 45; tick++) {
      game.tickServer();
    }
    File worldDir = new File(runDirectory, "world");
    File levelDat = new File(worldDir, "level.dat");
    File levelDatOld = new File(worldDir, "level.dat_old");
    if (!levelDat.isFile() || levelDatOld.exists()) {
      throw new IllegalStateException("tick-40 autosave state mismatch on disk");
    }
    for (int cx = farCx; cx <= farCx + 1; cx++) {
      for (int cz = farCz; cz <= farCz + 1; cz++) {
        game.queueChunkUnload(SavesGame.OVERWORLD, cx, cz);
      }
    }
    game.tickServer();
    if (game.chunkLoaded(SavesGame.OVERWORLD, farCx, farCz)) {
      throw new IllegalStateException("distant chunk failed to unload");
    }
    game.preloadChunk(SavesGame.OVERWORLD, farCx, farCz);
    if (!game.chunkLoaded(SavesGame.OVERWORLD, farCx, farCz)) {
      throw new IllegalStateException("distant chunk failed to reload from disk");
    }
    game.setBlock(SavesGame.OVERWORLD, fx + 1, 81, fz + 1, 41, 0);
    for (int tick = 0; tick < 154; tick++) {
      game.tickServer();
    }
    if (!levelDatOld.isFile()) {
      throw new IllegalStateException("tick-80..200 autosave did not rotate level.dat_old");
    }
    game.logoutPlayer("anchor");
  }
}
