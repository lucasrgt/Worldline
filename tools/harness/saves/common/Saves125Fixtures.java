/**
 * Deterministic Minecraft 1.2.5 world-building fixtures covering Anvil 256-height sections,
 * Overworld + Nether + The End, all 11 vanilla 1.2.5 TileEntities, TileTicks, 1.2.5 entities,
 * enchanted items, MapData (data/idcounts.dat + data/map_0.dat), and 1.2.5 player NBT fields.
 */
final class Saves125Fixtures {
  private Saves125Fixtures() {
  }

  static void populateScriptedWorld(SavesGame game) {
    for (int cx = -2; cx <= 1; cx++) {
      for (int cz = -2; cz <= 1; cz++) {
        game.preloadChunk(SavesGame.OVERWORLD, cx, cz);
      }
    }
    game.setWorldTime(SavesGame.OVERWORLD, 18000L);
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD, -4, 14, -4, 12, 80, 1);
    placeOverworldBlocks(game);
    placeOverworldTileEntities(game);
    spawnOverworldEntities(game);
    loginScripted125Player(game);
    createScriptedMap(game);
    scriptNether(game);
    scriptEnd(game);
    game.drainLighting(SavesGame.OVERWORLD);
    game.drainLighting(SavesGame.NETHER);
    game.drainLighting(SavesGame.END);
  }

  private static void placeOverworldBlocks(SavesGame game) {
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
    game.setBlock(SavesGame.OVERWORLD, 2, 140, 2, 35, 5);
    game.setBlock(SavesGame.OVERWORLD, 2, 200, 2, 41, 0);
    game.setBlock(SavesGame.OVERWORLD, 2, 255, 2, 57, 0);
    game.setBlock(SavesGame.OVERWORLD, -1, 0, -1, 57, 0);
    game.setBlock(SavesGame.OVERWORLD, -1, 255, -1, 22, 0);
    game.setBlock(SavesGame.OVERWORLD, 12, 81, 4, 93, 2);
    game.scheduleBlockTick(SavesGame.OVERWORLD, 12, 81, 4, 93, 4);
    game.setBlock(SavesGame.OVERWORLD, 12, 82, 6, 12, 0);
    game.scheduleBlockTick(SavesGame.OVERWORLD, 12, 82, 6, 12, 3);
  }

  private static void placeOverworldTileEntities(SavesGame game) {
    game.setBlock(SavesGame.OVERWORLD, 2, 81, 2, 54, 0);
    game.setChestSlot(SavesGame.OVERWORLD, 2, 81, 2, 0, 4, 64, 0);
    game.setChestSlot(SavesGame.OVERWORLD, 2, 81, 2, 2, 257, 1, 42);
    game.setChestSlot(SavesGame.OVERWORLD, 2, 81, 2, 5, 35, 16, 14);
    game.setChestSlot(SavesGame.OVERWORLD, 2, 81, 2, 13, 351, 64, 4);
    game.setChestSlotEnchanted(SavesGame.OVERWORLD, 2, 81, 2, 26, 276, 1, 100,
        new int[][] {{16, 4}, {20, 2}});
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
        new String[] {"", "123456789012345", "", "Worldline 125"});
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

    game.setBlock(SavesGame.OVERWORLD, 6, 81, 4, 116, 0);

    game.setBlock(SavesGame.OVERWORLD, 8, 81, 4, 117, 7);
    game.setBrewingSlot(SavesGame.OVERWORLD, 8, 81, 4, 0, 373, 1, 8193);
    game.setBrewingSlot(SavesGame.OVERWORLD, 8, 81, 4, 1, 373, 1, 8194);
    game.setBrewingSlot(SavesGame.OVERWORLD, 8, 81, 4, 2, 373, 1, 16396);
    game.setBrewingSlot(SavesGame.OVERWORLD, 8, 81, 4, 3, 377, 1, 0);
    game.configureBrewingStand(SavesGame.OVERWORLD, 8, 81, 4, 180);

    game.placeMovingPiston(SavesGame.OVERWORLD, 12, 81, 2, 1, 0, 2, true, false, 0.5F);
    game.setBlock(SavesGame.OVERWORLD, 8, 81, 6, 119, 0);
  }

  private static void spawnOverworldEntities(SavesGame game) {
    game.spawnDroppedItemEnchanted(SavesGame.OVERWORLD, 2.5, 81.5, 6.5, 278, 1, 15, 25, 10,
        new int[][] {{32, 3}, {34, 2}});
    game.spawnDroppedItem(SavesGame.OVERWORLD, -1.5, 81.5, -1.5, 4, 64, 0, 12, 5);
    game.spawnArrow(SavesGame.OVERWORLD, 4.5, 81.5, 6.5, 0.4, 0.1, -0.2, true, 2);
    game.spawnMinecart(SavesGame.OVERWORLD, 6.5, 81.5, 6.5, 0, 0, 0.0, 0.0, new int[0][]);
    int[][] cargo = {{0, 1, 64, 0}, {10, 267, 1, 33}};
    game.spawnMinecart(SavesGame.OVERWORLD, 8.5, 81.5, 6.5, 1, 0, 0.0, 0.0, cargo);
    game.spawnMinecart(SavesGame.OVERWORLD, 10.5, 81.5, 6.5, 2, 900, 0.25, -0.15, new int[0][]);
    game.spawnMob(SavesGame.OVERWORLD, "Pig", 3.5, 81.0, 9.5, 30F, 8, true);
    game.spawnMob(SavesGame.OVERWORLD, "Skeleton", 6.5, 81.0, 9.5, 90F, 16, false);
    game.spawnMob(SavesGame.OVERWORLD, "Zombie", 9.5, 81.0, 9.5, 180F, 18, false);
    game.spawn125Entity(SavesGame.OVERWORLD, "Villager", 11.5, 81.0, 9.5, 120F, 20, 2, null);
    game.spawn125Entity(SavesGame.OVERWORLD, "Wolf", 12.5, 81.0, 9.5, 60F, 16, 0, "tester");
    game.spawn125Entity(SavesGame.OVERWORLD, "Enderman", 13.5, 81.0, 9.5, 210F, 35, 2, null);
  }

  private static void loginScripted125Player(SavesGame game) {
    int[][] mainSlots = {
        {0, 276, 1, 25},
        {1, 278, 1, 73},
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
    int[][] mainEnchants = {
        {0, 16, 3},
        {0, 20, 1},
        {1, 32, 4},
        {1, 34, 3}
    };
    int[][] potions = {
        {1, 600, 1},
        {10, 240, 0},
        {12, 1200, 0}
    };
    game.configure125Player("tester", 16, 3.5F, 1.25F, 25, 14, 295, 0.45F, 0, false, false,
        mainEnchants, potions);
  }

  private static void createScriptedMap(SavesGame game) {
    byte[] colors = new byte[16384];
    for (int i = 0; i < colors.length; i++) {
      colors[i] = (byte) ((i * 31 + 7) & 63);
    }
    game.createMapData(SavesGame.OVERWORLD, 0, 0, (byte) 0, (byte) 3, colors);
  }

  private static void scriptNether(SavesGame game) {
    for (int cx = -1; cx <= 0; cx++) {
      for (int cz = -1; cz <= 0; cz++) {
        game.preloadChunk(SavesGame.NETHER, cx, cz);
      }
    }
    SavesFixtures.buildPlatform(game, SavesGame.NETHER, -3, 5, -3, 5, 64, 87);
    game.setBlock(SavesGame.NETHER, -1, 64, -1, 88, 0);
    game.setBlock(SavesGame.NETHER, 0, 64, 0, 89, 0);
    game.setBlock(SavesGame.NETHER, 1, 64, 1, 112, 0);
    game.setBlock(SavesGame.NETHER, 1, 0, 1, 49, 0);
    game.setBlock(SavesGame.NETHER, 1, 127, 1, 89, 0);
    game.setBlock(SavesGame.NETHER, 2, 65, 2, 54, 0);
    game.setChestSlot(SavesGame.NETHER, 2, 65, 2, 0, 348, 64, 0);
    game.setChestSlot(SavesGame.NETHER, 2, 65, 2, 4, 369, 8, 0);
    game.setChestSlot(SavesGame.NETHER, 2, 65, 2, 5, 372, 16, 0);
    game.setBlock(SavesGame.NETHER, 4, 65, 2, 93, 1);
    game.scheduleBlockTick(SavesGame.NETHER, 4, 65, 2, 93, 6);
    game.spawnMob(SavesGame.NETHER, "PigZombie", 4.5, 65.0, 4.5, 270F, 20, false);
    game.spawn125Entity(SavesGame.NETHER, "Blaze", -1.5, 66.0, 3.5, 180F, 20, 0, null);
    game.spawnDroppedItem(SavesGame.NETHER, -2.5, 65.5, -2.5, 87, 32, 0, 7, 10);
  }

  private static void scriptEnd(SavesGame game) {
    for (int cx = -1; cx <= 0; cx++) {
      for (int cz = -1; cz <= 0; cz++) {
        game.preloadChunk(SavesGame.END, cx, cz);
      }
    }
    SavesFixtures.buildPlatform(game, SavesGame.END, -3, 5, -3, 5, 64, 121);
    game.setBlock(SavesGame.END, 0, 64, 0, 49, 0);
    game.setBlock(SavesGame.END, 1, 65, 1, 120, 4);
    game.setBlock(SavesGame.END, 2, 65, 1, 119, 0);
    game.setBlock(SavesGame.END, 0, 250, 0, 49, 0);
    game.setBlock(SavesGame.END, -2, 65, 2, 54, 0);
    game.setChestSlot(SavesGame.END, -2, 65, 2, 0, 368, 16, 0);
    game.setChestSlot(SavesGame.END, -2, 65, 2, 1, 381, 4, 0);
    game.spawn125Entity(SavesGame.END, "Enderman", 3.5, 65.0, 3.5, 45F, 40, 121, null);
    game.spawn125Entity(SavesGame.END, "EnderCrystal", -1.5, 66.0, -1.5, 0F, 5, 0, null);
    game.spawnDroppedItem(SavesGame.END, 3.5, 65.5, -1.5, 121, 16, 0, 4, 10);
  }
}
