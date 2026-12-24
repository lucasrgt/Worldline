import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Deterministic save-format oracle cases executed identically against both server twins across
 * real save paths: console save-all, server stop, in-tick autosave, and 1.2.5 McRegion upgrade.
 */
final class SavesCases {
  private SavesCases() {
  }

  static void execute(String caseName, SavesGame game, File runDirectory) throws IOException {
    if ("fresh-world".equals(caseName)) {
      freshWorld(game, runDirectory, false);
    } else if ("fresh-world-stop".equals(caseName)) {
      freshWorld(game, runDirectory, true);
    } else if ("scripted-world".equals(caseName)) {
      scriptedWorld(game, runDirectory, false);
    } else if ("scripted-world-stop".equals(caseName)) {
      scriptedWorld(game, runDirectory, true);
    } else if ("roundtrip-reload".equals(caseName)) {
      roundtripReload(game, runDirectory, false);
    } else if ("roundtrip-reload-stop".equals(caseName)) {
      roundtripReload(game, runDirectory, true);
    } else if ("autosave-unload-reload".equals(caseName)) {
      autosaveUnloadReload(game, runDirectory);
    } else if ("mcregion-upgrade".equals(caseName)) {
      mcRegionUpgrade(game, runDirectory);
    } else if ("level-dat-old-missing".equals(caseName)) {
      SavesB173Cases.levelDatOldMissing(game, runDirectory);
    } else if ("level-dat-old-corrupt".equals(caseName)) {
      SavesB173Cases.levelDatOldCorrupt(game, runDirectory);
    } else if ("corrupt-region-recovery".equals(caseName)) {
      if (game.is125()) {
        Saves125Cases.corruptRegionRecovery(game, runDirectory);
      } else {
        SavesB173Cases.corruptRegionRecovery(game, runDirectory);
      }
    } else if ("chunk-unload-save-reload".equals(caseName)) {
      SavesB173WorldCases.chunkUnloadSaveReload(game, runDirectory);
    } else if ("nether-regions".equals(caseName)) {
      SavesB173WorldCases.netherRegions(game, runDirectory);
    } else if ("nether-regions-reload".equals(caseName)) {
      SavesB173WorldCases.netherRegionsReload(game, runDirectory);
    } else if ("nether-end-regions".equals(caseName)) {
      Saves125Cases.netherEndRegions(game, runDirectory);
    } else if ("nether-end-regions-reload".equals(caseName)) {
      Saves125Cases.netherEndRegionsReload(game, runDirectory);
    } else if ("multi-player-sessions".equals(caseName)) {
      if (game.is125()) {
        Saves125Cases.multiPlayerSessions(game, runDirectory);
      } else {
        SavesB173ExtraCases.multiPlayerSessions(game, runDirectory);
      }
    } else if ("session-lock-contention".equals(caseName)) {
      SavesB173Cases.sessionLockContention(game, runDirectory);
    } else if ("alpha-to-mcregion-convert".equals(caseName)) {
      SavesB173Cases.alphaToMcRegionConvert(game, runDirectory);
    } else if ("mcregion-upgrade-flat".equals(caseName)) {
      Saves125Cases.mcRegionUpgradeFlat(game, runDirectory);
    } else if ("maps-worldsaveddata".equals(caseName)) {
      SavesB173ExtraCases.mapsWorldSavedData(game, runDirectory);
    } else if ("maps-worldsaveddata-reload".equals(caseName)) {
      SavesB173ExtraCases.mapsWorldSavedDataReload(game, runDirectory);
    } else if ("tile-entities-edge-values".equals(caseName)) {
      SavesB173TileCases.tileEntitiesEdgeValues(game, runDirectory);
    } else if ("tile-entities-edge-reload".equals(caseName)) {
      SavesB173TileCases.tileEntitiesEdgeReload(game, runDirectory);
    } else if ("level-dat-atomic-swap".equals(caseName)) {
      SavesEdgeCases.levelDatAtomicSwap(game, runDirectory);
    } else if ("region-edge-limits".equals(caseName)) {
      SavesEdgeCases.regionEdgeLimits(game, runDirectory);
    } else if ("region-cache-eviction".equals(caseName)) {
      SavesPersistCases.regionCacheEviction(game, runDirectory);
    } else if ("all-entities-roundtrip".equals(caseName)) {
      SavesPersistCases.allEntitiesRoundtrip(game, runDirectory);
    } else if ("all-entities-reload".equals(caseName)) {
      SavesPersistCases.allEntitiesReload(game, runDirectory);
    } else if ("nbt-edge-and-guards".equals(caseName)) {
      SavesPersistCases.nbtEdgeAndGuards(game, runDirectory);
    } else if ("maps-bounds-and-sync".equals(caseName)) {
      SavesPersistCases.mapsBoundsAndSync(game, runDirectory);
    } else if ("mcregion-upgrade-full-blocks".equals(caseName)) {
      SavesPersistCases.mcRegionUpgradeFullBlocks(game, runDirectory);
    } else if ("night-fight-at-4096".equals(caseName)) {
      SavesPersistCases.nightFightAt4096(game, runDirectory);
    } else {
      throw new IllegalArgumentException("unknown save case: " + caseName);
    }
  }

