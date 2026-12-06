import java.io.DataInputStream;
import java.io.IOException;

/**
 * Protocol 14 decoder for entity packets ({@code 0x14..0x28}) and {@code DataWatcher} metadata.
 */
final class WireDecoderEntities {
  private WireDecoderEntities() {
  }

  static WireDecoder.Decoded decode(int id, DataInputStream in) throws IOException {
    switch (id) {
      case 0x14: {
        int eid = in.readInt();
        String name = WireDecoder.readString16(in, 16);
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        byte rot = in.readByte(), pitch = in.readByte();
        short item = in.readShort();
        return WireDecoder.Decoded.of("NamedEntitySpawn", "entity=@E(" + eid + ") name="
            + WirePacket.escapeString(name) + " pos=(" + x + "," + y + "," + z + ") rot=("
            + rot + "," + pitch + ") item=" + item);
      }
      case 0x15: {
        int eid = in.readInt();
        short item = in.readShort();
        byte count = in.readByte();
        short dmg = in.readShort();
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        byte rot = in.readByte(), pitch = in.readByte(), roll = in.readByte();
        return WireDecoder.Decoded.of("PickupSpawn", "entity=@E(" + eid + ") item=" + item + ":"
            + count + ":" + dmg + " pos=(" + x + "," + y + "," + z + ") vel=(" + rot + "," + pitch
            + "," + roll + ")");
      }
      case 0x16:
        return WireDecoder.Decoded.of("Collect",
            "collected=@E(" + in.readInt() + ") collector=@E(" + in.readInt() + ")");
      case 0x17: {
        int eid = in.readInt();
        byte type = in.readByte();
        int x = in.readInt(), y = in.readInt(), z = in.readInt(), thrower = in.readInt();
        String th = thrower > 0 ? "@E(" + thrower + ")" : Integer.toString(thrower);
        String vel = thrower > 0
            ? " vel=(" + in.readShort() + "," + in.readShort() + "," + in.readShort() + ")" : "";
        return WireDecoder.Decoded.of("VehicleSpawn", "entity=@E(" + eid + ") type=" + type
            + " pos=(" + x + "," + y + "," + z + ") thrower=" + th + vel);
      }
      case 0x18: {
        int eid = in.readInt();
        byte type = in.readByte();
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        byte yaw = in.readByte(), pitch = in.readByte();
        return WireDecoder.Decoded.of("MobSpawn", "entity=@E(" + eid + ") type=" + (type & 0xFF)
            + " pos=(" + x + "," + y + "," + z + ") rot=(" + yaw + "," + pitch + ") meta=["
            + readDataWatcher(in) + "]");
      }
      case 0x19: {
        int eid = in.readInt();
        String title = WireDecoder.readString16(in, 13);
        int x = in.readInt(), y = in.readInt(), z = in.readInt(), dir = in.readInt();
        return WireDecoder.Decoded.of("EntityPainting", "entity=@E(" + eid + ") title="
            + WirePacket.escapeString(title) + " pos=(" + x + "," + y + "," + z + ") dir=" + dir);
      }
      case 0x1B:
        return WireDecoder.Decoded.of("Position", "strafe=" + in.readFloat() + " fwd="
            + in.readFloat() + " pitch=" + in.readFloat() + " yaw=" + in.readFloat()
            + " sneak=" + in.readBoolean() + " jump=" + in.readBoolean());
      case 0x1C:
        return WireDecoder.Decoded.of("EntityVelocity", "entity=@E(" + in.readInt() + ") vel=("
            + in.readShort() + "," + in.readShort() + "," + in.readShort() + ")");
      case 0x1D:
        return WireDecoder.Decoded.of("DestroyEntity", "entity=@E(" + in.readInt() + ")");
      case 0x1E:
        return WireDecoder.Decoded.of("Entity", "entity=@E(" + in.readInt() + ")");
      case 0x1F:
        return WireDecoder.Decoded.of("RelEntityMove", "entity=@E(" + in.readInt() + ") d=("
            + in.readByte() + "," + in.readByte() + "," + in.readByte() + ")");
      case 0x20:
        return WireDecoder.Decoded.of("EntityLook",
            "entity=@E(" + in.readInt() + ") rot=(" + in.readByte() + "," + in.readByte() + ")");
      case 0x21:
        return WireDecoder.Decoded.of("RelEntityMoveLook", "entity=@E(" + in.readInt() + ") d=("
            + in.readByte() + "," + in.readByte() + "," + in.readByte() + ") rot=("
            + in.readByte() + "," + in.readByte() + ")");
      case 0x22:
        return WireDecoder.Decoded.of("EntityTeleport", "entity=@E(" + in.readInt() + ") pos=("
            + in.readInt() + "," + in.readInt() + "," + in.readInt() + ") rot=("
            + in.readByte() + "," + in.readByte() + ")");
      case 0x26:
        return WireDecoder.Decoded.of("EntityStatus",
            "entity=@E(" + in.readInt() + ") status=" + in.readByte());
      case 0x27: {
        int eid = in.readInt(), vid = in.readInt();
        String v = vid == -1 ? "-1" : "@E(" + vid + ")";
        return WireDecoder.Decoded.of("AttachEntity", "entity=@E(" + eid + ") vehicle=" + v);
      }
      case 0x28:
        return WireDecoder.Decoded.of("EntityMetadata",
            "entity=@E(" + in.readInt() + ") meta=[" + readDataWatcher(in) + "]");
      default:
        throw new IOException("unhandled entity packet " + WirePacket.hexId(id));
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
        case 0:
          sb.append(in.readByte());
          break;
        case 1:
          sb.append(in.readShort());
          break;
        case 2:
          sb.append(in.readInt());
          break;
        case 3:
          sb.append(in.readFloat());
          break;
        case 4:
          sb.append(WirePacket.escapeString(WireDecoder.readString16(in, 64)));
          break;
        case 5:
          sb.append(in.readShort()).append(':').append(in.readByte()).append(':')
              .append(in.readShort());
          break;
        case 6:
          sb.append('(').append(in.readInt()).append(',').append(in.readInt()).append(',')
              .append(in.readInt()).append(')');
          break;
        default:
          throw new IOException("invalid DataWatcher type " + type);
      }
    }
  }
}
