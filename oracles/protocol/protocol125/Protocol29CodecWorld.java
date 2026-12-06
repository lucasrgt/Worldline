import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Protocol 29 S2C packet reader for world, Anvil chunk, container window, tile-entity, custom
 * payload, and disconnect packets ({@code 0x32..0xFF}).
 */
final class Protocol29CodecWorld {
  private static final int MAX_CHUNK_COMP = 2_000_000;
  static volatile boolean forge4096BlockChange;

  private Protocol29CodecWorld() {
  }

  static Protocol29Packet readWorld(int id, DataInputStream in) throws IOException {
    switch (id) {
      case 0x32:
        return new Protocol29Packet(id, "PreChunk", new int[] {in.readInt(), in.readInt()},
            new double[0], new float[0], new String[0], in.readUnsignedByte() != 0,
            new byte[0], null);
      case 0x33:
        return readAnvilChunk(in);
      case 0x34: {
        int cx = in.readInt(), cz = in.readInt();
        int count = in.readUnsignedShort();
        int dataLen = in.readInt();
        if (dataLen < 0 || dataLen > 1_048_576) {
          throw new IOException("invalid MultiBlockChange len=" + dataLen);
        }
        byte[] data = new byte[dataLen];
        if (dataLen > 0) {
          in.readFully(data);
        }
        return new Protocol29Packet(id, "MultiBlockChange", new int[] {cx, cz, count},
            new double[0], new float[0], new String[0], false, data, null);
      }
      case 0x35: {
        int x = in.readInt();
        int y = in.readUnsignedByte();
        int z = in.readInt();
        int blockId = forge4096BlockChange ? in.readInt() : in.readUnsignedByte();
        int meta = in.readUnsignedByte();
        return Protocol29Packet.ofInts(id, "BlockChange", x, y, z, blockId, meta);
      }
      case 0x36:
        return Protocol29Packet.ofInts(id, "PlayNoteBlock", in.readInt(), in.readShort(),
            in.readInt(), in.readUnsignedByte(), in.readUnsignedByte());
      case 0x3C: {
        double x = in.readDouble(), y = in.readDouble(), z = in.readDouble();
        float r = in.readFloat();
        int count = in.readInt();
        byte[] rec = new byte[count * 3];
        in.readFully(rec);
        return new Protocol29Packet(id, "Explosion", new int[] {count},
            new double[] {x, y, z}, new float[] {r}, new String[0], false, rec, null);
      }
      case 0x3D:
        return Protocol29Packet.ofInts(id, "DoorChange",
            in.readInt(), in.readInt(), in.readUnsignedByte(), in.readInt(), in.readInt());
      case 0x46:
        return Protocol29Packet.ofInts(id, "GameState", in.readByte(), in.readByte());
      case 0x47:
        return Protocol29Packet.ofInts(id, "Weather",
            in.readInt(), in.readByte(), in.readInt(), in.readInt(), in.readInt());
      case 0x64: {
        int win = in.readUnsignedByte(), type = in.readUnsignedByte();
        String title = Protocol29Codec.readString16(in, 32);
        int slots = in.readUnsignedByte();
        return new Protocol29Packet(id, "OpenWindow", new int[] {win, type, slots},
            new double[0], new float[0], new String[] {title}, false, new byte[0], null);
      }
      case 0x65:
        return Protocol29Packet.ofInts(id, "CloseWindow", in.readByte());
      case 0x67: {
        int win = in.readByte(), slot = in.readShort();
        List<Protocol29Packet.ItemSlot> list = new ArrayList<Protocol29Packet.ItemSlot>(1);
        list.add(Protocol29Codec.readItemStack(in));
        return new Protocol29Packet(id, "SetSlot", new int[] {win, slot},
            new double[0], new float[0], new String[0], false, new byte[0], list);
      }
      case 0x68:
        return readWindowItems(in);
      case 0x69:
        return Protocol29Packet.ofInts(id, "UpdateProgressbar",
            in.readByte(), in.readShort(), in.readShort());
      case 0x6A: {
        int win = in.readByte(), action = in.readShort();
        boolean ok = in.readByte() != 0;
        return new Protocol29Packet(id, "Transaction", new int[] {win, action},
            new double[0], new float[0], new String[0], ok, new byte[0], null);
      }
      case 0x6B: {
        int slot = in.readShort();
        List<Protocol29Packet.ItemSlot> list = new ArrayList<Protocol29Packet.ItemSlot>(1);
        list.add(Protocol29Codec.readItemStack(in));
        return new Protocol29Packet(id, "CreativeSetSlot", new int[] {slot},
            new double[0], new float[0], new String[0], false, new byte[0], list);
      }
      case 0x82: {
        int x = in.readInt(), y = in.readShort(), z = in.readInt();
        String[] lines = new String[4];
        for (int i = 0; i < 4; i++) {
          lines[i] = Protocol29Codec.readString16(in, 15);
        }
        return new Protocol29Packet(id, "UpdateSign", new int[] {x, y, z},
            new double[0], new float[0], lines, false, new byte[0], null);
      }
      case 0x83: {
        int item = in.readShort(), map = in.readShort(), len = in.readUnsignedByte();
        byte[] data = new byte[len];
        in.readFully(data);
        return new Protocol29Packet(id, "MapData", new int[] {item, map, len},
            new double[0], new float[0], new String[0], false, data, null);
      }
      case 0x84:
        return Protocol29Packet.ofInts(id, "TileEntityData",
            in.readInt(), in.readShort(), in.readInt(),
            in.readByte(), in.readInt(), in.readInt(), in.readInt());
      case 0xC8:
        return Protocol29Packet.ofInts(id, "Statistic", in.readInt(), in.readByte());
      case 0xC9: {
        String name = Protocol29Codec.readString16(in, 16);
        boolean online = in.readByte() != 0;
        int ping = in.readShort();
        return new Protocol29Packet(id, "PlayerInfo", new int[] {ping},
            new double[0], new float[0], new String[] {name}, online, new byte[0], null);
      }
      case 0xCA: {
        int inv = in.readBoolean() ? 1 : 0;
        int fly = in.readBoolean() ? 1 : 0;
        int allow = in.readBoolean() ? 1 : 0;
        int cre = in.readBoolean() ? 1 : 0;
        return Protocol29Packet.ofInts(id, "PlayerAbilities", inv, fly, allow, cre);
      }
      case 0xFA: {
        String channel = Protocol29Codec.readString16(in, 16);
        short len = in.readShort();
        byte[] data = new byte[0];
        if (len > 0 && len < 32767) {
          data = new byte[len];
          in.readFully(data);
        }
        return new Protocol29Packet(id, "CustomPayload", new int[] {len},
            new double[0], new float[0], new String[] {channel}, false, data, null);
      }
      case 0xFF:
        return Protocol29Packet.ofStr(id, "KickDisconnect", Protocol29Codec.readString16(in, 256));
      default:
        throw new IOException("unexpected world packet " + String.format("0x%02X", Integer.valueOf(id)));
    }
  }

