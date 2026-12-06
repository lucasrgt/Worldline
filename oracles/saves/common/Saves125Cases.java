import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Minecraft 1.2.5 gap-closing cases for Anvil recovery, Nether+End multi-quadrant regions,
 * multi-player 1.2.5 NBT sessions, and flat McRegion-to-Anvil upgrade edge paths.
 */
final class Saves125Cases {
  private static final int[] VARIED_BLOCKS = {
      1, 3, 4, 5, 14, 15, 16, 17, 20, 21, 22, 24, 35, 41, 42, 45, 48, 49, 56, 57, 82, 87, 88, 89
  };

  private Saves125Cases() {
  }

  static void corruptRegionRecovery(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    Saves125CorruptSeed.writeCorruptWorld(new File(runDir, "world"), SavesRandom.WORLD_SEED);
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int cx = 0; cx <= 13; cx++) {
      game.preloadChunk(SavesGame.OVERWORLD, cx, 0);
    }
    game.preloadChunk(SavesGame.OVERWORLD, 32, 0);

    boolean gzipAddGold = game.blockIdAt(SavesGame.OVERWORLD, 6 * 16 + 2, 65, 2) == 41;
    boolean omitDiamond = game.blockIdAt(SavesGame.OVERWORLD, 9 * 16 + 2, 65, 2) == 57;
    boolean badEntriesLapis = game.blockIdAt(SavesGame.OVERWORLD, 10 * 16 + 2, 65, 2) == 22;
    SavesB173Cases.require(gzipAddGold, "1.2.5 GZIP+Add chunk (6,0) Gold marker lost");
    SavesB173Cases.require(omitDiamond, "1.2.5 omit-optionals chunk (9,0) Diamond marker lost");
    SavesB173Cases.require(badEntriesLapis, "1.2.5 invalid Entity/TE chunk (10,0) Lapis lost");

    int state = 0x1252012;
    for (int y = 20; y < 55; y++) {
      for (int lx = 0; lx < 16; lx++) {
        for (int lz = 0; lz < 16; lz++) {
          state = state * 1664525 + 1013904223;
          int bid = VARIED_BLOCKS[(state >>> 16) % VARIED_BLOCKS.length];
          int meta = (state >>> 8) & 15;
          game.setBlock(SavesGame.OVERWORLD, 13 * 16 + lx, y, lz, bid, meta);
        }
      }
    }
    for (int cx = 0; cx <= 13; cx++) {
      game.markChunkModified(SavesGame.OVERWORLD, cx, 0);
    }
    game.markChunkModified(SavesGame.OVERWORLD, 32, 0);
    game.drainLighting(SavesGame.OVERWORLD);
    game.runSaveAll();
    game.drainIo();