  static void writeProperties(File runDirectory, boolean allowNether) throws IOException {
    String text = "view-distance=3\nallow-nether=" + allowNether + "\n";
    Files.write(new File(runDirectory, "server.properties").toPath(),
        text.getBytes(StandardCharsets.UTF_8));
  }

  private static void finishSave(SavesGame game, boolean useStop) {
    if (useStop) {
      game.stopServer();
    } else {
      game.runSaveAll();
    }
    game.drainIo();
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
    if (game.is125()) {
      Saves125Fixtures.populateScriptedWorld(game);
    } else {
      SavesFixtures.populateScriptedWorld(game);
    }
    finishSave(game, useStop);
  }

  private static void roundtripReload(SavesGame game, File runDirectory, boolean useStop)
      throws IOException {
    writeProperties(runDirectory, true);
    File worldDir = new File(runDirectory, "world");
    String ext = game.is125() ? ".mca" : ".mcr";
    List<int[]> overworldChunks = SavesRegionScan.presentChunks(new File(worldDir, "region"), ext);
    List<int[]> netherChunks = SavesRegionScan.presentChunks(
        new File(new File(worldDir, "DIM-1"), "region"), ext);
    if (overworldChunks.isEmpty() || netherChunks.isEmpty()) {
      throw new IllegalStateException("roundtrip-reload requires populated scripted world");
    }
    List<int[]> endChunks = game.is125()
        ? SavesRegionScan.presentChunks(new File(new File(worldDir, "DIM1"), "region"), ext)
        : null;
    if (game.is125() && (endChunks == null || endChunks.isEmpty())) {
      throw new IllegalStateException("1.2.5 roundtrip-reload requires populated End chunks");
    }
    game.create(runDirectory, SavesRandom.WORLD_SEED);
    reloadAndMark(game, SavesGame.OVERWORLD, overworldChunks);
    reloadAndMark(game, SavesGame.NETHER, netherChunks);
    if (game.is125()) {
      reloadAndMark(game, SavesGame.END, endChunks);
      game.reloadMapData(SavesGame.OVERWORLD, "map_0");
    }
    game.reloadAndLoginPlayer("tester");
    finishSave(game, useStop);
  }

  private static void reloadAndMark(SavesGame game, int dim, List<int[]> chunks) {
    for (int[] coords : chunks) {
      game.preloadChunk(dim, coords[0], coords[1]);
      game.markChunkModified(dim, coords[0], coords[1]);
    }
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
    game.drainIo();
  }

  private static void mcRegionUpgrade(SavesGame game, File runDirectory) throws IOException {
    writeProperties(runDirectory, true);
    SavesMcRegionSeed.writeSeedWorld(new File(runDirectory, "world"), SavesRandom.WORLD_SEED);
    game.convertMcRegionToAnvil(runDirectory);
    game.create(runDirectory, SavesRandom.WORLD_SEED);
    int[][] overworldCoords = {{0, 0}, {1, 0}, {-1, -1}};
    for (int[] c : overworldCoords) {
      game.preloadChunk(SavesGame.OVERWORLD, c[0], c[1]);
    }
    game.preloadChunk(SavesGame.NETHER, 0, 0);
    game.preloadChunk(SavesGame.END, 0, 0);
    game.setBlock(SavesGame.OVERWORLD, 3, 200, 3, 41, 0);
    game.runSaveAll();
    game.drainIo();
  }
}
