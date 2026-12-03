import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.zip.GZIPInputStream;

/**
 * Protocol 29 (Minecraft 1.2.5) S2C packet reader covering core, entity, DataWatcher, and
 * conditional GZIP-NBT ItemStack framing. World/window packets delegate to
 * {@link Protocol29CodecWorld}.
 */
final class Protocol29Codec {
  private static final int MAX_NBT_BYTES = 1_048_576;

  private Protocol29Codec() {
  }

  static Protocol29Packet readPacket(DataInputStream in) throws IOException {
    int id = in.read();
    if (id < 0) {
      return null;
    }
    return readPacketBody(id, in);
  }

  static Protocol29Packet readPacketBody(int id, DataInputStream in) throws IOException {
    if (id <= 0x13) {
      return readCore(id, in);
    }
    if (id < 0x32) {
      return readEntity(id, in);
    }
    return Protocol29CodecWorld.readWorld(id, in);
  }

  private static Protocol29Packet readCore(int id, DataInputStream in) throws IOException {
    switch (id) {
      case 0x00:
        return Protocol29Packet.ofInts(id, "KeepAlive", in.readInt());
      case 0x01: {
        int eid = in.readInt();
        String user = readString16(in, 16);
        String levelType = readString16(in, 16);
        int mode = in.readInt();
        int dim = in.readInt();
        int diff = in.readByte();
        int height = in.readByte() & 0xFF;
        int maxPlayers = in.readByte() & 0xFF;
        return new Protocol29Packet(id, "Login",
            new int[] {eid, mode, dim, diff, height, maxPlayers},
            new double[0], new float[0], new String[] {user, levelType},
            false, new byte[0], null);
      }
      case 0x02:
        return Protocol29Packet.ofStr(id, "Handshake", readString16(in, 64));
      case 0x03:
        return Protocol29Packet.ofStr(id, "Chat", readString16(in, 32767));
      case 0x04: {
        long t = in.readLong();
        return Protocol29Packet.ofInts(id, "UpdateTime", (int) (t >> 32), (int) t);
      }
      case 0x05:
        return Protocol29Packet.ofInts(id, "PlayerInventory",
            in.readInt(), in.readShort(), in.readShort(), in.readShort());
      case 0x06:
        return Protocol29Packet.ofInts(id, "SpawnPosition",
            in.readInt(), in.readInt(), in.readInt());
      case 0x08: {
        int hp = in.readShort();
        int food = in.readShort();
        float sat = in.readFloat();
        return new Protocol29Packet(id, "UpdateHealth", new int[] {hp, food},
            new double[0], new float[] {sat}, new String[0], false, new byte[0], null);
      }
      case 0x09: {
        int dim = in.readInt();
        int diff = in.readByte();
        int mode = in.readByte();
        int height = in.readShort();
        String lt = readString16(in, 16);
        return new Protocol29Packet(id, "Respawn", new int[] {dim, diff, mode, height},
            new double[0], new float[0], new String[] {lt}, false, new byte[0], null);
      }
      case 0x0A:
        return new Protocol29Packet(id, "Flying", new int[0], new double[0], new float[0],
            new String[0], in.readUnsignedByte() != 0, new byte[0], null);
      case 0x0B: {
        double x = in.readDouble(), st = in.readDouble(), y = in.readDouble(), z = in.readDouble();
        boolean g = in.readUnsignedByte() != 0;
        return new Protocol29Packet(id, "PlayerPosition", new int[0],
            new double[] {x, st, y, z}, new float[0], new String[0], g, new byte[0], null);
      }
      case 0x0C: {
        float yaw = in.readFloat(), pitch = in.readFloat();
        boolean g = in.readUnsignedByte() != 0;
        return new Protocol29Packet(id, "PlayerLook", new int[0], new double[0],
            new float[] {yaw, pitch}, new String[0], g, new byte[0], null);
      }
      case 0x0D: {
        double x = in.readDouble(), st = in.readDouble(), y = in.readDouble(), z = in.readDouble();
        float yaw = in.readFloat(), pitch = in.readFloat();
        boolean g = in.readUnsignedByte() != 0;
        return new Protocol29Packet(id, "PlayerLookMove", new int[0],
            new double[] {x, st, y, z}, new float[] {yaw, pitch},
            new String[0], g, new byte[0], null);
      }
      case 0x11:
        return Protocol29Packet.ofInts(id, "Sleep",
            in.readInt(), in.readByte(), in.readInt(), in.readByte(), in.readInt());
      case 0x12:
        return Protocol29Packet.ofInts(id, "Animation", in.readInt(), in.readByte());
      default:
        throw new IOException("unexpected S2C core packet " + String.format("0x%02X", Integer.valueOf(id)));
    }
  }

