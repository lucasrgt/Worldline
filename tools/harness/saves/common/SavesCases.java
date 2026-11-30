import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Deterministic save-format oracle cases executed identically against both server twins:
 * fresh-world, scripted-world, roundtrip-reload, and autosave-unload-reload.
 */
final class SavesCases {
  private SavesCases() {
  }

  static void execute(String caseName, SavesGame game, File runDirectory) throws IOException {
    Files.writeString(new File(runDirectory, "server.properties").toPath(),
        "view-distance=3\n", StandardCharsets.UTF_8);
    switch (caseName) {
      case "fresh-world":
        freshWorld(game, runDirectory);
        return;
      case "scripted-world":
        scriptedWorld(game, runDirectory);
        return;
      case "roundtrip-reload":
        roundtripReload(game, runDirectory);
        return;
      case "autosave-unload-reload":
        autosaveUnloadReload(game, runDirectory);
        return;
      default:
        throw new IllegalArgumentException("unknown save case: " + caseName);
    }
  }

  private static void freshWorld(SavesGame game, File runDirectory) {
    game.create(runDirectory, SavesRandom.WORLD_SEED, false);
    preloadAroundSpawn(game, SavesGame.OVERWORLD, 32);
    game.saveDimension(SavesGame.OVERWORLD, true);
    game.closeRegionFiles();
  }

  private static void scriptedWorld(SavesGame game, File runDirectory) {
    game.create(runDirectory, SavesRandom.WORLD_SEED, true);
    for (int cx = -2; cx <= 1; cx++) {
      for (int cz = -2; cz <= 1; cz++) {
        game.preloadChunk(SavesGame.OVERWORLD, cx, cz);
      }
    }
    game.setWorldTime(SavesGame.OVERWORLD, 18000L);
    buildPlatform(game, SavesGame.OVERWORLD, -4, 12, -4, 12, 80, 1);
    placeOverworldEdgeBlocks(game);
    placeOverworldTileEntities(game);
    spawnOverworldEntities(game);
    loginScriptedPlayer(game);
    scriptNether(game);
    game.drainLighting(SavesGame.OVERWORLD);
    game.drainLighting(SavesGame.NETHER);
    game.savePlayers();
    game.saveDimension(SavesGame.OVERWORLD, true);
    game.saveDimension(SavesGame.NETHER, true);
    game.closeRegionFiles();
  }

  private static void roundtripReload(SavesGame game, File runDirectory) throws IOException {
    File worldDir = new File(runDirectory, "world");
    List<int[]> overworldChunks = SavesRegionScan.presentChunks(new File(worldDir, "region"));
    List<int[]> netherChunks =
        SavesRegionScan.presentChunks(new File(new File(worldDir, "DIM-1"), "region"));
    if (overworldChunks.isEmpty() || netherChunks.isEmpty()) {
      throw new IllegalStateException("roundtrip-reload requires populated Case 2 world");
    }
    game.create(runDirectory, SavesRandom.WORLD_SEED, true);
    for (int[] coords : overworldChunks) {
      game.preloadChunk(SavesGame.OVERWORLD, coords[0], coords[1]);
      game.markChunkModified(SavesGame.OVERWORLD, coords[0], coords[1]);
    }
    for (int[] coords : netherChunks) {
      game.preloadChunk(SavesGame.NETHER, coords[0], coords[1]);
      game.markChunkModified(SavesGame.NETHER, coords[0], coords[1]);
    }
    game.reloadAndLoginPlayer("tester");
    game.savePlayers();
    game.saveDimension(SavesGame.OVERWORLD, true);
    game.saveDimension(SavesGame.NETHER, true);
    game.closeRegionFiles();
  }

