import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * Generates deterministic corrupt/edge McRegion fixtures and edge MapData fixtures for Beta 1.7.3
 * recovery, compression, sector-reuse, and clamping verification.
 */
final class SavesCorruptRegionSeed {
  private static final int SECTOR = 4096;

  private SavesCorruptRegionSeed() {
  }

  static void writeCorruptWorld(File worldDir, long seed) throws IOException {
    File regionDir = new File(worldDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    SavesAlphaSeed.writeB173LevelDat(new File(worldDir, "level.dat"), seed, 19132, 500L, false);
    writeCraftedRegion00(new File(regionDir, "r.0.0.mcr"));
    // Truncated <4096B region file: RegionFile.<init> pads it to a clean 8192B empty header.
    byte[] shortHeader = new byte[512];
    Arrays.fill(shortHeader, (byte) 0x5A);
    Files.write(new File(regionDir, "r.1.0.mcr").toPath(), shortHeader);
  }

  private static void writeCraftedRegion00(File file) throws IOException {
    int[] locations = new int[1024];
    int[] timestamps = new int[1024];
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    int nextSector = 2;

    // (0,0): corrupt sector header past EOF (sector=99, count=0 -> invalid sector on read, clean
    //        reallocation on write with 0 sectorFree frees).
    locations[0] = 99 << 8;
    timestamps[0] = 1;

    // (1,0): bad stream length > 4096 * sectorCount (length=5000 in 1 sector).
    nextSector = appendRawSlot(locations, timestamps, body, nextSector, 1, 0, 1, 5000, 2,
        new byte[] {1, 2, 3, 4});

    // (2,0): unknown compression type 99.
    nextSector = appendRawSlot(locations, timestamps, body, nextSector, 2, 0, 1, 5, 99,
        new byte[] {1, 2, 3, 4});

    // (3,0): truncated/corrupt zlib payload (comp=2).
    nextSector = appendRawSlot(locations, timestamps, body, nextSector, 3, 0, 1, 5, 2,
        new byte[] {0x78, (byte) 0x9C, 0x01, 0x02});

    // (4,0): corrupt GZIP payload (comp=1 -> IOException caught inside RegionFile).
    nextSector = appendRawSlot(locations, timestamps, body, nextSector, 4, 0, 1, 5, 1,
        new byte[] {0x00, 0x01, 0x02, 0x03});

    // (5,0): valid GZIP-compressed chunk (comp=1) with marker Gold Block (41) at (82,65,2).
    byte[] gzipPayload = SavesMcRegionSeed.gzip(
        SavesAlphaSeed.buildB173ChunkNbt(5, 0, 1, 41, false, false));
    nextSector = appendPayload(locations, timestamps, body, nextSector, 5, 0, 1, gzipPayload, 1);

    // (6,0): valid zlib NBT missing "Level" compound.
    byte[] noLevel = SavesMcRegionSeed.zlib(buildCompoundWithoutLevel());
    nextSector = appendPayload(locations, timestamps, body, nextSector, 6, 0, 2, noLevel, 1);

    // (7,0): valid zlib NBT with "Level" missing "Blocks".
    byte[] noBlocks = SavesMcRegionSeed.zlib(buildLevelWithoutBlocks(7, 0));
    nextSector = appendPayload(locations, timestamps, body, nextSector, 7, 0, 2, noBlocks, 1);

    // (8,0): valid zlib chunk omitting Entities/TileEntities, marker Diamond Block (57).
    byte[] omitLists = SavesMcRegionSeed.zlib(
        SavesAlphaSeed.buildB173ChunkNbt(8, 0, 1, 57, false, true));
    nextSector = appendPayload(locations, timestamps, body, nextSector, 8, 0, 2, omitLists, 1);

    // (9,0): valid zlib chunk allocated across 2 sectors (shrinks to 1 sector -> sector reuse!).
    byte[] twoSectorChunk = SavesMcRegionSeed.zlib(
        SavesAlphaSeed.buildB173ChunkNbt(9, 0, 1, 1, false, false));
    nextSector = appendPayload(locations, timestamps, body, nextSector, 9, 0, 2, twoSectorChunk, 2);

    // (10,0): valid 1-sector chunk right after (9,0) to isolate the 1-sector free hole.
    byte[] blockerChunk = SavesMcRegionSeed.zlib(
        SavesAlphaSeed.buildB173ChunkNbt(10, 0, 1, 1, false, false));
    nextSector = appendPayload(locations, timestamps, body, nextSector, 10, 0, 2, blockerChunk, 1);

    // (12,0): valid zlib stream whose root tag is TAG_Int instead of TAG_Compound.
    byte[] badRoot = SavesMcRegionSeed.zlib(buildNonCompoundRoot());
    appendPayload(locations, timestamps, body, nextSector, 12, 0, 2, badRoot, 1);

    try (DataOutputStream out = new DataOutputStream(new FileOutputStream(file))) {
      for (int loc : locations) {
        out.writeInt(loc);
      }
      for (int ts : timestamps) {
        out.writeInt(ts);
      }
      out.write(body.toByteArray());
    }
  }

  static void writeEdgeRegionWorld(File worldDir, long seed) throws IOException {
    File regionDir = new File(worldDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    SavesAlphaSeed.writeB173LevelDat(new File(worldDir, "level.dat"), seed, 19132, 600L, false);
    int[] locations = new int[1024];
    int[] timestamps = new int[1024];
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    int nextSector = 2;

    // (1,0): 1-sector chunk (later grows past 4 KB -> 2+ sectors).
    byte[] c1 = SavesMcRegionSeed.zlib(SavesAlphaSeed.buildB173ChunkNbt(1, 0, 1, 1, false, false));
    nextSector = appendPayload(locations, timestamps, body, nextSector, 1, 0, 2, c1, 1);

    // (2,0): 3-sector chunk (later shrinks to 1 sector -> opens a 3-sector free hole).
    byte[] c2 = SavesMcRegionSeed.zlib(SavesAlphaSeed.buildB173ChunkNbt(2, 0, 1, 1, false, false));
    nextSector = appendPayload(locations, timestamps, body, nextSector, 2, 0, 2, c2, 3);

    // (3,0): 1-sector blocker separating the freed slots.
    byte[] c3 = SavesMcRegionSeed.zlib(SavesAlphaSeed.buildB173ChunkNbt(3, 0, 1, 1, false, false));
    nextSector = appendPayload(locations, timestamps, body, nextSector, 3, 0, 2, c3, 1);

    // (4,0): normal 1-sector chunk at (4,0).
    byte[] c4 = SavesMcRegionSeed.zlib(SavesAlphaSeed.buildB173ChunkNbt(4, 0, 1, 41, false, false));
    nextSector = appendPayload(locations, timestamps, body, nextSector, 4, 0, 2, c4, 1);

    // (6,0): clean pre-overflow 1-sector chunk with Gold marker (41) and solid stone y=1..64.
    byte[] c6 = SavesMcRegionSeed.zlib(SavesAlphaSeed.buildB173ChunkNbt(6, 0, 1, 41, false, false));
    appendPayload(locations, timestamps, body, nextSector, 6, 0, 2, c6, 1);

    File reg = new File(regionDir, "r.0.0.mcr");
    try (DataOutputStream out = new DataOutputStream(new FileOutputStream(reg))) {
      for (int loc : locations) {
        out.writeInt(loc);
      }
      for (int ts : timestamps) {
        out.writeInt(ts);
      }
      out.write(body.toByteArray());
    }
  }

  static void writeSingleChunkMcr(File file, int cx, int cz, byte[] rawNbt) throws IOException {
    int[] locations = new int[1024];
    int[] timestamps = new int[1024];
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    appendPayload(locations, timestamps, body, 2, cx, cz, 2, SavesMcRegionSeed.zlib(rawNbt), 1);
    try (DataOutputStream out = new DataOutputStream(new FileOutputStream(file))) {
      for (int loc : locations) {
        out.writeInt(loc);
      }
      for (int ts : timestamps) {
        out.writeInt(ts);
      }
      out.write(body.toByteArray());
    }
  }

  private static int appendPayload(int[] locations, int[] timestamps, ByteArrayOutputStream body,
      int nextSector, int cx, int cz, int compType, byte[] payload, int minSectors)
      throws IOException {
    int totalLen = 5 + payload.length;
    int sectors = Math.max(minSectors, (totalLen + SECTOR - 1) / SECTOR);
    return appendRawSlot(locations, timestamps, body, nextSector, cx, cz, sectors,
        payload.length + 1, compType, payload);
  }

  private static int appendRawSlot(int[] locations, int[] timestamps, ByteArrayOutputStream body,
      int nextSector, int cx, int cz, int sectors, int declaredLen, int compType, byte[] payload)
      throws IOException {
    int idx = (cx & 31) + ((cz & 31) << 5);
    locations[idx] = (nextSector << 8) | (sectors & 0xFF);
    timestamps[idx] = 1;
    DataOutputStream out = new DataOutputStream(body);
    out.writeInt(declaredLen);
    out.writeByte(compType);
    out.write(payload);
    int pad = sectors * SECTOR - (5 + payload.length);
    if (pad > 0) {
      out.write(new byte[pad]);
    }
    out.flush();
    return nextSector + sectors;
  }

  private static byte[] buildCompoundWithoutLevel() throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    SavesMcRegionSeed.writeInt(out, "Bogus", 7);
    out.writeByte(0);
    out.flush();
    return raw.toByteArray();
  }

  private static byte[] buildLevelWithoutBlocks(int cx, int cz) throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "Level");
    SavesMcRegionSeed.writeInt(out, "xPos", cx);
    SavesMcRegionSeed.writeInt(out, "zPos", cz);
    out.writeByte(0);
    out.writeByte(0);
    out.flush();
    return raw.toByteArray();
  }

  private static byte[] buildNonCompoundRoot() throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(3);
    SavesMcRegionSeed.writeUtf(out, "");
    out.writeInt(42);
    out.flush();
    return raw.toByteArray();
  }

  static void writeEdgeMapFile(File file, byte dim, int xCenter, int zCenter, byte scale,
      short width, short height) throws IOException {
    byte[] colors = new byte[width * height];
    for (int i = 0; i < colors.length; i++) {
      colors[i] = (byte) ((i * 7 + 13) & 0x3F);
    }
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "data");
    SavesMcRegionSeed.writeByte(out, "dimension", dim);
    SavesMcRegionSeed.writeInt(out, "xCenter", xCenter);
    SavesMcRegionSeed.writeInt(out, "zCenter", zCenter);
    SavesMcRegionSeed.writeByte(out, "scale", scale);
    SavesMcRegionSeed.writeShort(out, "width", width);
    SavesMcRegionSeed.writeShort(out, "height", height);
    SavesMcRegionSeed.writeByteArray(out, "colors", colors);
    out.writeByte(0);
    out.writeByte(0);
    out.flush();
    SavesMcRegionSeed.mkdirs(file.getParentFile());
    try (FileOutputStream fos = new FileOutputStream(file)) {
      fos.write(SavesMcRegionSeed.gzip(raw.toByteArray()));
    }
  }
}
