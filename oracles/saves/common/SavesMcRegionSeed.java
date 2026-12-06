import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Generates a deterministic McRegion (version 19132) multi-dimension seed world on disk so
 * Minecraft 1.2.5's real {@code AnvilSaveConverter} can be tested upgrading Overworld, Nether,
 * and The End {@code *.mcr} files and {@code level.dat} to Anvil (version 19133).
 */
final class SavesMcRegionSeed {
  private static final int SECTOR = 4096;

  private SavesMcRegionSeed() {
  }

  static void writeSeedWorld(File worldDir, long seed) throws IOException {
    File overRegion = new File(worldDir, "region");
    File netherRegion = new File(new File(worldDir, "DIM-1"), "region");
    File endRegion = new File(new File(worldDir, "DIM1"), "region");
    mkdirs(overRegion);
    mkdirs(netherRegion);
    mkdirs(endRegion);
    writeLevelDat(new File(worldDir, "level.dat"), seed);
    writeRegionFile(new File(overRegion, "r.0.0.mcr"), new int[][] {{0, 0}, {1, 0}}, 1, true);
    writeRegionFile(new File(overRegion, "r.-1.-1.mcr"), new int[][] {{-1, -1}}, 4, false);
    writeRegionFile(new File(netherRegion, "r.0.0.mcr"), new int[][] {{0, 0}}, 87, false);
    writeRegionFile(new File(endRegion, "r.0.0.mcr"), new int[][] {{0, 0}}, 121, false);
  }

  static void mkdirs(File dir) throws IOException {
    if (!dir.isDirectory() && !dir.mkdirs()) {
      throw new IOException("failed to create directory: " + dir);
    }
  }

