import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Additional Protocol 29 C2S packet writers, NBT enchantment verifier, and vanilla {@code level.dat}
 * thunder world seeder (all Java 8 compatible).
 */
final class Protocol29WireExtra {
  private Protocol29WireExtra() {
  }

  static void sendRespawn(DataOutputStream out, int dim, int diff, int mode, int height,
      String levelType) throws IOException {
    out.writeByte(0x09);
    out.writeInt(dim);
    out.writeByte(diff);
    out.writeByte(mode);
    out.writeShort(height);
    Protocol29WireWrite.writeString16(out, levelType);
    out.flush();
  }

  static void sendPosition(DataOutputStream out, double x, double y, double stance, double z,
      boolean onGround) throws IOException {
    out.writeByte(0x0B);
    out.writeDouble(x);
    out.writeDouble(y);
    out.writeDouble(stance);
    out.writeDouble(z);
    out.writeByte(onGround ? 1 : 0);
    out.flush();
  }

  static void sendLook(DataOutputStream out, float yaw, float pitch, boolean onGround)
      throws IOException {
    out.writeByte(0x0C);
    out.writeFloat(yaw);
    out.writeFloat(pitch);
    out.writeByte(onGround ? 1 : 0);
    out.flush();
  }

  static void sendAnimation(DataOutputStream out, int eid, int anim) throws IOException {
    out.writeByte(0x12);
    out.writeInt(eid);
    out.writeByte(anim);
    out.flush();
  }

  static void sendEnchantItem(DataOutputStream out, int winId, int button) throws IOException {
    out.writeByte(0x6C);
    out.writeByte(winId);
    out.writeByte(button);
    out.flush();
  }

  static void sendPlayerAbilities(DataOutputStream out, boolean invuln, boolean flying,
      boolean allowFly, boolean creative) throws IOException {
    out.writeByte(0xCA);
    out.writeBoolean(invuln);
    out.writeBoolean(flying);
    out.writeBoolean(allowFly);
    out.writeBoolean(creative);
    out.flush();
  }

  static void sendRidingMove(DataOutputStream out, double mx, double mz, float yaw, float pitch,
      boolean onGround) throws IOException {
    Protocol29WireWrite.sendPositionLook(out, mx, -999.0D, -999.0D, mz, yaw, pitch, onGround);
  }

  static void sendTileEntityData(DataOutputStream out, int x, int y, int z, int action,
      int c1, int c2, int c3) throws IOException {
    out.writeByte(0x84);
    out.writeInt(x);
    out.writeShort(y);
    out.writeInt(z);
    out.writeByte(action);
    out.writeInt(c1);
    out.writeInt(c2);
    out.writeInt(c3);
    out.flush();
  }

  /**
   * Parses GZIP-compressed ItemStack NBT and returns the number of valid enchantment entries
   * ({@code id >= 0}, {@code lvl >= 1}) inside {@code tag/ench}.
   */
  static int verifyEnchantmentTag(byte[] gzip) throws IOException {
    if (gzip == null || gzip.length == 0) {
      return 0;
    }
    try (DataInputStream in = new DataInputStream(
        new GZIPInputStream(new ByteArrayInputStream(gzip)))) {
      int rootType = in.readUnsignedByte();
      Protocol29Scenario.require(rootType == 10, "expected TAG_Compound root, got " + rootType);
      in.readUTF(); // root name ("tag")
      int count = 0;
      while (true) {
        int t = in.readUnsignedByte();
        if (t == 0) {
          break;
        }
        String name = in.readUTF();
        if (t == 9 && "ench".equals(name)) {
          int elemType = in.readUnsignedByte();
          int len = in.readInt();
          Protocol29Scenario.require(elemType == 10 && len >= 1,
              "invalid ench list: type=" + elemType + " len=" + len);
          for (int i = 0; i < len; i++) {
            int enchId = -1;
            int enchLvl = -1;
            while (true) {
              int ft = in.readUnsignedByte();
              if (ft == 0) {
                break;
              }
              String fn = in.readUTF();
              if (ft == 2 && "id".equals(fn)) {
                enchId = in.readShort();
              } else if (ft == 2 && "lvl".equals(fn)) {
                enchLvl = in.readShort();
              } else {
                skipTag(in, ft);
              }
            }
            Protocol29Scenario.require(enchId >= 0 && enchLvl >= 1,
                "invalid enchantment entry id=" + enchId + " lvl=" + enchLvl);
            count++;
          }
        } else {
          skipTag(in, t);
        }
      }
      return count;
    }
  }

