import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared edge-case scenarios for atomic level.dat_new swap observation, non-empty-dir save
 * fallback paths, region sector growth/reuse/1 MB limit, and map packet exhaustion.
 */
final class SavesEdgeCases {
  private static final int[] VARIED_BLOCKS = {
      1, 3, 4, 5, 14, 15, 16, 17, 20, 21, 22, 24, 35, 41, 42, 45, 48, 49, 56, 57, 82, 87, 88, 89
  };

  private SavesEdgeCases() {
  }

  static void levelDatAtomicSwap(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    game.create(runDir, SavesRandom.WORLD_SEED);
    int[] spawn = game.spawnPoint(SavesGame.OVERWORLD);
    SavesFixtures.preloadAroundSpawn(game, SavesGame.OVERWORLD, 16);
    final File worldDir = new File(runDir, "world");
    int[][] inv = {{0, 358, 1, 0}, {1, 278, 1, 10}};
    game.createAndLoginPlayer("swapper", spawn[0] + 0.5, 81.0, spawn[2] + 0.5, 0F, 0F,
        0.0, 0.0, 0.0, 20, 0F, new int[] {spawn[0], 81, spawn[2]}, inv, new int[0][]);
    game.setWorldTime(SavesGame.OVERWORLD, 777L);
    game.runSaveAll();
    game.drainIo();

    final File levelDat = new File(worldDir, "level.dat");
    final File levelOld = new File(worldDir, "level.dat_old");
    final File levelNew = new File(worldDir, "level.dat_new");
    final String prevSummary = SavesRegionScan.summarizeLevelDat(levelDat);
    final List<String> guard = new ArrayList<String>();
    final String[] midNewSummary = new String[1];

    SavesRenameProbe.arm(new SavesRenameProbe.Observer() {
      @Override
      public void onRename(File src, File dst, boolean ok) {
        if (!worldDir.equals(src.getParentFile())) {
          return;
        }
        try {
          if ("level.dat".equals(src.getName()) && "level.dat_old".equals(dst.getName())) {
            boolean midAbsent = !levelDat.exists();
            boolean midOldOk = levelOld.isFile()
                && SavesRegionScan.summarizeLevelDat(levelOld).equals(prevSummary);
            boolean midNewExists = levelNew.isFile();
            midNewSummary[0] = midNewExists ? SavesRegionScan.summarizeLevelDat(levelNew) : "none";
            guard.add("r1_ok=" + ok + ":mid_dat_absent=" + midAbsent
                + ":mid_old_match=" + midOldOk + ":mid_new=" + midNewSummary[0]);
          } else if ("level.dat_new".equals(src.getName()) && "level.dat".equals(dst.getName())) {
            boolean postNewGone = !levelNew.exists();
            String postDat = levelDat.isFile()
                ? SavesRegionScan.summarizeLevelDat(levelDat) : "none";
            guard.add("r2_ok=" + ok + ":post_new_gone=" + postNewGone
                + ":post_match=" + postDat.equals(midNewSummary[0]));
          }
        } catch (IOException error) {
          throw new IllegalStateException("atomic-swap probe failed", error);
        }
      }
    });
    try {
      game.setWorldTime(SavesGame.OVERWORLD, 888L);
      game.runSaveAll();
      game.drainIo();

      game.setWorldTime(SavesGame.OVERWORLD, 999L);
      game.saveWorldInfoDirect(SavesGame.OVERWORLD);
    } finally {
      SavesRenameProbe.arm(null);
    }

    int mapId = game.allocateMapId(SavesGame.OVERWORLD);
    byte[] colors = new byte[16384];
    for (int i = 0; i < colors.length; i++) {
      colors[i] = (byte) ((i * 19 + 5) & 0x3F);
    }
    game.createAndUseMap(SavesGame.OVERWORLD, mapId, 0, 0, (byte) 0, (byte) 2, colors, null);
    game.useMapAndUpdate(SavesGame.OVERWORLD, mapId, "swapper", 2, 16, false);

    File failDir = new File(runDir, "_swap_fail");
    try {
      String failRes = game.probeSaveEdgeFailures(failDir);
      guard.add("edge_failures=" + failRes);
    } finally {
      deleteTree(failDir);
    }

    SavesB173Cases.require(guard.size() >= 5, "missing atomic swap stages: " + guard);
    game.runSaveAll();
    game.drainIo();
    SavesB173Cases.writeGuard(runDir, guard);
  }

