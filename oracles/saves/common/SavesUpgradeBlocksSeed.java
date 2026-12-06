import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;

/**
 * Deterministic McRegion upgrade seed builders covering full 0..124 and raw 0..255 block IDs,
 * metadata 0..15, light nibbles 0..15, all 8 Y-sections vs sparse sections, 7-region progress
 * steps, and scratch edge fixtures for AnvilSaveConverter and NBT error handling.
 */
final class SavesUpgradeBlocksSeed {
  private static final int SECTOR = 4096;

  private SavesUpgradeBlocksSeed() {
  }

  static void writeSevenRegionMcRegionWorld(File worldDir, long seed) throws IOException {
    File overRegion = new File(worldDir, "region");
    File netherRegion = new File(new File(worldDir, "DIM-1"), "region");
    File endRegion = new File(new File(worldDir, "DIM1"), "region");
    SavesMcRegionSeed.mkdirs(overRegion);
    SavesMcRegionSeed.mkdirs(netherRegion);
    SavesMcRegionSeed.mkdirs(endRegion);
    Saves125EdgeSeed.write125LevelDat(new File(worldDir, "level.dat"), seed, 19132, 900L,
        "default_1_1", 0, true, false);
    // 5 Overworld + 1 Nether + 1 End = 7 .mcr files -> hits AnvilSaveConverter progress 0% (false)
    // on column 0 and >0% (true) on column 1.
    writeSingleMcr(new File(overRegion, "r.0.0.mcr"),
        new int[][] {{0, 0}, {1, 0}},
        new byte[][] {buildFullValidBlocksChunk(0, 0), buildSparseSectionChunk(1, 0, 1)});
    for (int rx = 1; rx <= 4; rx++) {
      int cx = rx * 32;
      writeSingleMcr(new File(overRegion, "r." + rx + ".0.mcr"),
          new int[][] {{cx, 0}},
          new byte[][] {buildSparseSectionChunk(cx, 0, rx == 1 ? 4 : 1)});
    }
    writeSingleMcr(new File(netherRegion, "r.0.0.mcr"),
        new int[][] {{0, 0}},
        new byte[][] {buildSparseSectionChunk(0, 0, 87)});
    writeSingleMcr(new File(endRegion, "r.0.0.mcr"),
        new int[][] {{0, 0}},
        new byte[][] {buildSparseSectionChunk(0, 0, 121)});
  }

