import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Generates a deterministic pre-McRegion Alpha/Beta-1.2 world (version=0 level.dat + base-36
 * chunk directories in Overworld and DIM-1) for testing Beta 1.7.3 SaveConverterMcRegion.
 */
final class SavesAlphaSeed {
  private SavesAlphaSeed() {
  }

  static void writeAlphaWorld(File worldDir, long seed) throws IOException {
    SavesMcRegionSeed.mkdirs(worldDir);
    writeB173LevelDat(new File(worldDir, "level.dat"), seed, 0, 12345L, true);
    writeAlphaChunk(worldDir, 0, 0, 1, 41, true);
    writeAlphaChunk(worldDir, -1, 0, 4, 42, false);
    writeAlphaChunk(worldDir, 0, -1, 5, 45, false);
    writeAlphaChunk(worldDir, -1, -1, 24, 48, false);
    // Non-matching file inside a chunk dir to exercise ChunkFilePattern reject & folder cleanup.
    Files.write(new File(new File(new File(worldDir, "0"), "0"), "ignore.txt").toPath(),
        "skip\n".getBytes(StandardCharsets.UTF_8));
    File dimMinus1 = new File(worldDir, "DIM-1");
    writeAlphaChunk(dimMinus1, 0, 0, 87, 89, false);
    writeAlphaChunk(dimMinus1, -1, -1, 87, 88, false);
  }

  private static void writeAlphaChunk(File dimDir, int cx, int cz, int fillBlock, int markerBlock,
      boolean withChest) throws IOException {
    String d1 = Integer.toString(cx & 63, 36);
    String d2 = Integer.toString(cz & 63, 36);
    String name = "c." + Integer.toString(cx, 36) + "." + Integer.toString(cz, 36) + ".dat";
    File dir = new File(new File(dimDir, d1), d2);
    SavesMcRegionSeed.mkdirs(dir);
    byte[] nbt = buildB173ChunkNbt(cx, cz, fillBlock, markerBlock, withChest, false);
    try (FileOutputStream out = new FileOutputStream(new File(dir, name))) {
      out.write(SavesMcRegionSeed.gzip(nbt));
    }
  }

  static void writeB173LevelDat(File file, long seed, int version, long time, boolean weather)
      throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "Data");
    SavesMcRegionSeed.writeLong(out, "RandomSeed", seed);
    SavesMcRegionSeed.writeInt(out, "SpawnX", 0);
    SavesMcRegionSeed.writeInt(out, "SpawnY", 64);
    SavesMcRegionSeed.writeInt(out, "SpawnZ", 0);
    SavesMcRegionSeed.writeLong(out, "Time", time);
    SavesMcRegionSeed.writeLong(out, "LastPlayed", 1000000L);
    SavesMcRegionSeed.writeLong(out, "SizeOnDisk", 0L);
    SavesMcRegionSeed.writeString(out, "LevelName", "world");
    if (version != 0) {
      SavesMcRegionSeed.writeInt(out, "version", version);
    }
    if (weather) {
      SavesMcRegionSeed.writeByte(out, "raining", 1);
      SavesMcRegionSeed.writeInt(out, "rainTime", 5000);
      SavesMcRegionSeed.writeByte(out, "thundering", 1);
      SavesMcRegionSeed.writeInt(out, "thunderTime", 3000);
    }
    out.writeByte(0);
    out.writeByte(0);
    out.flush();
    try (FileOutputStream fos = new FileOutputStream(file)) {
      fos.write(SavesMcRegionSeed.gzip(raw.toByteArray()));
    }
  }

  static byte[] buildB173ChunkNbt(int cx, int cz, int fillBlock, int markerBlock,
      boolean withChest, boolean omitLists) throws IOException {
    byte[] blocks = new byte[32768];
    byte[] data = new byte[16384];
    byte[] sky = new byte[16384];
    byte[] blockLight = new byte[16384];
    byte[] height = new byte[256];
    for (int x = 0; x < 16; x++) {
      for (int z = 0; z < 16; z++) {
        height[z * 16 + x] = 65;
        for (int y = 0; y < 128; y++) {
          int idx = (x << 11) | (z << 7) | y;
          if (y == 0) {
            blocks[idx] = 7;
          } else if (y < 65) {
            blocks[idx] = (byte) fillBlock;
          }
          if (y >= 65) {
            SavesMcRegionSeed.setNibble(sky, idx, 15);
          }
        }
      }
    }
    int mIdx = (2 << 11) | (2 << 7) | 65;
    blocks[mIdx] = (byte) markerBlock;
    SavesMcRegionSeed.setNibble(blockLight, mIdx, 12);
    if (withChest) {
      blocks[(4 << 11) | (4 << 7) | 65] = 54;
    }
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "");
    out.writeByte(10);
    SavesMcRegionSeed.writeUtf(out, "Level");
    SavesMcRegionSeed.writeInt(out, "xPos", cx);
    SavesMcRegionSeed.writeInt(out, "zPos", cz);
    SavesMcRegionSeed.writeLong(out, "LastUpdate", 500L);
    SavesMcRegionSeed.writeByteArray(out, "Blocks", blocks);
    SavesMcRegionSeed.writeByteArray(out, "Data", data);
    SavesMcRegionSeed.writeByteArray(out, "SkyLight", sky);
    SavesMcRegionSeed.writeByteArray(out, "BlockLight", blockLight);
    SavesMcRegionSeed.writeByteArray(out, "HeightMap", height);
    SavesMcRegionSeed.writeByte(out, "TerrainPopulated", 1);
    if (!omitLists) {
      SavesMcRegionSeed.writeEmptyList(out, "Entities", 1);
      if (withChest) {
        SavesMcRegionSeed.writeSampleTileEntities(out, cx * 16 + 4, 65, cz * 16 + 4);
      } else {
        SavesMcRegionSeed.writeEmptyList(out, "TileEntities", 1);
      }
    }
    out.writeByte(0);
    out.writeByte(0);
    out.flush();
    return raw.toByteArray();
  }
}
