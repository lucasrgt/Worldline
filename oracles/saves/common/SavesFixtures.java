/** Deterministic world-building fixtures shared across save-format oracle cases. */
final class SavesFixtures {
  private SavesFixtures() {
  }

  static void populateScriptedWorld(SavesGame game) {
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
  }

  static void buildPlatform(SavesGame game, int dim, int x0, int x1, int z0, int z1,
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

  static void preloadAroundSpawn(SavesGame game, int dim, int radius) {
    int[] spawn = game.spawnPoint(dim);
    for (int dx = -radius; dx <= radius; dx += 16) {
      for (int dz = -radius; dz <= radius; dz += 16) {
        game.preloadChunk(dim, (spawn[0] + dx) >> 4, (spawn[2] + dz) >> 4);
      }
    }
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
}
