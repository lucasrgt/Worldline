import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Beta 1.7.3 gap-closing cases for recovery and format-guard surfaces: level.dat_old fallback
 * (missing & corrupt), corrupt/truncated region chunk recovery, session.lock contention guards,
 * and Alpha-to-McRegion conversion.
 */
final class SavesB173Cases {
  private static final int[] VARIED_BLOCKS = {
      1, 3, 4, 5, 14, 15, 16, 17, 20, 21, 22, 24, 35, 41, 42, 45, 48, 49, 56, 57, 82, 87, 88, 89
  };

  private SavesB173Cases() {
  }

  static void levelDatOldMissing(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    File worldDir = new File(runDir, "world");
    File levelDat = new File(worldDir, "level.dat");
    if (!levelDat.delete()) {
      throw new IllegalStateException("failed to delete level.dat for fallback test");
    }
    long probeTime = game.probeSaveFormatWorldTime(runDir, "world");
    long missingTime = game.probeSaveFormatWorldTime(runDir, "nonexistent");
    require(probeTime == 159L, "SaveFormatOld missing fallback expected Time=159, got " + probeTime);
    require(missingTime == -1L, "SaveFormatOld nonexistent world expected null");
    game.create(runDir, SavesRandom.WORLD_SEED);
    long loadedTime = game.worldTime(SavesGame.OVERWORLD);
    require(loadedTime == 159L, "PlayerNBTManager fallback expected Time=159, got " + loadedTime);
    SavesFixtures.preloadAroundSpawn(game, SavesGame.OVERWORLD, 16);
    game.runSaveAll();
    game.drainIo();
  }

  static void levelDatOldCorrupt(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    File worldDir = new File(runDir, "world");
    byte[] badGzip = {0x1F, (byte) 0x8B, 0x08, 0x00};
    Files.write(new File(worldDir, "level.dat").toPath(), badGzip);

    // Exercise SaveFormatOld.getWorldInfo for an empty dir and a double-corrupt dir.
    File emptyDir = new File(runDir, "_empty_probe");
    SavesMcRegionSeed.mkdirs(emptyDir);
    require(game.probeSaveFormatWorldTime(runDir, "_empty_probe") == -1L, "empty probe != null");
    emptyDir.delete();

    File scratch = new File(runDir, "_corrupt_probe");
    SavesMcRegionSeed.mkdirs(scratch);
    Files.write(new File(scratch, "level.dat").toPath(), badGzip);
    Files.write(new File(scratch, "level.dat_old").toPath(), badGzip);
    long bothCorrupt = game.probeSaveFormatWorldTime(runDir, "_corrupt_probe");
    require(bothCorrupt == -1L, "double-corrupt SaveFormatOld probe must return null");
    new File(scratch, "level.dat").delete();
    new File(scratch, "level.dat_old").delete();
    scratch.delete();

    long probeTime = game.probeSaveFormatWorldTime(runDir, "world");
    require(probeTime == 18001L, "SaveFormatOld corrupt fallback expected 18001, got " + probeTime);
    game.create(runDir, SavesRandom.WORLD_SEED);
    require(game.worldTime(SavesGame.OVERWORLD) == 18001L, "corrupt fallback lost worldTime");
    int[] spawn = game.spawnPoint(SavesGame.OVERWORLD);
    boolean okSpawn = game.is125()
        ? (spawn[0] == 0 && spawn[2] == 0)
        : (spawn[0] == 60 && spawn[2] == 66);
    require(okSpawn, "corrupt fallback lost Overworld spawn point: " + spawn[0] + "," + spawn[2]);
    game.reloadAndLoginPlayer("tester");
    game.runSaveAll();
    game.drainIo();
  }

  static void corruptRegionRecovery(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    SavesCorruptRegionSeed.writeCorruptWorld(new File(runDir, "world"), SavesRandom.WORLD_SEED);
    game.create(runDir, SavesRandom.WORLD_SEED);

    for (int cx = 0; cx <= 12; cx++) {
      game.preloadChunk(SavesGame.OVERWORLD, cx, 0);
    }
    game.preloadChunk(SavesGame.OVERWORLD, 32, 0);

    boolean gzipGold = game.blockIdAt(SavesGame.OVERWORLD, 5 * 16 + 2, 65, 2) == 41;
    boolean omitDiamond = game.blockIdAt(SavesGame.OVERWORLD, 8 * 16 + 2, 65, 2) == 57;
    require(gzipGold, "valid GZIP region chunk (5,0) marker block lost");
    require(omitDiamond, "omitted-lists region chunk (8,0) marker block lost");

    // Fill chunk (11,0) with varied blocks/meta so it compresses to >=2 sectors on save,
    // exercising free-sector scan reset + grow after (9,0) shrinks 2->1 sectors (reuse).
    int state = 0x1732011;
    for (int y = 20; y < 55; y++) {
      for (int lx = 0; lx < 16; lx++) {
        for (int lz = 0; lz < 16; lz++) {
          state = state * 1664525 + 1013904223;
          int bid = VARIED_BLOCKS[(state >>> 16) % VARIED_BLOCKS.length];
          int meta = (state >>> 8) & 15;
          game.setBlock(SavesGame.OVERWORLD, 11 * 16 + lx, y, lz, bid, meta);
        }
      }
    }
    for (int cx = 0; cx <= 12; cx++) {
      game.markChunkModified(SavesGame.OVERWORLD, cx, 0);
    }
    game.markChunkModified(SavesGame.OVERWORLD, 32, 0);
    game.drainLighting(SavesGame.OVERWORLD);
    game.runSaveAll();

    List<String> guard = new ArrayList<String>();
    guard.add("corrupt_sector_0_0_recovered=true");
    guard.add("bad_length_1_0_recovered=true");
    guard.add("unknown_comp_2_0_recovered=true");
    guard.add("corrupt_zlib_3_0_recovered=true");
    guard.add("corrupt_gzip_4_0_recovered=true");
    guard.add("valid_gzip_5_0_gold_preserved=" + gzipGold);
    guard.add("missing_level_6_0_recovered=true");
    guard.add("missing_blocks_7_0_recovered=true");
    guard.add("omit_lists_8_0_diamond_preserved=" + omitDiamond);
    guard.add("bad_root_12_0_recovered=true");
    guard.add("truncated_region_32_0_reinitialized=true");
    writeGuard(runDir, guard);
  }

