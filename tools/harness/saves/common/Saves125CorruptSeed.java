import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * Generates deterministic corrupt Anvil (*.mca) recovery fixtures for Minecraft 1.2.5.
 */
final class Saves125CorruptSeed {
  private static final int SECTOR = 4096;

  private Saves125CorruptSeed() {
  }

  static void writeCorruptWorld(File worldDir, long seed) throws IOException {
    File regionDir = new File(worldDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    Saves125EdgeSeed.write125LevelDat(new File(worldDir, "level.dat"), seed, 19133, 500L,
        "default", 1, true, false);
    writeCraftedAnvil00(new File(regionDir, "r.0.0.mca"));
    byte[] shortHeader = new byte[512];
    Arrays.fill(shortHeader, (byte) 0x5A);
    Files.write(new File(regionDir, "r.1.0.mca").toPath(), shortHeader);
  }

  private static void writeCraftedAnvil00(File file) throws IOException {
    int[] locs = new int[1024];
    int[] ts = new int[1024];
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    int sec = 2;
    locs[0] = 99 << 8;
    ts[0] = 1;
    sec = appendRaw(locs, ts, body, sec, 1, 0, 1, 5000, 2, new byte[] {1, 2, 3, 4});
    sec = appendRaw(locs, ts, body, sec, 2, 0, 1, 0, 2, new byte[] {1, 2, 3, 4});
    sec = appendRaw(locs, ts, body, sec, 3, 0, 1, 5, 99, new byte[] {1, 2, 3, 4});
    sec = appendRaw(locs, ts, body, sec, 4, 0, 1, 5, 2, new byte[] {0x78, (byte) 0x9C, 1, 2});
    sec = appendRaw(locs, ts, body, sec, 5, 0, 1, 5, 1, new byte[] {0, 1, 2, 3});
    byte[] gz = SavesMcRegionSeed.gzip(buildAnvilChunkNbt(6, 0, 1, 41, true, false, false));
    sec = appendSlot(locs, ts, body, sec, 6, 0, gz, 1, 1);
    sec = appendSlot(locs, ts, body, sec, 7, 0,
        SavesMcRegionSeed.zlib(buildNamedInt("Bogus", 7)), 2, 1);
    sec = appendSlot(locs, ts, body, sec, 8, 0,
        SavesMcRegionSeed.zlib(buildLevelOnlyCoords(8, 0)), 2, 1);
    sec = appendSlot(locs, ts, body, sec, 9, 0,
        zlibAnvil(9, 0, 1, 57, false, true, false), 2, 1);
    sec = appendSlot(locs, ts, body, sec, 10, 0,
        zlibAnvil(10, 0, 1, 22, false, false, true), 2, 1);
    sec = appendSlot(locs, ts, body, sec, 11, 0,
        zlibAnvil(11, 0, 1, 1, false, false, false), 2, 2);
    sec = appendSlot(locs, ts, body, sec, 12, 0,
        zlibAnvil(12, 0, 1, 1, false, false, false), 2, 1);
    appendSlot(locs, ts, body, sec, 13, 0, SavesMcRegionSeed.zlib(buildScalarRoot()), 2, 1);
    writeRegionRaw(file, locs, ts, body.toByteArray(), null);
  }

  static byte[] zlibAnvil(int cx, int cz, int fill, int marker, boolean withAdd,
      boolean omitOpt, boolean badEntries) throws IOException {
    return SavesMcRegionSeed.zlib(
        buildAnvilChunkNbt(cx, cz, fill, marker, withAdd, omitOpt, badEntries));
  }

  private static byte[] buildAnvilChunkNbt(int cx, int cz, int fill, int marker, boolean withAdd,
      boolean omitOpt, boolean badEntries) throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "Level");
    SavesMcRegionSeed.writeInt(out, "xPos", cx);
    SavesMcRegionSeed.writeInt(out, "zPos", cz);
    SavesMcRegionSeed.writeLong(out, "LastUpdate", 500L);
    int[] hm = new int[256];
    Arrays.fill(hm, 65);
    writeIntArray(out, "HeightMap", hm);
    SavesMcRegionSeed.writeByte(out, "TerrainPopulated", 1);

    out.writeByte(9);
    SavesMcRegionSeed.writeUtf(out, "Sections");
    out.writeByte(10);
    out.writeInt(2);
    writeSection(out, 0, fill, 0, false);
    writeSection(out, 4, fill, marker, withAdd);