  static void regionEdgeLimits(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    File worldDir = new File(runDir, "world");
    String ext = game.is125() ? ".mca" : ".mcr";
    if (game.is125()) {
      Saves125EdgeSeed.writeEdgeRegionWorld(worldDir, SavesRandom.WORLD_SEED);
    } else {
      SavesCorruptRegionSeed.writeEdgeRegionWorld(worldDir, SavesRandom.WORLD_SEED);
    }
    game.create(runDir, SavesRandom.WORLD_SEED);

    for (int cx = 1; cx <= 6; cx++) {
      game.preloadChunk(SavesGame.OVERWORLD, cx, 0);
    }
    game.setBlock(SavesGame.OVERWORLD, 6 * 16 + 2, 65, 2, 41, 0);
    game.drainLighting(SavesGame.OVERWORLD);
    game.runSaveAll();
    game.drainIo();

    File regFile = new File(new File(worldDir, "region"), "r.0.0" + ext);
    int preOverflowHdr = SavesRegionScan.regionHeaderEntry(regFile, 6, 0);
    SavesB173Cases.require(preOverflowHdr != 0, "pre-overflow chunk (6,0) missing in " + ext);

    // Grow existing 1-sector chunk (1,0) -> >=2 sectors (frees sector 2, fails scan at 3, grows).
    fillVariedBlocks(game, 1, 0, 20, 56);
    game.markChunkModified(SavesGame.OVERWORLD, 1, 0);
    // Shrink 3-sector chunk (2,0) -> 1 sector (reuses sector 2, frees a 3-sector hole at 3..5).
    game.markChunkModified(SavesGame.OVERWORLD, 2, 0);
    // Keep blocker (3,0), rewrite wrong-loc relocated (4,0), and make (5,0) 2-sector reuse hit.
    game.markChunkModified(SavesGame.OVERWORLD, 4, 0);
    fillVariedBlocks(game, 5, 0, 20, 56);
    game.markChunkModified(SavesGame.OVERWORLD, 5, 0);
    game.drainLighting(SavesGame.OVERWORLD);
    game.runSaveAll();
    game.drainIo();

    // Populate (6,0) with incompressible TileEntitySigns so zlib payload > 1,044,475 B (var8 >= 256).
    fillIncompressibleSigns(game, 6, 0, 10, 53);
    game.markChunkModified(SavesGame.OVERWORLD, 6, 0);
    game.drainLighting(SavesGame.OVERWORLD);
    game.runSaveAll();
    game.drainIo();

    int postOverflowHdr = SavesRegionScan.regionHeaderEntry(regFile, 6, 0);
    SavesB173Cases.require(postOverflowHdr == preOverflowHdr,
        "1 MB guard did not preserve chunk (6,0) header: "
            + Integer.toHexString(preOverflowHdr) + " vs " + Integer.toHexString(postOverflowHdr));
    SavesB173Cases.require((regFile.length() & 4095L) == 0L,
        "region file remained unaligned: " + regFile.length());
    SavesB173Cases.require(game.blockIdAt(SavesGame.OVERWORLD, 6 * 16 + 2, 65, 2) == 41,
        "pre-overflow Gold marker lost on disk check");

    List<String> guard = new ArrayList<String>();
    guard.add("grow_1_to_multi_and_reuse=true");
    guard.add("limit_1mb_255_sector_preserved=true");
    SavesB173Cases.writeGuard(runDir, guard);
  }