  private static Protocol29Packet readEntity(int id, DataInputStream in) throws IOException {
    switch (id) {
      case 0x14: {
        int eid = in.readInt();
        String name = readString16(in, 16);
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        int yaw = in.readByte(), pitch = in.readByte(), item = in.readShort();
        return new Protocol29Packet(id, "NamedEntitySpawn",
            new int[] {eid, x, y, z, yaw, pitch, item},
            new double[0], new float[0], new String[] {name}, false, new byte[0], null);
      }
      case 0x15: {
        int eid = in.readInt();
        int item = in.readShort(), cnt = in.readByte(), dmg = in.readShort();
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        int r = in.readByte(), p = in.readByte(), roll = in.readByte();
        return Protocol29Packet.ofInts(id, "PickupSpawn", eid, item, cnt, dmg, x, y, z, r, p, roll);
      }
      case 0x16:
        return Protocol29Packet.ofInts(id, "Collect", in.readInt(), in.readInt());
      case 0x17: {
        int eid = in.readInt(), type = in.readByte();
        int x = in.readInt(), y = in.readInt(), z = in.readInt(), th = in.readInt();
        int vx = 0, vy = 0, vz = 0;
        if (th > 0) {
          vx = in.readShort();
          vy = in.readShort();
          vz = in.readShort();
        }
        return Protocol29Packet.ofInts(id, "VehicleSpawn", eid, type, x, y, z, th, vx, vy, vz);
      }
      case 0x18: {
        int eid = in.readInt(), type = in.readUnsignedByte();
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        int yaw = in.readByte(), pitch = in.readByte(), headYaw = in.readByte();
        String dw = readDataWatcher(in);
        return new Protocol29Packet(id, "MobSpawn",
            new int[] {eid, type, x, y, z, yaw, pitch, headYaw},
            new double[0], new float[0], new String[] {dw}, false, new byte[0], null);
      }
      case 0x19: {
        int eid = in.readInt();
        String title = readString16(in, 13);
        int x = in.readInt(), y = in.readInt(), z = in.readInt(), dir = in.readInt();
        return new Protocol29Packet(id, "EntityPainting", new int[] {eid, x, y, z, dir},
            new double[0], new float[0], new String[] {title}, false, new byte[0], null);
      }
      case 0x1A:
        return Protocol29Packet.ofInts(id, "EntityExpOrb",
            in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readShort());
      case 0x1C:
        return Protocol29Packet.ofInts(id, "EntityVelocity",
            in.readInt(), in.readShort(), in.readShort(), in.readShort());
      case 0x1D:
        return Protocol29Packet.ofInts(id, "DestroyEntity", in.readInt());
      case 0x1E:
        return Protocol29Packet.ofInts(id, "Entity", in.readInt());
      case 0x1F:
        return Protocol29Packet.ofInts(id, "RelEntityMove",
            in.readInt(), in.readByte(), in.readByte(), in.readByte());
      case 0x20:
        return Protocol29Packet.ofInts(id, "EntityLook", in.readInt(), in.readByte(), in.readByte());
      case 0x21:
        return Protocol29Packet.ofInts(id, "RelEntityMoveLook", in.readInt(),
            in.readByte(), in.readByte(), in.readByte(), in.readByte(), in.readByte());
      case 0x22:
        return Protocol29Packet.ofInts(id, "EntityTeleport", in.readInt(),
            in.readInt(), in.readInt(), in.readInt(), in.readByte(), in.readByte());
      case 0x23:
        return Protocol29Packet.ofInts(id, "EntityHeadRotation", in.readInt(), in.readByte());
      case 0x26:
        return Protocol29Packet.ofInts(id, "EntityStatus", in.readInt(), in.readByte());
      case 0x27:
        return Protocol29Packet.ofInts(id, "AttachEntity", in.readInt(), in.readInt());
      case 0x28: {
        int eid = in.readInt();
        String dw = readDataWatcher(in);
        return new Protocol29Packet(id, "EntityMetadata", new int[] {eid},
            new double[0], new float[0], new String[] {dw}, false, new byte[0], null);
      }
      case 0x29:
        return Protocol29Packet.ofInts(id, "EntityEffect",
            in.readInt(), in.readByte(), in.readByte(), in.readShort());
      case 0x2A:
        return Protocol29Packet.ofInts(id, "RemoveEntityEffect", in.readInt(), in.readByte());
      case 0x2B: {
        float bar = in.readFloat();
        int lvl = in.readShort(), tot = in.readShort();
        return new Protocol29Packet(id, "Experience", new int[] {lvl, tot},
            new double[0], new float[] {bar}, new String[0], false, new byte[0], null);
      }
      default:
        throw new IOException("unexpected entity packet " + String.format("0x%02X", Integer.valueOf(id)));
    }
  }