  private static void skipTag(DataInputStream in, int type) throws IOException {
    switch (type) {
      case 1: in.readByte(); break;
      case 2: in.readShort(); break;
      case 3: in.readInt(); break;
      case 4: in.readLong(); break;
      case 5: in.readFloat(); break;
      case 6: in.readDouble(); break;
      case 7: in.skipBytes(in.readInt()); break;
      case 8: in.readUTF(); break;
      case 9: {
        int et = in.readUnsignedByte();
        int n = in.readInt();
        for (int i = 0; i < n; i++) {
          skipTag(in, et);
        }
        break;
      }
      case 10: {
        while (true) {
          int ft = in.readUnsignedByte();
          if (ft == 0) {
            break;
          }
          in.readUTF();
          skipTag(in, ft);
        }
        break;
      }
      case 11: in.skipBytes(in.readInt() * 4); break;
      default: throw new IOException("unknown NBT tag " + type);
    }
  }

  /** Writes a vanilla 1.2.5 Anvil {@code level.dat} pre-configured with active flat thunderstorm. */
  static void writeThunderFlatLevelDat(Path runDir) throws IOException {
    Path worldDir = runDir.resolve("world");
    Files.createDirectories(worldDir);
    Path levelDat = worldDir.resolve("level.dat");
    try (DataOutputStream out = new DataOutputStream(
        new GZIPOutputStream(Files.newOutputStream(levelDat)))) {
      out.writeByte(10);
      out.writeUTF("");
      out.writeByte(10);
      out.writeUTF("Data");
      writeLongTag(out, "RandomSeed", Long.parseLong(Protocol29Server.SEED));
      writeStrTag(out, "generatorName", "flat");
      writeIntTag(out, "generatorVersion", 0);
      writeIntTag(out, "GameType", 1);
      writeByteTag(out, "MapFeatures", 0);
      writeIntTag(out, "SpawnX", 0);
      writeIntTag(out, "SpawnY", 4);
      writeIntTag(out, "SpawnZ", 0);
      writeLongTag(out, "Time", 6000L);
      writeLongTag(out, "LastPlayed", 1_333_000_000_000L);
      writeLongTag(out, "SizeOnDisk", 0L);
      writeStrTag(out, "LevelName", "world");
      writeIntTag(out, "version", 19133);
      writeByteTag(out, "raining", 1);
      writeIntTag(out, "rainTime", 100000);
      writeByteTag(out, "thundering", 1);
      writeIntTag(out, "thunderTime", 100000);
      writeByteTag(out, "hardcore", 0);
      out.writeByte(0); // end Data
      out.writeByte(0); // end root
      out.flush();
    }
  }

  private static void writeByteTag(DataOutputStream out, String k, int v) throws IOException {
    out.writeByte(1);
    out.writeUTF(k);
    out.writeByte(v);
  }

  private static void writeIntTag(DataOutputStream out, String k, int v) throws IOException {
    out.writeByte(3);
    out.writeUTF(k);
    out.writeInt(v);
  }

  private static void writeLongTag(DataOutputStream out, String k, long v) throws IOException {
    out.writeByte(4);
    out.writeUTF(k);
    out.writeLong(v);
  }

  private static void writeStrTag(DataOutputStream out, String k, String v) throws IOException {
    out.writeByte(8);
    out.writeUTF(k);
    out.writeUTF(v);
  }
}
