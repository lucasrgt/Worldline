import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * Beta 1.7.3 gap-closing cases for multi-player sessions (players/*.dat + login/logout cycles)
 * and MapStorage/MapData persistence (data/idcounts.dat + data/map_*.dat).
 */
final class SavesB173ExtraCases {
  private SavesB173ExtraCases() {
  }

  static void multiPlayerSessions(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int cx = -1; cx <= 1; cx++) {
      for (int cz = -1; cz <= 1; cz++) {
        game.preloadChunk(SavesGame.OVERWORLD, cx, cz);
      }
    }
    game.preloadChunk(SavesGame.NETHER, -1, 0);
    game.preloadChunk(SavesGame.NETHER, 0, 0);
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD, -10, 10, -10, 10, 80, 1);
    SavesFixtures.buildPlatform(game, SavesGame.NETHER, -8, 8, -8, 8, 64, 87);
    // Real bed foot & head at (6,81,6)-(6,81,7) so bob's wakeUpPlayer has a real bed block.
    game.setBlock(SavesGame.OVERWORLD, 6, 81, 6, 26, 0);
    game.setBlock(SavesGame.OVERWORLD, 6, 81, 7, 26, 8);
    game.drainLighting(SavesGame.OVERWORLD);
    game.drainLighting(SavesGame.NETHER);

    // alice: full armor, fire/air/health/fallDistance, bed spawn, logout -> reload -> mutate -> logout.
    int[][] aliceMain = {{0, 276, 1, 50}, {1, 278, 1, 120}, {8, 322, 1, 0}, {35, 4, 64, 0}};
    int[][] aliceArmor = {{0, 313, 1, 10}, {1, 312, 1, 25}, {2, 311, 1, 40}, {3, 310, 1, 5}};
    game.createAndLoginPlayerEx(SavesGame.OVERWORLD, "alice", -4.5, 81.0, 4.5, 90F, -10F,
        14, 60, 180, 3.25F, false, 0, new int[] {-8, 81, 8}, aliceMain, aliceArmor);
    game.logoutPlayer("alice");
    game.reloadAndLoginPlayerEx("alice");
    String aliceReloaded = game.inspectPlayer("alice");
    SavesB173Cases.require(aliceReloaded.contains("dim=0 health=14 fire=60 air=180 sleeping=false")
        && aliceReloaded.contains("bed=-8,81,8"), "alice reload mismatch: " + aliceReloaded);
    game.updatePlayerHealthAndFire("alice", 18, 0);
    game.logoutPlayer("alice");

    // bob: sleeping in bed -> logout writes Sleeping=1 -> reload wakes bob up cleanly.
    int[][] bobMain = {{0, 257, 1, 33}, {4, 35, 16, 11}};
    int[][] bobArmor = {{2, 307, 1, 15}};
    game.createAndLoginPlayerEx(SavesGame.OVERWORLD, "bob", 6.5, 81.0, 6.5, 0F, 0F,
        20, -20, 300, 0F, true, 42, new int[] {6, 81, 6}, bobMain, bobArmor);
    game.logoutPlayer("bob");
    game.reloadAndLoginPlayerEx("bob");
    String bobReloaded = game.inspectPlayer("bob");
    SavesB173Cases.require(bobReloaded.contains("sleeping=false sleepTimer=0"),
        "bob should wake up on reload: " + bobReloaded);

    // carol: Nether player (dim=-1), no bed spawn, fire=120, logout -> reload -> stay online.
    int[][] carolMain = {{0, 259, 1, 12}, {2, 89, 48, 0}, {7, 87, 64, 0}};
    int[][] carolArmor = {{0, 309, 1, 3}, {3, 306, 1, 7}};
    game.createAndLoginPlayerEx(SavesGame.NETHER, "carol", -4.5, 65.0, 6.5, 180F, 15F,
        9, 120, 300, 1.0F, false, 0, null, carolMain, carolArmor);
    game.logoutPlayer("carol");
    game.reloadAndLoginPlayerEx("carol");
    String carolReloaded = game.inspectPlayer("carol");
    SavesB173Cases.require(carolReloaded.contains("dim=-1 health=9 fire=120")
        && carolReloaded.contains("bed=none"), "carol reload mismatch: " + carolReloaded);

    // dave: missing player file first, then corrupt players/dave.dat caught cleanly, then saved
    // with Sleeping=1 on disk.
    game.reloadAndLoginPlayerEx("dave");
    game.logoutPlayer("dave");
    File daveDat = new File(new File(new File(runDir, "world"), "players"), "dave.dat");
    Files.write(daveDat.toPath(), new byte[] {0x1F, (byte) 0x8B, 0x08, 0x00});
    game.reloadAndLoginPlayerEx("dave");
    game.logoutPlayer("dave");
    game.createAndLoginPlayerEx(SavesGame.OVERWORLD, "dave", 2.5, 81.0, -2.5, 270F, 5F,
        15, 0, 250, 0F, true, 77, null, new int[][] {{0, 50, 32, 0}}, new int[0][]);
    game.logoutPlayer("dave");

    game.runSaveAll();
  }

  static void mapsWorldSavedData(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int cx = -1; cx <= 2; cx++) {
      for (int cz = -1; cz <= 2; cz++) {
        game.preloadChunk(SavesGame.OVERWORLD, cx, cz);
      }
    }
    game.preloadChunk(SavesGame.NETHER, 0, 0);
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD, -4, 20, -4, 20, 80, 1);
    SavesFixtures.buildPlatform(game, SavesGame.NETHER, -4, 12, -4, 12, 64, 87);
    game.drainLighting(SavesGame.OVERWORLD);
    game.drainLighting(SavesGame.NETHER);

    int id0 = game.allocateMapId(SavesGame.OVERWORLD);
    int id1 = game.allocateMapId(SavesGame.OVERWORLD);
    SavesB173Cases.require(id0 == 0 && id1 == 1, "expected map ids 0,1 got " + id0 + "," + id1);

    int[][] mapInv = {{0, 358, 1, 0}, {1, 358, 1, 1}};
    game.createAndLoginPlayerEx(SavesGame.OVERWORLD, "cartographer", 8.5, 81.0, 8.5, 45F, 0F,
        20, 0, 300, 0F, false, 0, null, mapInv, new int[0][]);
    game.createAndLoginPlayerEx(SavesGame.NETHER, "nethermapper", 4.5, 65.0, 4.5, 90F, 0F,
        20, 0, 300, 0F, false, 0, null, new int[][] {{0, 358, 1, 1}}, new int[0][]);

    byte[] colors0 = makeMapPattern(17);
    byte[] colors1 = makeMapPattern(53);
    game.createAndUseMap(SavesGame.OVERWORLD, id0, 16, -32, (byte) 0, (byte) 3, colors0,
        "cartographer");
    game.createAndUseMap(SavesGame.NETHER, id1, 0, 0, (byte) -1, (byte) 0, colors1,
        "nethermapper");
    // Overwrite map_1 once via MapStorage.setData to cover the replace-existing branch.
    game.createAndUseMap(SavesGame.OVERWORLD, id1, -64, 128, (byte) -1, (byte) 0, colors1, null);
    if (game.is125()) {
      game.preloadChunk(SavesGame.END, 0, 0);
      SavesFixtures.buildPlatform(game, SavesGame.END, -4, 8, -4, 8, 64, 121);
      game.drainLighting(SavesGame.END);
      int id2 = game.allocateMapId(SavesGame.OVERWORLD);
      game.createAndLoginPlayerEx(SavesGame.END, "endmapper", 2.5, 65.0, 2.5, 0F, 0F,
          20, 0, 300, 0F, false, 0, null, new int[][] {{0, 358, 1, id2}}, new int[0][]);
      game.createAndUseMap(SavesGame.END, id2, 0, 0, (byte) 1, (byte) 1, makeMapPattern(77),
          "endmapper");
      game.useMapAndUpdate(SavesGame.OVERWORLD, id0, "cartographer", 2, 16, false);
    }
    game.runSaveAll();
    game.drainIo();
  }

  static void mapsWorldSavedDataReload(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    File dataDir = new File(new File(runDir, "world"), "data");
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_3.dat"), (byte) 0, 32, 32,
        (byte) 9, (short) 16, (short) 16);
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_4.dat"), (byte) 0, -32, -32,
        (byte) -2, (short) 128, (short) 128);

    game.create(runDir, SavesRandom.WORLD_SEED);
    String m0 = game.inspectMap(SavesGame.OVERWORLD, "map_0");
    String m0Cached = game.inspectMap(SavesGame.OVERWORLD, "map_0");
    String m1 = game.inspectMap(SavesGame.OVERWORLD, "map_1");
    String m3 = game.inspectMap(SavesGame.OVERWORLD, "map_3");
    String m4 = game.inspectMap(SavesGame.OVERWORLD, "map_4");
    String missing = game.inspectMap(SavesGame.OVERWORLD, "map_99");

    SavesB173Cases.require(m0.equals(m0Cached) && m0.startsWith("dim=0 x=16 z=-32 scale=3"),
        "map_0 reload mismatch: " + m0);
    SavesB173Cases.require(m1.startsWith("dim=-1 x=-64 z=128 scale=0"),
        "map_1 reload mismatch: " + m1);
    SavesB173Cases.require(m3.startsWith("dim=0 x=32 z=32 scale=4"),
        "map_3 scale clamp/resize mismatch: " + m3);
    SavesB173Cases.require(m4.startsWith("dim=0 x=-32 z=-32 scale=0"),
        "map_4 negative scale clamp mismatch: " + m4);
    SavesB173Cases.require("null".equals(missing), "map_99 should be null");

    int expectedId = game.is125() ? 3 : 2;
    int nextId = game.allocateMapId(SavesGame.OVERWORLD);
    SavesB173Cases.require(nextId == expectedId,
        "idcounts.dat did not persist; expected " + expectedId + " got " + nextId);
    game.createAndUseMap(SavesGame.OVERWORLD, nextId, 0, 0, (byte) 0, (byte) 4,
        makeMapPattern(91), null);
    game.markMapDirty(SavesGame.OVERWORLD, "map_3");
    game.markMapDirty(SavesGame.OVERWORLD, "map_4");
    game.runSaveAll();
    game.drainIo();
  }

  private static byte[] makeMapPattern(int salt) {
    byte[] colors = new byte[16384];
    for (int i = 0; i < colors.length; i++) {
      colors[i] = (byte) ((i * 31 + salt) & 0x3F);
    }
    return colors;
  }
}
