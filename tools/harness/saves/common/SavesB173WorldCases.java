import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Beta 1.7.3 gap-closing cases for explicit chunk-unload persistence and Nether (DIM-1) region
 * file round-trips.
 */
final class SavesB173WorldCases {
  private SavesB173WorldCases() {
  }

  static void chunkUnloadSaveReload(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    game.create(runDir, SavesRandom.WORLD_SEED);
    int[] spawn = game.spawnPoint(SavesGame.OVERWORLD);
    int spawnCx = spawn[0] >> 4;
    int spawnCz = spawn[2] >> 4;
    game.preloadChunk(SavesGame.OVERWORLD, spawnCx, spawnCz);

    int baseCx = game.is125() ? (spawnCx + 16) : 16;
    int baseCz = game.is125() ? (spawnCz + 16) : 16;
    int[][] farOw = {{baseCx, baseCz}, {baseCx + 1, baseCz}, {-16, -16}};
    for (int[] c : farOw) {
      game.preloadChunk(SavesGame.OVERWORLD, c[0], c[1]);
    }
    int fx = baseCx * 16 + 4;
    int fz = baseCz * 16 + 4;
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD, fx - 2, fx + 4, fz - 2, fz + 4, 80, 1);
    game.setBlock(SavesGame.OVERWORLD, fx, 81, fz, 54, 0);
    game.setChestSlot(SavesGame.OVERWORLD, fx, 81, fz, 0, 264, 12, 0);
    game.setBlock(SavesGame.OVERWORLD, fx + 2, 81, fz, 63, 0);
    game.configureSign(SavesGame.OVERWORLD, fx + 2, 81, fz,
        new String[] {"Unload", "Chunk", "Save", "Test"});
    game.spawnMob(SavesGame.OVERWORLD, "Pig", fx + 1.5, 81.0, fz + 2.5, 90F, 10, true);
    game.setBlock(SavesGame.OVERWORLD, (baseCx + 1) * 16 + 3, 81, baseCz * 16 + 3, 41, 0);
    game.setBlock(SavesGame.OVERWORLD, -16 * 16 + 3, 81, -16 * 16 + 3, 57, 0);

    game.preloadChunk(SavesGame.NETHER, 16, 16);
    int nx = 16 * 16 + 4;
    int nz = 16 * 16 + 4;
    SavesFixtures.buildPlatform(game, SavesGame.NETHER, nx - 1, nx + 3, nz - 1, nz + 3, 64, 87);
    game.setBlock(SavesGame.NETHER, nx, 65, nz, 89, 0);
    if (game.is125()) {
      game.preloadChunk(SavesGame.END, 16, 16);
      SavesFixtures.buildPlatform(game, SavesGame.END, nx - 1, nx + 3, nz - 1, nz + 3, 64, 121);
      game.setBlock(SavesGame.END, nx, 65, nz, 89, 0);
      game.drainLighting(SavesGame.END);
    }
    game.drainLighting(SavesGame.OVERWORLD);
    game.drainLighting(SavesGame.NETHER);

    game.queueChunkUnload(SavesGame.OVERWORLD, spawnCx, spawnCz);
    for (int[] c : farOw) {
      game.queueChunkUnload(SavesGame.OVERWORLD, c[0], c[1]);
    }
    game.queueChunkUnload(SavesGame.NETHER, 16, 16);
    if (game.is125()) {
      game.queueChunkUnload(SavesGame.END, 16, 16);
    }
    // Single tick at worldTime=0 -> 1 runs unload100OldestChunks without tick-40 autosave.
    game.tickServer();
    SavesB173Cases.require(game.chunkLoaded(SavesGame.OVERWORLD, spawnCx, spawnCz), "spawn guard");
    for (int[] c : farOw) {
      SavesB173Cases.require(!game.chunkLoaded(SavesGame.OVERWORLD, c[0], c[1]), "OW unload");
    }
    SavesB173Cases.require(!game.chunkLoaded(SavesGame.NETHER, 16, 16), "Nether unload");
    if (game.is125()) {
      SavesB173Cases.require(!game.chunkLoaded(SavesGame.END, 16, 16), "End unload");
    }