  static String readDataWatcher(DataInputStream in) throws IOException {
    StringBuilder sb = new StringBuilder();
    boolean first = true;
    while (true) {
      int header = in.readUnsignedByte();
      if (header == 127) {
        return sb.toString();
      }
      if (!first) {
        sb.append(',');
      }
      first = false;
      int type = (header & 0xE0) >> 5;
      sb.append(header & 0x1F).append(':').append(type).append('=');
      switch (type) {
        case 0: sb.append(in.readByte()); break;
        case 1: sb.append(in.readShort()); break;
        case 2: sb.append(in.readInt()); break;
        case 3: sb.append(in.readFloat()); break;
        case 4: sb.append(Protocol29Digest.escape(readString16(in, 64))); break;
        case 5:
          sb.append(in.readShort()).append(':').append(in.readByte())
              .append(':').append(in.readShort());
          break;
        case 6:
          sb.append('(').append(in.readInt()).append(',').append(in.readInt())
              .append(',').append(in.readInt()).append(')');
          break;
        default:
          throw new IOException("invalid DataWatcher type " + type);
      }
    }
  }

  static String readString16(DataInputStream in, int maxLen) throws IOException {
    short len = in.readShort();
    if (len < 0 || len > maxLen) {
      throw new IOException("invalid String16 len=" + len + " max=" + maxLen);
    }
    StringBuilder sb = new StringBuilder(len);
    for (int i = 0; i < len; i++) {
      sb.append(in.readChar());
    }
    return sb.toString();
  }

  static Protocol29Packet.ItemSlot readItemStack(DataInputStream in) throws IOException {
    short id = in.readShort();
    if (id < 0) {
      return Protocol29Packet.ItemSlot.empty();
    }
    int count = in.readByte();
    int dmg = in.readShort();
    if (!isDamageableItem(id)) {
      return new Protocol29Packet.ItemSlot(id, count, dmg, -1, "", null);
    }
    short nbtLen = in.readShort();
    if (nbtLen < 0) {
      return new Protocol29Packet.ItemSlot(id, count, dmg, -1, "", null);
    }
    byte[] gz = new byte[nbtLen];
    in.readFully(gz);
    byte[] raw = nbtLen == 0 ? new byte[0] : gunzip(gz);
    return new Protocol29Packet.ItemSlot(id, count, dmg, raw.length,
        Protocol29Digest.sha256(raw), gz);
  }

  /** Exact 49 vanilla 1.2.5 damageable item IDs verified from official {@code Item} ({@code id}). */
  static boolean isDamageableItem(int id) {
    return (id >= 256 && id <= 259) || id == 261 || (id >= 267 && id <= 279)
        || (id >= 283 && id <= 286) || (id >= 290 && id <= 294)
        || (id >= 298 && id <= 317) || id == 346 || id == 359;
  }

  private static byte[] gunzip(byte[] gz) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, gz.length * 2));
    byte[] buf = new byte[1024];
    try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(gz))) {
      int n;
      while ((n = gis.read(buf)) > 0) {
        if (out.size() + n > MAX_NBT_BYTES) {
          throw new IOException("decompressed ItemStack NBT exceeds limit");
        }
        out.write(buf, 0, n);
      }
    } catch (EOFException eof) {
      throw new IOException("truncated ItemStack GZIP NBT", eof);
    }
    return out.toByteArray();
  }
}