  static void sessionLockContention(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    game.create(runDir, SavesRandom.WORLD_SEED);
    int farCx = game.is125() ? ((game.spawnPoint(SavesGame.OVERWORLD)[0] >> 4) + 16) : 16;
    int farCz = game.is125() ? ((game.spawnPoint(SavesGame.OVERWORLD)[2] >> 4) + 16) : 16;
    game.preloadChunk(SavesGame.OVERWORLD, 0, 0);
    game.preloadChunk(SavesGame.OVERWORLD, farCx, farCz);
    game.setBlock(SavesGame.OVERWORLD, 2, 81, 2, 1, 0);
    game.drainLighting(SavesGame.OVERWORLD);
    game.runSaveAll();
    game.drainIo();

    game.setBlock(SavesGame.OVERWORLD, 2, 81, 2, 41, 0);
    game.setBlock(SavesGame.OVERWORLD, farCx * 16 + 2, 81, farCz * 16 + 2, 41, 0);
    File lockFile = new File(new File(runDir, "world"), "session.lock");
    long oldTs = ByteBuffer.wrap(Files.readAllBytes(lockFile.toPath())).getLong();
    byte[] competingBytes = ByteBuffer.allocate(8).putLong(oldTs + 60000L).array();
    Files.write(lockFile.toPath(), competingBytes);

    String saveAllRes = game.checkSessionLockGuard(true, false, 0, 0, 0);
    String unloadRes = game.checkSessionLockGuard(false, true, 0, farCx, farCz);
    String stopRes = game.checkSessionLockGuard(true, true, 0, 0, 0);
    Files.write(lockFile.toPath(), new byte[] {1, 2, 3, 4});
    String truncRes = game.checkSessionLockGuard(false, false, 0, 0, 0);
    Files.write(lockFile.toPath(), competingBytes);

    String contentionMsg =
        "MinecraftException:The save is being accessed from another location, aborting";
    require(saveAllRes.equals("DoTickLogged:" + contentionMsg),
        "unexpected save-all lock result: " + saveAllRes);
    require(unloadRes.equals(contentionMsg), "unexpected unload lock result: " + unloadRes);
    require(stopRes.equals(contentionMsg), "unexpected stop lock result: " + stopRes);
    require(truncRes.equals("MinecraftException:Failed to check session lock, aborting"),
        "unexpected truncated lock result: " + truncRes);

    List<String> guard = new ArrayList<String>();
    guard.add("contention_save_all=" + saveAllRes);
    guard.add("contention_chunk_unload=" + unloadRes);
    guard.add("contention_stop=" + stopRes);
    guard.add("truncated_lock=" + truncRes);
    writeGuard(runDir, guard);
  }

  static void alphaToMcRegionConvert(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    File worldDir = new File(runDir, "world");
    SavesAlphaSeed.writeAlphaWorld(worldDir, SavesRandom.WORLD_SEED);
    game.convertAlphaToMcRegion(runDir);
    require(!new File(worldDir, "0").exists() && !new File(worldDir, "1r").exists(),
        "old Overworld Alpha chunk folders were not removed");
    require(!new File(new File(worldDir, "DIM-1"), "0").exists(),
        "old Nether Alpha chunk folders were not removed");
    game.create(runDir, SavesRandom.WORLD_SEED);
    int[][] owCoords = {{0, 0}, {-1, 0}, {0, -1}, {-1, -1}};
    for (int[] c : owCoords) {
      game.preloadChunk(SavesGame.OVERWORLD, c[0], c[1]);
    }
    game.preloadChunk(SavesGame.NETHER, 0, 0);
    game.preloadChunk(SavesGame.NETHER, -1, -1);
    require(game.blockIdAt(SavesGame.OVERWORLD, 2, 65, 2) == 41, "Alpha OW (0,0) marker lost");
    require(game.blockIdAt(SavesGame.OVERWORLD, -14, 65, 2) == 42, "Alpha OW (-1,0) marker lost");
    require(game.blockIdAt(SavesGame.NETHER, 2, 65, 2) == 89, "Alpha Nether (0,0) marker lost");
    require(game.inspectTileEntity(SavesGame.OVERWORLD, 4, 65, 4).contains("0:4x32@0"),
        "Alpha chest item lost after McRegion conversion");
    game.setBlock(SavesGame.OVERWORLD, 3, 66, 3, 41, 0);
    game.drainLighting(SavesGame.OVERWORLD);
    game.runSaveAll();
  }

  static void writeGuard(File runDir, List<String> lines) throws IOException {
    StringBuilder sb = new StringBuilder();
    for (String line : lines) {
      sb.append(line).append('\n');
    }
    Files.write(new File(runDir, "guard.txt").toPath(),
        sb.toString().getBytes(StandardCharsets.UTF_8));
  }

  static void require(boolean cond, String msg) {
    if (!cond) {
      throw new IllegalStateException(msg);
    }
  }
}