  static void setupWrongLocMcr(File wrongDir) throws IOException {
    File regionDir = new File(wrongDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    SavesCorruptRegionSeed.writeSingleChunkMcr(new File(regionDir, "r.0.0.mcr"),
        0, 0, SavesAlphaSeed.buildB173ChunkNbt(99, 99, 1, 41, false, false));
  }

  static File setupUnalignedRegionFile(File tmpDir) throws IOException {
    SavesMcRegionSeed.mkdirs(tmpDir);
    File file = new File(tmpDir, "unaligned.mcr");
    byte[] raw = new byte[8195];
    raw[0] = 0x12;
    raw[1] = 0x34;
    raw[2] = 0x56;
    raw[3] = 0x78;
    Files.write(file.toPath(), raw);
    return file;
  }

  static void setupSwapFailureFixture(File tmpDir) throws IOException {
    File failWorld = new File(tmpDir, "fail");
    SavesMcRegionSeed.mkdirs(new File(new File(failWorld, "level.dat_old"), "keep"));
    SavesMcRegionSeed.mkdirs(new File(new File(failWorld, "level.dat"), "keep"));
    SavesMcRegionSeed.mkdirs(new File(new File(failWorld, "players"), "_tmp_.dat"));
    SavesMcRegionSeed.mkdirs(new File(new File(new File(failWorld, "players"), "_tmp_.dat"), "k"));
    SavesMcRegionSeed.mkdirs(new File(new File(tmpDir, "lockfail"), "session.lock"));
    Files.write(new File(new File(new File(tmpDir, "lockfail"), "session.lock"), "k").toPath(),
        new byte[] {1});
  }

  static void setupMapStorageFixtures(File badDir, File mixedDir) throws IOException {
    File badData = new File(badDir, "data");
    SavesMcRegionSeed.mkdirs(badData);
    Files.write(new File(badData, "idcounts.dat").toPath(), new byte[] {0x01, 0x02, 0x03});

    File mixData = new File(mixedDir, "data");
    SavesMcRegionSeed.mkdirs(mixData);
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    SavesMcRegionSeed.writeShort(out, "map", 3);
    SavesMcRegionSeed.writeString(out, "extra", "ignored");
    out.writeByte(0);
    out.flush();
    Files.write(new File(mixData, "idcounts.dat").toPath(), raw.toByteArray());
  }

  static void setupAlphaReconvertFixture(File rootDir, long seed) throws IOException {
    File world = new File(rootDir, "conv");
    SavesMcRegionSeed.mkdirs(new File(world, "region"));
    SavesAlphaSeed.writeB173LevelDat(new File(world, "level.dat"), seed, 0, 100L, false);
    // Valid Alpha chunk (0,0) AND corrupt Alpha chunk (1,0), plus already-present r.0.0.mcr (0,0).
    File dir00 = new File(new File(world, "0"), "0");
    SavesMcRegionSeed.mkdirs(dir00);
    byte[] c00 = SavesMcRegionSeed.gzip(
        SavesAlphaSeed.buildB173ChunkNbt(0, 0, 1, 1, false, false));
    Files.write(new File(dir00, "c.0.0.dat").toPath(), c00);
    File dir10 = new File(new File(world, "1"), "0");
    SavesMcRegionSeed.mkdirs(dir10);
    Files.write(new File(dir10, "c.1.0.dat").toPath(), new byte[] {0x1F, (byte) 0x8B, 0x08, 0x00});
    SavesCorruptRegionSeed.writeSingleChunkMcr(new File(new File(world, "region"), "r.0.0.mcr"),
        0, 0, SavesAlphaSeed.buildB173ChunkNbt(0, 0, 1, 1, false, false));
  }

  static void deleteTree(File root) {
    File[] children = root.listFiles();
    if (children != null) {
      for (File child : children) {
        deleteTree(child);
      }
    }
    root.delete();
  }

  private static void fillVariedBlocks(SavesGame game, int cx, int cz, int yMin, int yMax) {
    int state = 0x1732011 ^ (cx * 31 + cz);
    for (int y = yMin; y < yMax; y++) {
      for (int lx = 0; lx < 16; lx++) {
        for (int lz = 0; lz < 16; lz++) {
          state = state * 1664525 + 1013904223;
          int bid = VARIED_BLOCKS[(state >>> 16) % VARIED_BLOCKS.length];
          int meta = (state >>> 8) & 15;
          game.setBlock(SavesGame.OVERWORLD, cx * 16 + lx, y, lz + cz * 16, bid, meta);
        }
      }
    }
  }

  private static void fillIncompressibleSigns(SavesGame game, int cx, int cz, int yStart,
      int layers) {
    int baseX = cx * 16;
    int baseZ = cz * 16;
    int roofY = yStart + layers;
    for (int lx = 0; lx < 16; lx++) {
      for (int lz = 0; lz < 16; lz++) {
        game.setBlock(SavesGame.OVERWORLD, baseX + lx, yStart - 1, baseZ + lz, 1, 0);
        game.setBlock(SavesGame.OVERWORLD, baseX + lx, roofY + 1, baseZ + lz, 1, 0);
      }
    }
    int state = 0x6A09E667;
    char[] chars = new char[15];
    for (int y = yStart; y < roofY; y++) {
      for (int lx = 0; lx < 16; lx++) {
        for (int lz = 0; lz < 16; lz++) {
          int wx = baseX + lx;
          int wz = baseZ + lz;
          game.setBlock(SavesGame.OVERWORLD, wx, y, wz, 63, 0);
          String[] lines = new String[4];
          for (int line = 0; line < 4; line++) {
            for (int c = 0; c < 15; c++) {
              state = state * 1664525 + 1013904223;
              chars[c] = (char) (0x4E00 + ((state >>> 16) & 0x7FF));
            }
            lines[line] = new String(chars);
          }
          game.configureSign(SavesGame.OVERWORLD, wx, y, wz, lines);
        }
      }
    }
  }
}