  private static void autosaveUnloadReload(SavesGame game, File runDirectory) {
    game.create(runDirectory, SavesRandom.WORLD_SEED, false);
    int[] spawn = game.spawnPoint(SavesGame.OVERWORLD);
    preloadAroundSpawn(game, SavesGame.OVERWORLD, 32);
    int baseX = spawn[0];
    int baseZ = spawn[2];
    buildPlatform(game, SavesGame.OVERWORLD, baseX - 3, baseX + 4, baseZ - 3, baseZ + 4, 80, 1);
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
    buildPlatform(game, SavesGame.OVERWORLD, fx - 2, fx + 4, fz - 2, fz + 4, 80, 1);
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
      game.tick(false);
    }
    File levelDat = new File(new File(runDirectory, "world"), "level.dat");
    if (!levelDat.isFile()) {
      throw new IllegalStateException("tick-40 autosave did not write level.dat");
    }
    for (int cx = farCx; cx <= farCx + 1; cx++) {
      for (int cz = farCz; cz <= farCz + 1; cz++) {
        game.queueChunkUnload(SavesGame.OVERWORLD, cx, cz);
      }
    }
    game.tick(false);
    if (game.chunkLoaded(SavesGame.OVERWORLD, farCx, farCz)) {
      throw new IllegalStateException("distant chunk failed to unload");
    }
    game.preloadChunk(SavesGame.OVERWORLD, farCx, farCz);
    if (!game.chunkLoaded(SavesGame.OVERWORLD, farCx, farCz)) {
      throw new IllegalStateException("distant chunk failed to reload from disk");
    }
    game.setBlock(SavesGame.OVERWORLD, fx + 1, 81, fz + 1, 41, 0);
    for (int tick = 0; tick < 4; tick++) {
      game.tick(false);
    }
    game.savePlayers();
    game.saveDimension(SavesGame.OVERWORLD, true);
    game.closeRegionFiles();
  }

  private static void placeOverworldEdgeBlocks(SavesGame game) {
    game.setBlock(SavesGame.OVERWORLD, -1, 70, -1, 1, 0);
    game.setBlock(SavesGame.OVERWORLD, -16, 70, -16, 35, 14);
    game.setBlock(SavesGame.OVERWORLD, -17, 70, -17, 35, 11);
    game.setBlock(SavesGame.OVERWORLD, -17, 70, -16, 41, 0);
    game.setBlock(SavesGame.OVERWORLD, 15, 70, 0, 4, 0);
    game.setBlock(SavesGame.OVERWORLD, 16, 70, 0, 45, 0);
    game.setBlock(SavesGame.OVERWORLD, 0, 70, -1, 5, 0);
    game.setBlock(SavesGame.OVERWORLD, 0, 70, 0, 20, 0);
    game.setBlock(SavesGame.OVERWORLD, -1, 70, 0, 24, 0);
    game.setBlock(SavesGame.OVERWORLD, 2, 0, 2, 49, 0);
    game.setBlock(SavesGame.OVERWORLD, 2, 127, 2, 89, 0);
    game.setBlock(SavesGame.OVERWORLD, -1, 0, -1, 57, 0);
    game.setBlock(SavesGame.OVERWORLD, -1, 127, -1, 22, 0);
  }

  private static void placeOverworldTileEntities(SavesGame game) {
    game.setBlock(SavesGame.OVERWORLD, 2, 81, 2, 54, 0);
    game.setChestSlot(SavesGame.OVERWORLD, 2, 81, 2, 0, 4, 64, 0);
    game.setChestSlot(SavesGame.OVERWORLD, 2, 81, 2, 2, 257, 1, 42);
    game.setChestSlot(SavesGame.OVERWORLD, 2, 81, 2, 5, 35, 16, 14);
    game.setChestSlot(SavesGame.OVERWORLD, 2, 81, 2, 13, 351, 64, 4);
    game.setChestSlot(SavesGame.OVERWORLD, 2, 81, 2, 26, 276, 1, 100);
    game.setBlock(SavesGame.OVERWORLD, -2, 81, -2, 54, 0);

    game.setBlock(SavesGame.OVERWORLD, 4, 81, 2, 62, 2);
    game.setFurnaceSlot(SavesGame.OVERWORLD, 4, 81, 2, 0, 15, 12, 0);
    game.setFurnaceSlot(SavesGame.OVERWORLD, 4, 81, 2, 1, 263, 8, 0);
    game.setFurnaceSlot(SavesGame.OVERWORLD, 4, 81, 2, 2, 265, 3, 0);
    game.configureFurnace(SavesGame.OVERWORLD, 4, 81, 2, 1200, 1600, 135);
    game.setBlock(SavesGame.OVERWORLD, 4, 81, 4, 61, 3);
    game.setFurnaceSlot(SavesGame.OVERWORLD, 4, 81, 4, 0, 12, 16, 0);

    game.setBlock(SavesGame.OVERWORLD, 6, 81, 2, 63, 4);
    game.configureSign(SavesGame.OVERWORLD, 6, 81, 2,
        new String[] {"", "123456789012345", "", "Worldline M5"});
    game.setBlock(SavesGame.OVERWORLD, 7, 81, 2, 63, 8);
    game.configureSign(SavesGame.OVERWORLD, 7, 81, 2,
        new String[] {"ABCDEFGHIJKLMNOPQRST", "", "Over-15 test", ""});

    game.setBlock(SavesGame.OVERWORLD, 8, 81, 2, 52, 0);
    game.configureSpawner(SavesGame.OVERWORLD, 8, 81, 2, "Skeleton", 140);

    game.setBlock(SavesGame.OVERWORLD, 10, 81, 2, 23, 3);
    game.setDispenserSlot(SavesGame.OVERWORLD, 10, 81, 2, 0, 262, 64, 0);
    game.setDispenserSlot(SavesGame.OVERWORLD, 10, 81, 2, 8, 332, 16, 0);

    game.setBlock(SavesGame.OVERWORLD, 10, 81, 4, 25, 0);
    game.configureNoteBlock(SavesGame.OVERWORLD, 10, 81, 4, (byte) 12);

    game.setBlock(SavesGame.OVERWORLD, 10, 81, 6, 84, 1);
    game.configureJukebox(SavesGame.OVERWORLD, 10, 81, 6, 2256);
  }

  private static void spawnOverworldEntities(SavesGame game) {
    game.spawnDroppedItem(SavesGame.OVERWORLD, 2.5, 81.5, 6.5, 278, 1, 15, 25, 10);
    game.spawnDroppedItem(SavesGame.OVERWORLD, -1.5, 81.5, -1.5, 4, 64, 0, 12, 5);
    game.spawnArrow(SavesGame.OVERWORLD, 4.5, 81.5, 6.5, 0.4, 0.1, -0.2, true, 2);
    game.spawnMinecart(SavesGame.OVERWORLD, 6.5, 81.5, 6.5, 0, 0, 0.0, 0.0, new int[0][]);
    int[][] cargo = {{0, 1, 64, 0}, {10, 267, 1, 33}};
    game.spawnMinecart(SavesGame.OVERWORLD, 8.5, 81.5, 6.5, 1, 0, 0.0, 0.0, cargo);
    game.spawnMinecart(SavesGame.OVERWORLD, 10.5, 81.5, 6.5, 2, 900, 0.25, -0.15, new int[0][]);
    game.spawnMob(SavesGame.OVERWORLD, "Pig", 3.5, 81.0, 9.5, 30F, 8, true);
    game.spawnMob(SavesGame.OVERWORLD, "Skeleton", 6.5, 81.0, 9.5, 90F, 16, false);
    game.spawnMob(SavesGame.OVERWORLD, "Zombie", 9.5, 81.0, 9.5, 180F, 18, false);
  }

  private static void loginScriptedPlayer(SavesGame game) {
    int[][] mainSlots = {
        {0, 257, 1, 73},
        {2, 4, 64, 0},
        {8, 35, 32, 11},
        {35, 50, 64, 0}
    };
    int[][] armorSlots = {
        {0, 309, 1, 12},
        {2, 311, 1, 55},
        {3, 298, 1, 5}
    };
    int[] bedSpawn = {-4, 81, 4};
    game.createAndLoginPlayer("tester", -3.25, 81.0, 4.75, 45.5F, -12.25F, 0.125, -0.05, 0.25,
        17, 1.5F, bedSpawn, mainSlots, armorSlots);
  }

  private static void scriptNether(SavesGame game) {
    for (int cx = -1; cx <= 0; cx++) {
      for (int cz = -1; cz <= 0; cz++) {
        game.preloadChunk(SavesGame.NETHER, cx, cz);
      }
    }
    buildPlatform(game, SavesGame.NETHER, -3, 5, -3, 5, 64, 87);
    game.setBlock(SavesGame.NETHER, -1, 64, -1, 88, 0);
    game.setBlock(SavesGame.NETHER, 0, 64, 0, 89, 0);
    game.setBlock(SavesGame.NETHER, 1, 0, 1, 49, 0);
    game.setBlock(SavesGame.NETHER, 1, 127, 1, 89, 0);
    game.setBlock(SavesGame.NETHER, 2, 65, 2, 54, 0);
    game.setChestSlot(SavesGame.NETHER, 2, 65, 2, 0, 348, 64, 0);
    game.setChestSlot(SavesGame.NETHER, 2, 65, 2, 4, 259, 1, 11);
    game.spawnMob(SavesGame.NETHER, "PigZombie", 4.5, 65.0, 4.5, 270F, 20, false);
    game.spawnDroppedItem(SavesGame.NETHER, -2.5, 65.5, -2.5, 87, 32, 0, 7, 10);
  }

  private static void buildPlatform(SavesGame game, int dim, int x0, int x1, int z0, int z1,
      int floorY, int floorBlock) {
    for (int x = x0; x <= x1; x++) {
      for (int z = z0; z <= z1; z++) {
        game.setBlock(dim, x, floorY, z, floorBlock, 0);
        for (int y = floorY + 1; y <= floorY + 6; y++) {
          game.setBlock(dim, x, y, z, 0, 0);
        }
      }
    }
  }

  private static void preloadAroundSpawn(SavesGame game, int dim, int radius) {
    int[] spawn = game.spawnPoint(dim);
    for (int dx = -radius; dx <= radius; dx += 16) {
      for (int dz = -radius; dz <= radius; dz += 16) {
        game.preloadChunk(dim, (spawn[0] + dx) >> 4, (spawn[2] + dz) >> 4);
      }
    }
  }
}