  private static void writeLevelDat(File file, long seed) throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    writeUtf(out, "");
    out.writeByte(10);
    writeUtf(out, "Data");
    writeLong(out, "RandomSeed", seed);
    writeInt(out, "SpawnX", 0);
    writeInt(out, "SpawnY", 64);
    writeInt(out, "SpawnZ", 0);
    writeLong(out, "Time", 12345L);
    writeLong(out, "LastPlayed", 1000000L);
    writeLong(out, "SizeOnDisk", 0L);
    writeString(out, "LevelName", "world");
    writeInt(out, "version", 19132);
    writeString(out, "generatorName", "default_1_1");
    writeInt(out, "generatorVersion", 0);
    writeInt(out, "GameType", 0);
    writeByte(out, "MapFeatures", 1);
    writeByte(out, "hardcore", 0);
    writeByte(out, "raining", 0);
    writeInt(out, "rainTime", 24000);
    writeByte(out, "thundering", 0);
    writeInt(out, "thunderTime", 24000);
    out.writeByte(0);
    out.writeByte(0);
    out.flush();
    try (GZIPOutputStream gz = new GZIPOutputStream(new FileOutputStream(file))) {
      gz.write(raw.toByteArray());
    }
  }

  private static void writeRegionFile(File file, int[][] chunks, int fillBlock, boolean extras)
      throws IOException {
    int[] locations = new int[1024];
    int[] timestamps = new int[1024];
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    int nextSector = 2;
    for (int i = 0; i < chunks.length; i++) {
      int cx = chunks[i][0];
      int cz = chunks[i][1];
      byte[] nbt = buildMcRegionChunk(cx, cz, fillBlock, extras && i == 0);
      byte[] compressed = zlib(nbt);
      int totalLen = 5 + compressed.length;
      int sectors = (totalLen + SECTOR - 1) / SECTOR;
      int idx = (cx & 31) + ((cz & 31) << 5);
      locations[idx] = (nextSector << 8) | (sectors & 0xFF);
      timestamps[idx] = 1;
      nextSector += sectors;
      DataOutputStream entry = new DataOutputStream(body);
      entry.writeInt(compressed.length + 1);
      entry.writeByte(2);
      entry.write(compressed);
      int pad = sectors * SECTOR - totalLen;
      if (pad > 0) {
        entry.write(new byte[pad]);
      }
      entry.flush();
    }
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

  private static byte[] buildMcRegionChunk(int cx, int cz, int fillBlock, boolean withExtras)
      throws IOException {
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
          } else if (y < 64) {
            blocks[idx] = (byte) fillBlock;
          } else if (y == 64) {
            blocks[idx] = (byte) (fillBlock == 1 ? 2 : fillBlock);
          }
          if (y >= 65) {
            setNibble(sky, idx, 15);
          }
        }
      }
    }
    int sampleIdx = (2 << 11) | (2 << 7) | 65;
    blocks[sampleIdx] = 35;
    setNibble(data, sampleIdx, 14);
    setNibble(blockLight, sampleIdx, 12);
    if (withExtras) {
      int chestIdx = (4 << 11) | (4 << 7) | 65;
      blocks[chestIdx] = 54;
      int highIdx = (5 << 11) | (5 << 7) | 120;
      blocks[highIdx] = 89;
      setNibble(blockLight, highIdx, 15);
    }

    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    writeUtf(out, "");
    out.writeByte(10);
    writeUtf(out, "Level");
    writeInt(out, "xPos", cx);
    writeInt(out, "zPos", cz);
    writeLong(out, "LastUpdate", 500L);
    writeByteArray(out, "Blocks", blocks);
    writeByteArray(out, "Data", data);
    writeByteArray(out, "SkyLight", sky);
    writeByteArray(out, "BlockLight", blockLight);
    writeByteArray(out, "HeightMap", height);
    writeByte(out, "TerrainPopulated", 1);
    writeEmptyList(out, "Entities", 10);
    if (withExtras) {
      writeSampleTileEntities(out, cx * 16 + 4, 65, cz * 16 + 4);
      writeSampleTileTicks(out, cx * 16 + 6, 65, cz * 16 + 6);
    } else {
      writeEmptyList(out, "TileEntities", 10);
    }
    out.writeByte(0);
    out.writeByte(0);
    out.flush();
    return raw.toByteArray();
  }

  static void writeSampleTileEntities(DataOutputStream out, int x, int y, int z)
      throws IOException {
    out.writeByte(9);
    writeUtf(out, "TileEntities");
    out.writeByte(10);
    out.writeInt(1);
    writeString(out, "id", "Chest");
    writeInt(out, "x", x);
    writeInt(out, "y", y);
    writeInt(out, "z", z);
    out.writeByte(9);
    writeUtf(out, "Items");
    out.writeByte(10);
    out.writeInt(1);
    writeByte(out, "Slot", 0);
    writeShort(out, "id", 4);
    writeByte(out, "Count", 32);
    writeShort(out, "Damage", 0);
    out.writeByte(0);
    out.writeByte(0);
  }

  private static void writeSampleTileTicks(DataOutputStream out, int x, int y, int z)
      throws IOException {
    out.writeByte(9);
    writeUtf(out, "TileTicks");
    out.writeByte(10);
    out.writeInt(1);
    writeInt(out, "i", 93);
    writeInt(out, "t", 5);
    writeInt(out, "x", x);
    writeInt(out, "y", y);
    writeInt(out, "z", z);
    out.writeByte(0);
  }

  static void setNibble(byte[] arr, int idx, int value) {
    int byteIdx = idx >> 1;
    if ((idx & 1) == 0) {
      arr[byteIdx] = (byte) ((arr[byteIdx] & 0xF0) | (value & 0x0F));
    } else {
      arr[byteIdx] = (byte) ((arr[byteIdx] & 0x0F) | ((value & 0x0F) << 4));
    }
  }

  static byte[] zlib(byte[] input) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (DeflaterOutputStream def = new DeflaterOutputStream(out)) {
      def.write(input);
    }
    return out.toByteArray();
  }

  static byte[] gzip(byte[] input) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
      gz.write(input);
    }
    return out.toByteArray();
  }

  static void writeUtf(DataOutputStream out, String text) throws IOException {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    out.writeShort(bytes.length);
    out.write(bytes);
  }

  static void writeByte(DataOutputStream out, String name, int v) throws IOException {
    out.writeByte(1);
    writeUtf(out, name);
    out.writeByte(v);
  }

  static void writeShort(DataOutputStream out, String name, int v) throws IOException {
    out.writeByte(2);
    writeUtf(out, name);
    out.writeShort(v);
  }

  static void writeInt(DataOutputStream out, String name, int v) throws IOException {
    out.writeByte(3);
    writeUtf(out, name);
    out.writeInt(v);
  }

  static void writeLong(DataOutputStream out, String name, long v) throws IOException {
    out.writeByte(4);
    writeUtf(out, name);
    out.writeLong(v);
  }

  static void writeByteArray(DataOutputStream out, String name, byte[] v)
      throws IOException {
    out.writeByte(7);
    writeUtf(out, name);
    out.writeInt(v.length);
    out.write(v);
  }

  static void writeString(DataOutputStream out, String name, String v) throws IOException {
    out.writeByte(8);
    writeUtf(out, name);
    writeUtf(out, v);
  }

  static void writeEmptyList(DataOutputStream out, String name, int elemType)
      throws IOException {
    out.writeByte(9);
    writeUtf(out, name);
    out.writeByte(elemType);
    out.writeInt(0);
  }
}