    for (int[] c : farOw) {
      game.preloadChunk(SavesGame.OVERWORLD, c[0], c[1]);
    }
    game.preloadChunk(SavesGame.NETHER, 16, 16);
    if (game.is125()) {
      game.preloadChunk(SavesGame.END, 16, 16);
      SavesB173Cases.require(game.blockIdAt(SavesGame.END, nx, 65, nz) == 89,
          "End glowstone lost across unload");
    }
    SavesB173Cases.require(game.blockIdAt(SavesGame.OVERWORLD, (baseCx + 1) * 16 + 3, 81,
        baseCz * 16 + 3) == 41, "OW gold block lost across unload");
    SavesB173Cases.require(game.blockIdAt(SavesGame.OVERWORLD, -16 * 16 + 3, 81, -16 * 16 + 3) == 57,
        "OW diamond block lost across unload");
    SavesB173Cases.require(game.blockIdAt(SavesGame.NETHER, nx, 65, nz) == 89,
        "Nether glowstone lost across unload");
    SavesB173Cases.require(game.inspectTileEntity(SavesGame.OVERWORLD, fx, 81, fz)
        .contains("0:264x12@0"), "unloaded chest item lost");
    SavesB173Cases.require(game.inspectTileEntity(SavesGame.OVERWORLD, fx + 2, 81, fz)
        .equals("Sign[Unload|Chunk|Save|Test]"), "unloaded sign text lost");