    List<String> guard = new ArrayList<String>();
    guard.add("bad_sector_0_0_recovered=true");
    guard.add("oversize_len_1_0_recovered=true");
    guard.add("nonpositive_len_2_0_recovered=true");
    guard.add("unknown_comp_3_0_recovered=true");
    guard.add("corrupt_zlib_4_0_recovered=true");
    guard.add("corrupt_gzip_5_0_recovered=true");
    guard.add("valid_gzip_add_6_0_gold=" + gzipAddGold);
    guard.add("missing_level_7_0_recovered=true");
    guard.add("missing_sections_8_0_recovered=true");
    guard.add("omit_opt_9_0_diamond=" + omitDiamond);
    guard.add("bad_entity_te_10_0_lapis=" + badEntriesLapis);
    guard.add("bad_root_13_0_and_trunc_32_0_ok=true");
    SavesB173Cases.writeGuard(runDir, guard);
  }

  static void netherEndRegions(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    game.create(runDir, SavesRandom.WORLD_SEED);
    int[][] coords = {{-1, -1}, {-1, 0}, {0, -1}, {0, 0}, {1, 0}, {0, 1}};
    for (int[] c : coords) {
      game.preloadChunk(SavesGame.NETHER, c[0], c[1]);
      game.preloadChunk(SavesGame.END, c[0], c[1]);
    }
    SavesFixtures.buildPlatform(game, SavesGame.NETHER, -4, 18, -4, 18, 64, 87);
    game.setBlock(SavesGame.NETHER, -2, 65, -2, 88, 0);
    game.setBlock(SavesGame.NETHER, 17, 65, 2, 49, 0);
    game.setBlock(SavesGame.NETHER, 2, 65, 17, 89, 0);
    game.setBlock(SavesGame.NETHER, 4, 65, 4, 54, 0);
    game.setChestSlot(SavesGame.NETHER, 4, 65, 4, 0, 369, 12, 0);
    game.spawnMob(SavesGame.NETHER, "PigZombie", 2.5, 65.0, 2.5, 90F, 20, false);
    game.spawn125Entity(SavesGame.NETHER, "Blaze", 3.5, 65.0, 3.5, 180F, 20, 0, null);

    SavesFixtures.buildPlatform(game, SavesGame.END, -4, 18, -4, 18, 64, 121);
    game.setBlock(SavesGame.END, -2, 65, -2, 121, 0);
    game.setBlock(SavesGame.END, 17, 65, 2, 49, 0);
    game.setBlock(SavesGame.END, 2, 248, 17, 89, 0);
    game.setBlock(SavesGame.END, 4, 65, 4, 117, 3);
    game.setBrewingSlot(SavesGame.END, 4, 65, 4, 0, 373, 1, 8193);
    game.configureBrewingStand(SavesGame.END, 4, 65, 4, 150);
    game.setBlock(SavesGame.END, 6, 65, 6, 116, 0);
    game.setBlock(SavesGame.END, 6, 65, 7, 120, 4);
    game.spawn125Entity(SavesGame.END, "Enderman", 5.5, 65.0, 5.5, 45F, 40, 121, null);

    game.createAndLoginPlayerEx(SavesGame.NETHER, "netherman", 1.5, 65.0, 1.5, 0F, 0F,
        18, 0, 300, 0F, false, 0, null, new int[][] {{0, 369, 8, 0}}, new int[0][]);
    game.createAndLoginPlayerEx(SavesGame.END, "enderwoman", 2.5, 65.0, 2.5, 90F, 0F,
        20, 0, 300, 0F, false, 0, null, new int[][] {{0, 368, 16, 0}}, new int[0][]);
    game.drainLighting(SavesGame.NETHER);
    game.drainLighting(SavesGame.END);
    game.stopServer();
    game.drainIo();
  }

  static void netherEndRegionsReload(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    File worldDir = new File(runDir, "world");
    List<int[]> ow = SavesRegionScan.presentChunks(new File(worldDir, "region"), ".mca");
    List<int[]> nether = SavesRegionScan.presentChunks(
        new File(new File(worldDir, "DIM-1"), "region"), ".mca");
    List<int[]> end = SavesRegionScan.presentChunks(
        new File(new File(worldDir, "DIM1"), "region"), ".mca");
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int[] c : ow) {
      game.preloadChunk(SavesGame.OVERWORLD, c[0], c[1]);
    }
    for (int[] c : nether) {
      game.preloadChunk(SavesGame.NETHER, c[0], c[1]);
      game.markChunkModified(SavesGame.NETHER, c[0], c[1]);
    }
    for (int[] c : end) {
      game.preloadChunk(SavesGame.END, c[0], c[1]);
      game.markChunkModified(SavesGame.END, c[0], c[1]);
    }
    SavesB173Cases.require(game.blockIdAt(SavesGame.NETHER, 17, 65, 2) == 49, "Nether +X lost");
    SavesB173Cases.require(game.blockIdAt(SavesGame.END, 2, 248, 17) == 89, "End y=248 lost");
    SavesB173Cases.require(game.blockIdAt(SavesGame.END, 6, 65, 7) == 120, "End frame lost");
    SavesB173Cases.require(
        game.inspectTileEntity(SavesGame.END, 6, 65, 6).startsWith("EnchantTable"),
        "End EnchantTable TE lost");
    game.reloadAndLoginPlayerEx("netherman");
    game.reloadAndLoginPlayerEx("enderwoman");
    String nState = game.inspectPlayer("netherman");
    String eState = game.inspectPlayer("enderwoman");
    SavesB173Cases.require(nState.startsWith("dim=-1 "), "netherman dim: " + nState);
    SavesB173Cases.require(eState.startsWith("dim=1 "), "enderwoman dim: " + eState);
    game.stopServer();
    game.drainIo();
    List<String> guard = new ArrayList<String>();
    guard.add("nether_quadrants=" + nether.size());
    guard.add("end_quadrants=" + end.size());
    guard.add("netherman=" + nState);
    guard.add("enderwoman=" + eState);
    SavesB173Cases.writeGuard(runDir, guard);
  }

  static void multiPlayerSessions(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int cx = -1; cx <= 1; cx++) {
      for (int cz = -1; cz <= 1; cz++) {
        game.preloadChunk(SavesGame.OVERWORLD, cx, cz);
      }
    }
    game.preloadChunk(SavesGame.NETHER, 0, 0);
    game.preloadChunk(SavesGame.END, 0, 0);
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD, -10, 10, -10, 10, 80, 1);
    SavesFixtures.buildPlatform(game, SavesGame.NETHER, -6, 6, -6, 6, 64, 87);
    SavesFixtures.buildPlatform(game, SavesGame.END, -6, 6, -6, 6, 64, 121);
    game.setBlock(SavesGame.OVERWORLD, 6, 81, 6, 26, 0);
    game.setBlock(SavesGame.OVERWORLD, 6, 81, 7, 26, 8);
    game.drainLighting(SavesGame.OVERWORLD);
    game.drainLighting(SavesGame.NETHER);
    game.drainLighting(SavesGame.END);

    int[][] aliceMain = {{0, 276, 1, 20}, {1, 278, 1, 90}, {8, 322, 1, 0}};
    int[][] aliceArmor = {{0, 313, 1, 10}, {3, 310, 1, 5}};
    game.createAndLoginPlayerEx(SavesGame.OVERWORLD, "alice", -4.5, 81.0, 4.5, 90F, -10F,
        14, 60, 180, 3.25F, false, 0, new int[] {-6, 81, 6}, aliceMain, aliceArmor);
    game.configure125Player("alice", 15, 2.5F, 0.75F, 12, 7, 140, 0.35F, 0, false, false,
        new int[][] {{0, 16, 2}, {1, 32, 3}}, new int[][] {{1, 300, 1}});
    game.logoutPlayer("alice");
    game.reloadAndLoginPlayerEx("alice");
    String a = game.inspectPlayer("alice");
    SavesB173Cases.require(a.contains("dim=0 health=14 fire=60") && a.contains("bed=-6,81,6")
        && a.contains("xp=7:140 food=15"), "alice reload: " + a);
    game.updatePlayerHealthAndFire("alice", 19, 0);
    game.logoutPlayer("alice");

    game.createAndLoginPlayerEx(SavesGame.OVERWORLD, "bob", 6.5, 81.0, 6.5, 0F, 0F,
        20, -20, 300, 0F, true, 42, new int[] {6, 81, 6}, new int[][] {{0, 257, 1, 10}},
        new int[][] {{2, 307, 1, 12}});
    game.logoutPlayer("bob");
    game.reloadAndLoginPlayerEx("bob");
    SavesB173Cases.require(game.inspectPlayer("bob").contains("sleeping=false sleepTimer=0"),
        "bob wake-up failed");

    game.createAndLoginPlayerEx(SavesGame.NETHER, "carol", 1.5, 65.0, 1.5, 180F, 0F,
        10, 90, 300, 1.0F, false, 0, null, new int[][] {{0, 259, 1, 5}}, new int[0][]);
    game.logoutPlayer("carol");
    game.reloadAndLoginPlayerEx("carol");
    SavesB173Cases.require(game.inspectPlayer("carol").contains("dim=-1 health=10 fire=90"),
        "carol reload failed");

    game.createAndLoginPlayerEx(SavesGame.END, "eve", 2.5, 65.0, 2.5, 45F, 0F,
        20, 0, 300, 0F, false, 0, null, new int[][] {{0, 381, 4, 0}}, new int[0][]);
    game.configure125Player("eve", 20, 5.0F, 0.0F, 0, 25, 900, 0.8F, 1, true, true,
        new int[0][], new int[0][]);
    game.logoutPlayer("eve");
    game.reloadAndLoginPlayerEx("eve");
    String eve = game.inspectPlayer("eve");
    SavesB173Cases.require(eve.contains("dim=1 ") && eve.contains("gt=1"), "eve reload: " + eve);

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
    game.drainIo();
  }

  static void mcRegionUpgradeFlat(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    Saves125EdgeSeed.writeFlatMcRegionWorld(new File(runDir, "world"), SavesRandom.WORLD_SEED);
    game.convertMcRegionEdge(runDir);
    game.create(runDir, SavesRandom.WORLD_SEED);
    game.preloadChunk(SavesGame.OVERWORLD, 0, 0);
    game.preloadChunk(SavesGame.OVERWORLD, 1, 0);
    game.preloadChunk(SavesGame.OVERWORLD, 2, 0);
    SavesB173Cases.require(game.blockIdAt(SavesGame.OVERWORLD, 2, 65, 2) == 57,
        "flat LastUpdate TAG_Int upgraded chunk (0,0) marker lost");
    SavesB173Cases.require(game.blockIdAt(SavesGame.OVERWORLD, 2 * 16 + 2, 65, 2) == 41,
        "pre-existing Anvil chunk (2,0) marker lost");
    game.setBlock(SavesGame.OVERWORLD, 3, 66, 3, 22, 0);
    game.drainLighting(SavesGame.OVERWORLD);
    game.runSaveAll();
    game.drainIo();
  }
}