    if (!omitOpt) {
      byte[] biomes = new byte[256];
      Arrays.fill(biomes, (byte) 1);
      SavesMcRegionSeed.writeByteArray(out, "Biomes", biomes);
    }
    if (badEntries) {
      out.writeByte(9);
      SavesMcRegionSeed.writeUtf(out, "Entities");
      out.writeByte(10);
      out.writeInt(1);
      SavesMcRegionSeed.writeString(out, "id", "MissingBogusEntity");
      out.writeByte(0);
      out.writeByte(9);
      SavesMcRegionSeed.writeUtf(out, "TileEntities");
      out.writeByte(10);
      out.writeInt(1);
      SavesMcRegionSeed.writeString(out, "id", "MissingBogusTE");
      SavesMcRegionSeed.writeInt(out, "x", cx * 16 + 1);
      SavesMcRegionSeed.writeInt(out, "y", 70);
      SavesMcRegionSeed.writeInt(out, "z", cz * 16 + 1);
      out.writeByte(0);
    } else if (!omitOpt) {
      SavesMcRegionSeed.writeEmptyList(out, "Entities", 10);
      SavesMcRegionSeed.writeEmptyList(out, "TileEntities", 10);
    }
    out.writeByte(0);
    out.writeByte(0);
    out.flush();
    return raw.toByteArray();
  }

  private static void writeSection(DataOutputStream out, int ySec, int fill, int marker,
      boolean withAdd) throws IOException {
    byte[] blocks = new byte[4096];
    byte[] sky = new byte[2048];
    for (int y = 0; y < 16; y++) {
      for (int z = 0; z < 16; z++) {
        for (int x = 0; x < 16; x++) {
          int idx = (y << 8) | (z << 4) | x;
          if (ySec == 0) {
            blocks[idx] = (byte) (y == 0 ? 7 : fill);
          } else if (y == 0) {
            blocks[idx] = (byte) fill;
          } else {
            SavesMcRegionSeed.setNibble(sky, idx, 15);
          }
        }
      }
    }
    if (ySec == 4 && marker != 0) {
      blocks[(1 << 8) | (2 << 4) | 2] = (byte) marker;
    }
    SavesMcRegionSeed.writeByte(out, "Y", ySec);
    SavesMcRegionSeed.writeByteArray(out, "Blocks", blocks);
    if (withAdd) {
      SavesMcRegionSeed.writeByteArray(out, "Add", new byte[2048]);
    }
    SavesMcRegionSeed.writeByteArray(out, "Data", new byte[2048]);
    SavesMcRegionSeed.writeByteArray(out, "SkyLight", sky);
    SavesMcRegionSeed.writeByteArray(out, "BlockLight", new byte[2048]);
    out.writeByte(0);
  }

  static int appendSlot(int[] locs, int[] ts, ByteArrayOutputStream body, int sec,
      int cx, int cz, byte[] payload, int comp, int minSec) throws IOException {
    int total = 5 + payload.length;
    int sectors = Math.max(minSec, (total + SECTOR - 1) / SECTOR);
    return appendRaw(locs, ts, body, sec, cx, cz, sectors, payload.length + 1, comp, payload);
  }

  static int appendRaw(int[] locs, int[] ts, ByteArrayOutputStream body, int sec, int cx,
      int cz, int sectors, int declLen, int comp, byte[] payload) throws IOException {
    int idx = (cx & 31) + ((cz & 31) << 5);
    locs[idx] = (sec << 8) | (sectors & 0xFF);
    ts[idx] = 1;
    DataOutputStream out = new DataOutputStream(body);
    out.writeInt(declLen);
    out.writeByte(comp);
    out.write(payload);
    int pad = sectors * SECTOR - (5 + payload.length);
    if (pad > 0) {
      out.write(new byte[pad]);
    }
    out.flush();
    return sec + sectors;
  }

  static void writeRegionRaw(File file, int[] locs, int[] ts, byte[] body, byte[] tail)
      throws IOException {
    try (DataOutputStream out = new DataOutputStream(new FileOutputStream(file))) {
      for (int l : locs) {
        out.writeInt(l);
      }
      for (int t : ts) {
        out.writeInt(t);
      }
      out.write(body);
      if (tail != null) {
        out.write(tail);
      }
    }
  }

  static void writeIntArray(DataOutputStream out, String name, int[] v) throws IOException {
    out.writeByte(11);
    SavesMcRegionSeed.writeUtf(out, name);
    out.writeInt(v.length);
    for (int value : v) {
      out.writeInt(value);
    }
  }

  private static byte[] buildNamedInt(String key, int val) throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    SavesMcRegionSeed.writeInt(out, key, val);
    out.writeByte(0);
    out.flush();
    return raw.toByteArray();
  }

  private static byte[] buildLevelOnlyCoords(int cx, int cz) throws IOException {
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

  private static byte[] buildScalarRoot() throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(3);
    SavesMcRegionSeed.writeUtf(out, "");
    out.writeInt(42);
    out.flush();
    return raw.toByteArray();
  }
}