  private static Protocol29Packet readAnvilChunk(DataInputStream in) throws IOException {
    int cx = in.readInt();
    int cz = in.readInt();
    boolean init = in.readBoolean();
    int pmask = in.readUnsignedShort();
    int amask = in.readUnsignedShort();
    int compLen = in.readInt();
    int unused = in.readInt();
    if (compLen < 0 || compLen > MAX_CHUNK_COMP) {
      throw new IOException("invalid Anvil MapChunk compLen=" + compLen);
    }
    byte[] compressed = new byte[compLen];
    in.readFully(compressed);
    int expected = 2048 * (5 * Integer.bitCount(pmask) + Integer.bitCount(amask))
        + (init ? 256 : 0);
    byte[] inflated = inflateExact(compressed, expected);
    String sha = Protocol29Digest.sha256(inflated);
    return new Protocol29Packet(0x33, "MapChunk",
        new int[] {cx, cz, pmask, amask, unused, inflated.length},
        new double[0], new float[0], new String[] {sha}, init, new byte[0], null);
  }

  private static Protocol29Packet readWindowItems(DataInputStream in) throws IOException {
    int win = in.readByte();
    int count = in.readShort();
    if (count < 0 || count > 256) {
      throw new IOException("invalid WindowItems count=" + count);
    }
    List<Protocol29Packet.ItemSlot> slots = new ArrayList<Protocol29Packet.ItemSlot>(count);
    for (int i = 0; i < count; i++) {
      slots.add(Protocol29Codec.readItemStack(in));
    }
    return new Protocol29Packet(0x68, "WindowItems", new int[] {win, count},
        new double[0], new float[0], new String[0], false, new byte[0], slots);
  }

  static byte[] inflateExact(byte[] compressed, int expected) throws IOException {
    byte[] out = new byte[expected];
    Inflater inflater = new Inflater();
    try {
      inflater.setInput(compressed);
      int pos = 0;
      while (pos < expected && !inflater.finished()) {
        int n = inflater.inflate(out, pos, expected - pos);
        if (n == 0) {
          if (inflater.needsInput() || inflater.needsDictionary()) {
            throw new IOException("truncated Anvil chunk deflate stream at " + pos + "/" + expected);
          }
        }
        pos += n;
      }
      if (pos != expected) {
        throw new IOException("Anvil chunk inflated len " + pos + " != expected " + expected);
      }
      return out;
    } catch (DataFormatException error) {
      throw new IOException("corrupt Anvil chunk zlib payload", error);
    } finally {
      inflater.end();
    }
  }
}
