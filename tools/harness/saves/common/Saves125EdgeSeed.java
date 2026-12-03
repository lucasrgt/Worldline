import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * Generates deterministic edge Anvil region worlds, wrong-location fixtures, WorldInfo override
 * level.dat variants, and flat McRegion-to-Anvil upgrade fixtures for Minecraft 1.2.5.
 */
final class Saves125EdgeSeed {
  private Saves125EdgeSeed() {
  }

  static void writeEdgeRegionWorld(File worldDir, long seed) throws IOException {
    File regionDir = new File(worldDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    write125LevelDat(new File(worldDir, "level.dat"), seed, 19133, 600L, "default", 1, true, false);
    int[] locs = new int[1024];
    int[] ts = new int[1024];
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    int sec = 2;
    sec = Saves125CorruptSeed.appendSlot(locs, ts, body, sec, 1, 0,
        Saves125CorruptSeed.zlibAnvil(1, 0, 1, 1, false, false, false), 2, 1);
    sec = Saves125CorruptSeed.appendSlot(locs, ts, body, sec, 2, 0,
        Saves125CorruptSeed.zlibAnvil(2, 0, 1, 1, false, false, false), 2, 3);
    sec = Saves125CorruptSeed.appendSlot(locs, ts, body, sec, 3, 0,
        Saves125CorruptSeed.zlibAnvil(3, 0, 1, 1, false, false, false), 2, 1);
    sec = Saves125CorruptSeed.appendSlot(locs, ts, body, sec, 4, 0,
        Saves125CorruptSeed.zlibAnvil(4, 0, 1, 41, false, false, false), 2, 1);
    Saves125CorruptSeed.appendSlot(locs, ts, body, sec, 6, 0,
        Saves125CorruptSeed.zlibAnvil(6, 0, 1, 41, false, false, false), 2, 1);
    Saves125CorruptSeed.writeRegionRaw(new File(regionDir, "r.0.0.mca"), locs, ts,
        body.toByteArray(), null);
  }

  static void setupWrongLocMca(File worldDir) throws IOException {
    File regionDir = new File(worldDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    int[] locs = new int[1024];
    int[] ts = new int[1024];
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    Saves125CorruptSeed.appendSlot(locs, ts, body, 2, 0, 0,
        Saves125CorruptSeed.zlibAnvil(99, 99, 1, 41, false, false, false), 2, 1);
    Saves125CorruptSeed.writeRegionRaw(new File(regionDir, "r.0.0.mca"), locs, ts,
        body.toByteArray(), null);
  }

  static void writeFlatMcRegionWorld(File worldDir, long seed) throws IOException {
    File regionDir = new File(worldDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    write125LevelDat(new File(worldDir, "level.dat"), seed, 19132, 700L, "flat", 0, true, false);

    int[] aLocs = new int[1024];
    int[] aTs = new int[1024];
    ByteArrayOutputStream aBody = new ByteArrayOutputStream();
    Saves125CorruptSeed.appendSlot(aLocs, aTs, aBody, 2, 2, 0,
        Saves125CorruptSeed.zlibAnvil(2, 0, 1, 41, false, false, false), 2, 1);
    Saves125CorruptSeed.writeRegionRaw(new File(regionDir, "r.0.0.mca"), aLocs, aTs,
        aBody.toByteArray(), null);

    int[] mLocs = new int[1024];
    int[] mTs = new int[1024];
    ByteArrayOutputStream mBody = new ByteArrayOutputStream();
    int sec = 2;
    sec = Saves125CorruptSeed.appendSlot(mLocs, mTs, mBody, sec, 0, 0,
        SavesMcRegionSeed.zlib(buildIntLastUpdateMcr(0, 0, 1, 57)), 2, 1);
    sec = Saves125CorruptSeed.appendSlot(mLocs, mTs, mBody, sec, 1, 0,
        SavesMcRegionSeed.zlib(SavesAlphaSeed.buildB173ChunkNbt(1, 0, 1, 22, false, true)), 2, 1);
    Saves125CorruptSeed.appendSlot(mLocs, mTs, mBody, sec, 2, 0,
        SavesMcRegionSeed.zlib(SavesAlphaSeed.buildB173ChunkNbt(2, 0, 1, 41, false, true)), 2, 1);
    Saves125CorruptSeed.writeRegionRaw(new File(regionDir, "r.0.0.mcr"), mLocs, mTs,
        mBody.toByteArray(), null);
  }

  static void setupCorruptMcrUpgrade(File worldDir, long seed) throws IOException {
    File regionDir = new File(worldDir, "region");
    SavesMcRegionSeed.mkdirs(regionDir);
    write125LevelDat(new File(worldDir, "level.dat"), seed, 19132, 700L, "flat", 0, true, false);
    int[] mLocs = new int[1024];
    int[] mTs = new int[1024];
    ByteArrayOutputStream mBody = new ByteArrayOutputStream();
    Saves125CorruptSeed.appendRaw(mLocs, mTs, mBody, 2, 0, 0, 1, 5, 99, new byte[] {1, 2, 3, 4});
    Saves125CorruptSeed.writeRegionRaw(new File(regionDir, "r.0.0.mcr"), mLocs, mTs,
        mBody.toByteArray(), null);
  }

  static void write125LevelDat(File file, long seed, int version, long time, String genName,
      int genVersion, boolean includeMapFeatures, boolean includePlayer) throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "Data");
    SavesMcRegionSeed.writeLong(out, "RandomSeed", seed);
    if (genName != null) {
      SavesMcRegionSeed.writeString(out, "generatorName", genName);
      if (genVersion >= 0) {
        SavesMcRegionSeed.writeInt(out, "generatorVersion", genVersion);
      }
    }
    SavesMcRegionSeed.writeInt(out, "GameType", 0);
    if (includeMapFeatures) {
      SavesMcRegionSeed.writeByte(out, "MapFeatures", 1);
    }
    SavesMcRegionSeed.writeInt(out, "SpawnX", 0);
    SavesMcRegionSeed.writeInt(out, "SpawnY", 64);
    SavesMcRegionSeed.writeInt(out, "SpawnZ", 0);
    SavesMcRegionSeed.writeLong(out, "Time", time);
    SavesMcRegionSeed.writeLong(out, "LastPlayed", 1000000L);
    SavesMcRegionSeed.writeLong(out, "SizeOnDisk", 0L);
    SavesMcRegionSeed.writeString(out, "LevelName", "world");
    SavesMcRegionSeed.writeInt(out, "version", version);
    SavesMcRegionSeed.writeInt(out, "rainTime", 24000);
    SavesMcRegionSeed.writeByte(out, "raining", 0);
    SavesMcRegionSeed.writeInt(out, "thunderTime", 24000);
    SavesMcRegionSeed.writeByte(out, "thundering", 0);
    SavesMcRegionSeed.writeByte(out, "hardcore", 0);
    if (includePlayer) {
      out.writeByte(10);
      SavesMcRegionSeed.writeUtf(out, "Player");
      SavesMcRegionSeed.writeInt(out, "Dimension", 0);
      out.writeByte(0);
    }
    out.writeByte(0);
    out.writeByte(0);
    out.flush();
    try (FileOutputStream fos = new FileOutputStream(file)) {
      fos.write(SavesMcRegionSeed.gzip(raw.toByteArray()));
    }
  }

  private static byte[] buildIntLastUpdateMcr(int cx, int cz, int fill, int marker)
      throws IOException {
    byte[] blocks = new byte[32768];
    byte[] sky = new byte[16384];
    for (int x = 0; x < 16; x++) {
      for (int z = 0; z < 16; z++) {
        for (int y = 0; y < 65; y++) {
          blocks[(x << 11) | (z << 7) | y] = (byte) (y == 0 ? 7 : fill);
        }
        for (int y = 65; y < 128; y++) {
          SavesMcRegionSeed.setNibble(sky, (x << 11) | (z << 7) | y, 15);
        }
      }
    }
    blocks[(2 << 11) | (2 << 7) | 65] = (byte) marker;
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "Level");
    SavesMcRegionSeed.writeInt(out, "xPos", cx);
    SavesMcRegionSeed.writeInt(out, "zPos", cz);
    SavesMcRegionSeed.writeInt(out, "LastUpdate", 42);
    SavesMcRegionSeed.writeByteArray(out, "Blocks", blocks);
    SavesMcRegionSeed.writeByteArray(out, "Data", new byte[16384]);
    SavesMcRegionSeed.writeByteArray(out, "SkyLight", sky);
    SavesMcRegionSeed.writeByteArray(out, "BlockLight", new byte[16384]);
    byte[] hm = new byte[256];
    Arrays.fill(hm, (byte) 65);
    SavesMcRegionSeed.writeByteArray(out, "HeightMap", hm);
    SavesMcRegionSeed.writeByte(out, "TerrainPopulated", 1);
    SavesMcRegionSeed.writeEmptyList(out, "Entities", 10);
    SavesMcRegionSeed.writeEmptyList(out, "TileEntities", 10);
    out.writeByte(0);
    out.writeByte(0);
    out.flush();
    return raw.toByteArray();
  }
}