  static void setupOnlyLevelDatOldMcr(File worldDir, long seed) throws IOException {
    File regionDir = new File(worldDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    Saves125EdgeSeed.write125LevelDat(new File(worldDir, "level.dat_old"), seed, 19132, 333L,
        "default", 1, true, false);
    writeSingleMcr(new File(regionDir, "r.0.0.mcr"),
        new int[][] {{0, 0}}, new byte[][] {buildSparseSectionChunk(0, 0, 1)});
  }

  static void setupBlockedLevelDatMcr(File worldDir, long seed) throws IOException {
    File regionDir = new File(worldDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    Saves125EdgeSeed.write125LevelDat(new File(worldDir, "level.dat"), seed, 19132, 444L,
        "default", 1, true, false);
    File blocker = new File(new File(worldDir, "level.dat_mcr"), "keep");
    SavesMcRegionSeed.mkdirs(blocker);
    writeSingleMcr(new File(regionDir, "r.0.0.mcr"),
        new int[][] {{0, 0}}, new byte[][] {buildSparseSectionChunk(0, 0, 1)});
  }

  static void setupNoRegionDirMcr(File worldDir, long seed) throws IOException {
    SavesMcRegionSeed.mkdirs(worldDir);
    Saves125EdgeSeed.write125LevelDat(new File(worldDir, "level.dat"), seed, 19132, 555L,
        "default", 1, true, false);
  }

  static void setupRaw256BlockIdsMcr(File worldDir, long seed) throws IOException {
    File regionDir = new File(worldDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    Saves125EdgeSeed.write125LevelDat(new File(worldDir, "level.dat"), seed, 19132, 666L,
        "default", 1, true, false);
    writeSingleMcr(new File(regionDir, "r.0.0.mcr"),
        new int[][] {{0, 0}}, new byte[][] {buildRaw256Chunk(0, 0)});
  }

  static byte[] buildRaw256Chunk(int cx, int cz) throws IOException {
    byte[] blocks = new byte[32768];
    byte[] data = new byte[16384];
    byte[] sky = new byte[16384];
    byte[] blockLight = new byte[16384];
    byte[] height = new byte[256];
    // Encode every block ID 0..255 across all 8 Y-sections (Y=0..127) and every metadata 0..15.
    for (int id = 0; id < 256; id++) {
      int x = id & 15;
      int z = (id >> 4) & 15;
      int y = (id & 127);
      int idx = (x << 11) | (z << 7) | y;
      blocks[idx] = (byte) id;
      SavesMcRegionSeed.setNibble(data, idx, id & 15);
      SavesMcRegionSeed.setNibble(sky, idx, 15 - (id & 15));
      SavesMcRegionSeed.setNibble(blockLight, idx, id & 15);
      height[z * 16 + x] = (byte) Math.max(height[z * 16 + x] & 0xFF, y + 1);
    }
    return encodeMcrChunk(cx, cz, blocks, data, sky, blockLight, height, false);
  }

  static byte[] buildFullValidBlocksChunk(int cx, int cz) throws IOException {
    byte[] blocks = new byte[32768];
    byte[] data = new byte[16384];
    byte[] sky = new byte[16384];
    byte[] blockLight = new byte[16384];
    byte[] height = new byte[256];
    for (int x = 0; x < 16; x++) {
      for (int z = 0; z < 16; z++) {
        blocks[(x << 11) | (z << 7)] = 7;
        height[z * 16 + x] = 127;
        for (int y = 1; y < 128; y++) {
          int idx = (x << 11) | (z << 7) | y;
          SavesMcRegionSeed.setNibble(sky, idx, (x + y) & 15);
          SavesMcRegionSeed.setNibble(blockLight, idx, (z + y) & 15);
        }
      }
    }
    // Place safe solid/non-falling vanilla block IDs across Y=0..127 (all 8 sections 0..7)
    // and every metadata 0..15 (wool, slabs, logs, stairs, etc.).
    int[] safePalette = {
        1, 2, 3, 4, 5, 7, 14, 15, 16, 17, 18, 19, 20, 21, 22, 24, 35, 41, 42, 43, 44, 45,
        47, 48, 49, 54, 56, 57, 61, 63, 73, 79, 80, 82, 84, 86, 87, 88, 89, 91, 98, 103, 112, 121
    };
    for (int y = 4; y < 128; y += 16) {
      for (int m = 0; m < 16; m++) {
        int id = safePalette[((y >> 4) * 16 + m) % safePalette.length];
        int x = m;
        int z = (y >> 4) & 15;
        int idx = (x << 11) | (z << 7) | y;
        blocks[idx] = (byte) id;
        SavesMcRegionSeed.setNibble(data, idx, m);
      }
    }
    blocks[(2 << 11) | (2 << 7) | 65] = 54;
    blocks[(3 << 11) | (2 << 7) | 65] = 61;
    blocks[(4 << 11) | (2 << 7) | 65] = 63;
    return encodeMcrChunk(cx, cz, blocks, data, sky, blockLight, height, true);
  }

  static byte[] buildSparseSectionChunk(int cx, int cz, int fillBlock) throws IOException {
    byte[] blocks = new byte[32768];
    byte[] data = new byte[16384];
    byte[] sky = new byte[16384];
    byte[] blockLight = new byte[16384];
    byte[] height = new byte[256];
    // Only section 0 (Y=0..3) is non-zero; sections 1..7 are completely empty (zero).
    for (int x = 0; x < 16; x++) {
      for (int z = 0; z < 16; z++) {
        blocks[(x << 11) | (z << 7)] = 7;
        blocks[(x << 11) | (z << 7) | 1] = (byte) fillBlock;
        height[z * 16 + x] = 2;
        for (int y = 2; y < 16; y++) {
          SavesMcRegionSeed.setNibble(sky, (x << 11) | (z << 7) | y, 15);
        }
      }
    }
    return encodeMcrChunk(cx, cz, blocks, data, sky, blockLight, height, false);
  }

  static void writeTruncatedRegionFixtures(File dir, String ext) throws IOException {
    SavesMcRegionSeed.mkdirs(dir);
    Files.write(new File(dir, "empty" + ext).toPath(), new byte[0]);
    Files.write(new File(dir, "short100" + ext).toPath(), new byte[100]);
    Files.write(new File(dir, "short5000" + ext).toPath(), new byte[5000]);
    byte[] tail = new byte[8192 + 512];
    tail[0] = 0;
    tail[1] = 0;
    tail[2] = 2;
    tail[3] = 1;
    Files.write(new File(dir, "badtail" + ext).toPath(), tail);
  }

  private static byte[] encodeMcrChunk(int cx, int cz, byte[] blocks, byte[] data, byte[] sky,
      byte[] blockLight, byte[] height, boolean withContents) throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "Level");
    SavesMcRegionSeed.writeInt(out, "xPos", cx);
    SavesMcRegionSeed.writeInt(out, "zPos", cz);
    SavesMcRegionSeed.writeLong(out, "LastUpdate", 888L);
    SavesMcRegionSeed.writeByteArray(out, "Blocks", blocks);
    SavesMcRegionSeed.writeByteArray(out, "Data", data);
    SavesMcRegionSeed.writeByteArray(out, "SkyLight", sky);
    SavesMcRegionSeed.writeByteArray(out, "BlockLight", blockLight);
    SavesMcRegionSeed.writeByteArray(out, "HeightMap", height);
    SavesMcRegionSeed.writeByte(out, "TerrainPopulated", 1);
    if (withContents) {
      writeOnePigEntity(out, cx * 16 + 8.5, 66.0, cz * 16 + 8.5);
      SavesMcRegionSeed.writeSampleTileEntities(out, cx * 16 + 2, 65, cz * 16 + 2);
      out.writeByte(9);
      SavesMcRegionSeed.writeUtf(out, "TileTicks");
      out.writeByte(10);
      out.writeInt(1);
      SavesMcRegionSeed.writeInt(out, "i", 93);
      SavesMcRegionSeed.writeInt(out, "t", 7);
      SavesMcRegionSeed.writeInt(out, "x", cx * 16 + 5);
      SavesMcRegionSeed.writeInt(out, "y", 65);
      SavesMcRegionSeed.writeInt(out, "z", cz * 16 + 5);
      out.writeByte(0);
    } else {
      SavesMcRegionSeed.writeEmptyList(out, "Entities", 10);
      SavesMcRegionSeed.writeEmptyList(out, "TileEntities", 10);
    }
    out.writeByte(0);
    out.writeByte(0);
    out.flush();
    return raw.toByteArray();
  }

  private static void writeOnePigEntity(DataOutputStream out, double x, double y, double z)
      throws IOException {
    out.writeByte(9);
    SavesMcRegionSeed.writeUtf(out, "Entities");
    out.writeByte(10);
    out.writeInt(1);
    SavesMcRegionSeed.writeString(out, "id", "Pig");
    writeDoubleList(out, "Pos", x, y, z);
    writeDoubleList(out, "Motion", 0.0, 0.0, 0.0);
    out.writeByte(9);
    SavesMcRegionSeed.writeUtf(out, "Rotation");
    out.writeByte(5);
    out.writeInt(2);
    out.writeFloat(0F);
    out.writeFloat(0F);
    SavesMcRegionSeed.writeShort(out, "Health", 10);
    SavesMcRegionSeed.writeByte(out, "Saddle", 1);
    out.writeByte(0);
  }

  private static void writeDoubleList(DataOutputStream out, String name, double a, double b,
      double c) throws IOException {
    out.writeByte(9);
    SavesMcRegionSeed.writeUtf(out, name);
    out.writeByte(6);
    out.writeInt(3);
    out.writeDouble(a);
    out.writeDouble(b);
    out.writeDouble(c);
  }

  static void writeSingleMcr(File file, int[][] coords, byte[][] nbts) throws IOException {
    int[] locs = new int[1024];
    int[] ts = new int[1024];
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    int nextSec = 2;
    for (int i = 0; i < coords.length; i++) {
      byte[] comp = SavesMcRegionSeed.zlib(nbts[i]);
      int totalLen = 5 + comp.length;
      int secs = (totalLen + SECTOR - 1) / SECTOR;
      int idx = (coords[i][0] & 31) + ((coords[i][1] & 31) << 5);
      locs[idx] = (nextSec << 8) | (secs & 0xFF);
      ts[idx] = 1;
      nextSec += secs;
      DataOutputStream e = new DataOutputStream(body);
      e.writeInt(comp.length + 1);
      e.writeByte(2);
      e.write(comp);
      int pad = secs * SECTOR - totalLen;
      if (pad > 0) {
        e.write(new byte[pad]);
      }
      e.flush();
    }
    try (DataOutputStream out = new DataOutputStream(new FileOutputStream(file))) {
      for (int loc : locs) {
        out.writeInt(loc);
      }
      for (int t : ts) {
        out.writeInt(t);
      }
      out.write(body.toByteArray());
    }
  }
}