    game.setBlock(SavesGame.OVERWORLD, fx + 1, 81, fz + 1, 42, 0);
    game.setBlock(SavesGame.NETHER, nx + 1, 65, nz + 1, 49, 0);
    game.queueChunkUnload(SavesGame.OVERWORLD, baseCx, baseCz);
    game.queueChunkUnload(SavesGame.NETHER, 16, 16);
    if (game.is125()) {
      game.setBlock(SavesGame.END, nx + 1, 65, nz + 1, 49, 0);
      game.queueChunkUnload(SavesGame.END, 16, 16);
    }
    game.tickServer();
    SavesB173Cases.require(!game.chunkLoaded(SavesGame.OVERWORLD, baseCx, baseCz),
        "OW second unload");
    SavesB173Cases.require(!game.chunkLoaded(SavesGame.NETHER, 16, 16), "Nether second unload");
    if (game.is125()) {
      SavesB173Cases.require(!game.chunkLoaded(SavesGame.END, 16, 16), "End second unload");
      game.triggerChunkQueueOverlap(SavesGame.OVERWORLD, 20, 12, 0);
      game.drainIo();
    }
  }

  static void netherRegions(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    game.create(runDir, SavesRandom.WORLD_SEED);
    int[][] nChunks = {{-1, -1}, {-1, 0}, {0, -1}, {0, 0}, {1, 0}, {0, 1}};
    for (int[] c : nChunks) {
      game.preloadChunk(SavesGame.NETHER, c[0], c[1]);
    }
    SavesFixtures.buildPlatform(game, SavesGame.NETHER, -4, 18, -4, 18, 64, 87);
    game.setBlock(SavesGame.NETHER, -2, 65, -2, 88, 0);
    game.setBlock(SavesGame.NETHER, 0, 65, 0, 89, 0);
    game.setBlock(SavesGame.NETHER, 17, 65, 2, 49, 0);
    game.setBlock(SavesGame.NETHER, 2, 65, 17, 11, 0);
    game.setBlock(SavesGame.NETHER, 1, 0, 1, 7, 0);
    game.setBlock(SavesGame.NETHER, 1, 127, 1, 89, 0);
    game.setBlock(SavesGame.NETHER, 4, 65, 4, 54, 0);
    game.setChestSlot(SavesGame.NETHER, 4, 65, 4, 0, 348, 64, 0);
    game.setChestSlot(SavesGame.NETHER, 4, 65, 4, 26, 259, 1, 20);
    game.setBlock(SavesGame.NETHER, -3, 65, -3, 54, 0);
    game.setBlock(SavesGame.NETHER, 6, 65, 4, 62, 2);
    game.setFurnaceSlot(SavesGame.NETHER, 6, 65, 4, 0, 15, 8, 0);
    game.setFurnaceSlot(SavesGame.NETHER, 6, 65, 4, 1, 263, 4, 0);
    game.configureFurnace(SavesGame.NETHER, 6, 65, 4, 800, 1600, 75);
    game.setBlock(SavesGame.NETHER, 8, 65, 4, 63, 0);
    game.configureSign(SavesGame.NETHER, 8, 65, 4,
        new String[] {"DIM-1", "123456789012345", "12345678901234567890", ""});
    game.setBlock(SavesGame.NETHER, 10, 65, 4, 52, 0);
    game.configureSpawner(SavesGame.NETHER, 10, 65, 4, "PigZombie", 120);
    game.setBlock(SavesGame.NETHER, 12, 65, 4, 23, 2);
    game.setDispenserSlot(SavesGame.NETHER, 12, 65, 4, 4, 262, 32, 0);
    game.setBlock(SavesGame.NETHER, 14, 65, 4, 25, 0);
    game.configureNoteBlock(SavesGame.NETHER, 14, 65, 4, (byte) 20);
    game.setBlock(SavesGame.NETHER, 14, 65, 6, 84, 1);
    game.configureJukebox(SavesGame.NETHER, 14, 65, 6, 2257);

    game.spawnMob(SavesGame.NETHER, "PigZombie", 4.5, 65.0, 9.5, 90F, 20, false);
    game.spawnMob(SavesGame.NETHER, "Ghast", 10.5, 68.0, 10.5, 180F, 10, false);
    game.spawnDroppedItem(SavesGame.NETHER, -2.5, 65.5, 2.5, 348, 16, 0, 5, 10);
    int[][] cargo = {{0, 87, 64, 0}};
    game.spawnMinecart(SavesGame.NETHER, 2.5, 65.5, 10.5, 1, 0, 0.0, 0.0, cargo);
    int[][] inv = {{0, 259, 1, 5}, {1, 89, 32, 0}};
    game.createAndLoginPlayerEx(SavesGame.NETHER, "netherwalker", 2.5, 65.0, 2.5, 45F, 0F,
        16, 40, 300, 0F, false, 0, null, inv, new int[0][]);
    game.drainLighting(SavesGame.NETHER);
    game.stopServer();
  }

  static void netherRegionsReload(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    File worldDir = new File(runDir, "world");
    List<int[]> nChunks = SavesRegionScan.presentChunks(
        new File(new File(worldDir, "DIM-1"), "region"), ".mcr");
    SavesB173Cases.require(nChunks.size() >= 6, "nether-regions-reload expected >=6 DIM-1 chunks");
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int[] c : nChunks) {
      game.preloadChunk(SavesGame.NETHER, c[0], c[1]);
      game.markChunkModified(SavesGame.NETHER, c[0], c[1]);
    }
    SavesB173Cases.require(game.blockIdAt(SavesGame.NETHER, 17, 65, 2) == 49, "Nether obsidian");
    SavesB173Cases.require(game.inspectTileEntity(SavesGame.NETHER, 8, 65, 4)
        .equals("Sign[DIM-1|123456789012345|123456789012345|]"), "Nether sign truncation");
    SavesB173Cases.require(game.inspectTileEntity(SavesGame.NETHER, 10, 65, 4)
        .equals("MobSpawner[PigZombie:119]"), "Nether spawner lost");
    game.reloadAndLoginPlayerEx("netherwalker");
    SavesB173Cases.require(game.inspectPlayer("netherwalker").startsWith("dim=-1 health=16 fire=40"),
        "Nether player state lost: " + game.inspectPlayer("netherwalker"));
    game.stopServer();
  }
}
