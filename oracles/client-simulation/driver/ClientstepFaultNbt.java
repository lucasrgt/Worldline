package net.minecraft.src;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Raw NBT, Alpha save, and corrupt McRegion binary builders for {@link ClientstepFaultSaves}.
 */
final class ClientstepFaultNbt {
  private ClientstepFaultNbt() {
  }

  static void writeAlphaWorld(File dir, String name) throws IOException {
    Files.createDirectories(dir.toPath());
    writeLevelDat(new File(dir, "level.dat"), name, 0, 17320110L);
    writeAlphaChunk(dir, 0, 0, false);
    writeAlphaChunk(dir, 0, 1, false);
    writeAlphaChunk(dir, 1, 0, true);
    writeAlphaChunk(new File(dir, "DIM-1"), 0, 0, false);
  }

  static void writeAlphaChunk(File base, int cx, int cz, boolean corrupt) throws IOException {
    File sub = new File(new File(base, Integer.toString(cx & 63, 36)),
        Integer.toString(cz & 63, 36));
    Files.createDirectories(sub.toPath());
    File file = new File(sub, "c." + Integer.toString(cx, 36) + "."
        + Integer.toString(cz, 36) + ".dat");
    if (corrupt) {
      ClientstepFaultSaves.fillGarbage(file);
      return;
    }
    Files.write(file.toPath(), gzip(chunkNbt(cx, cz, true, true)));
  }

  /**
   * Builds {@code region/r.2.0.mcr} (unaligned padding) with 8 fault entries at local x=0..7, z=0
   * (chunks 64..71, 0): invalid sector, invalid length, bad version 3, GZIP missing Level, ZLIB
   * missing Blocks, ZLIB wrong xPos/zPos, ZLIB garbage payload, and truncated EOF sector.
   */
  static String writeCorruptRegion(File dir) throws IOException {
    RegionFileCache.func_22192_a();
    File regionDir = new File(dir, "region");
    Files.createDirectories(regionDir.toPath());
    File mcr = new File(regionDir, "r.2.0.mcr");
    byte[] badLevel = gzip(emptyCompound());
    byte[] noBlocks = deflate(chunkNbt(68, 0, true, false));
    byte[] wrongPos = deflate(chunkNbt(99, 99, true, true));
    byte[] badZlib = new byte[] {0x78, (byte) 0x9C, (byte) 0xEE, (byte) 0xEE, (byte) 0xEE};
    RandomAccessFile raf = new RandomAccessFile(mcr, "rw");
    try {
      raf.setLength(0L);
      byte[] zero = new byte[4096];
      for (int s = 0; s < 8; s++) {
        raf.write(zero);
      }
      putHeader(raf, 0, 99, 1);
      putHeader(raf, 1, 2, 1);
      putHeader(raf, 2, 3, 1);
      putHeader(raf, 3, 4, 1);
      putHeader(raf, 4, 5, 1);
      putHeader(raf, 5, 6, 1);
      putHeader(raf, 6, 7, 1);
      putHeader(raf, 7, 8, 1);
      writeSlot(raf, 2, 5000, 2, new byte[4]);
      writeSlot(raf, 3, 5, 3, new byte[4]);
      writeSlot(raf, 4, badLevel.length + 1, 1, badLevel);
      writeSlot(raf, 5, noBlocks.length + 1, 2, noBlocks);
      writeSlot(raf, 6, wrongPos.length + 1, 2, wrongPos);
      writeSlot(raf, 7, badZlib.length + 1, 2, badZlib);
      raf.seek(8L * 4096L);
      raf.write(new byte[] {0, 0, 1});
    } finally {
      raf.close();
    }
    return "1";
  }

  private static void putHeader(RandomAccessFile raf, int cx, int sector, int count)
      throws IOException {
    raf.seek(4L * cx);
    raf.writeInt((sector << 8) | count);
  }

  private static void writeSlot(RandomAccessFile raf, int sector, int len, int ver, byte[] data)
      throws IOException {
    raf.seek(4096L * sector);
    raf.writeInt(len);
    raf.writeByte(ver);
    raf.write(data);
  }

  static void writeLevelDat(File file, String name, int ver, long seed) throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    out.writeUTF("");
    out.writeByte(10);
    out.writeUTF("Data");
    nbtLong(out, "RandomSeed", seed);
    nbtInt(out, "SpawnX", 0);
    nbtInt(out, "SpawnY", 65);
    nbtInt(out, "SpawnZ", 0);
    nbtLong(out, "Time", 1000L);
    nbtLong(out, "LastPlayed", 1293840000000L);
    nbtLong(out, "SizeOnDisk", 0L);
    nbtStr(out, "LevelName", name);
    nbtInt(out, "version", ver);
    out.writeByte(0);
    out.writeByte(0);
    out.close();
    Files.write(file.toPath(), gzip(raw.toByteArray()));
  }

  private static byte[] emptyCompound() throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    out.writeUTF("");
    out.writeByte(0);
    out.close();
    return raw.toByteArray();
  }

  private static byte[] chunkNbt(int cx, int cz, boolean withLevel, boolean withBlocks)
      throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(10);
    out.writeUTF("");
    if (withLevel) {
      out.writeByte(10);
      out.writeUTF("Level");
      nbtInt(out, "xPos", cx);
      nbtInt(out, "zPos", cz);
      nbtLong(out, "LastUpdate", 0L);
      nbtByte(out, "TerrainPopulated", 1);
      if (withBlocks) {
        byte[] blocks = new byte[32768];
        for (int x = 0; x < 16; x++) {
          for (int z = 0; z < 16; z++) {
            blocks[x << 11 | z << 7] = 7;
            blocks[x << 11 | z << 7 | 63] = 2;
          }
        }
        nbtBytes(out, "Blocks", blocks);
        nbtBytes(out, "Data", new byte[16384]);
        nbtBytes(out, "SkyLight", new byte[16384]);
        nbtBytes(out, "BlockLight", new byte[16384]);
        nbtBytes(out, "HeightMap", new byte[256]);
      }
      out.writeByte(9);
      out.writeUTF("Entities");
      out.writeByte(10);
      out.writeInt(0);
      out.writeByte(9);
      out.writeUTF("TileEntities");
      out.writeByte(10);
      out.writeInt(0);
      out.writeByte(0);
    }
    out.writeByte(0);
    out.close();
    return raw.toByteArray();
  }

  private static void nbtByte(DataOutputStream o, String k, int v) throws IOException {
    o.writeByte(1);
    o.writeUTF(k);
    o.writeByte(v);
  }

  private static void nbtInt(DataOutputStream o, String k, int v) throws IOException {
    o.writeByte(3);
    o.writeUTF(k);
    o.writeInt(v);
  }

  private static void nbtLong(DataOutputStream o, String k, long v) throws IOException {
    o.writeByte(4);
    o.writeUTF(k);
    o.writeLong(v);
  }

  private static void nbtBytes(DataOutputStream o, String k, byte[] v) throws IOException {
    o.writeByte(7);
    o.writeUTF(k);
    o.writeInt(v.length);
    o.write(v);
  }

  private static void nbtStr(DataOutputStream o, String k, String v) throws IOException {
    o.writeByte(8);
    o.writeUTF(k);
    o.writeUTF(v);
  }

  private static byte[] gzip(byte[] in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    GZIPOutputStream gz = new GZIPOutputStream(out);
    gz.write(in);
    gz.close();
    return out.toByteArray();
  }

  private static byte[] deflate(byte[] in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    DeflaterOutputStream df = new DeflaterOutputStream(out);
    df.write(in);
    df.close();
    return out.toByteArray();
  }
}
