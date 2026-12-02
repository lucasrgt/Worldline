import java.io.DataInputStream;
import java.io.IOException;

/**
 * Protocol 29 decoder for entity, XP orb, head-look, potion effect, and experience packets
 * ({@code 0x14..0x2B}). Delegates unchanged entity IDs to {@link WireDecoderEntities}.
 */
final class WireDecoder29Entities {
  private WireDecoder29Entities() {
  }

  static WireDecoder.Decoded decode(int id, DataInputStream in) throws IOException {
    switch (id) {
      case 0x17: {
        int eid = in.readInt();
        byte type = in.readByte();
        int x = in.readInt(), y = in.readInt(), z = in.readInt(), thrower = in.readInt();
        String th = (type != 73 && thrower > 0) ? "@E(" + thrower + ")" : Integer.toString(thrower);
        String vel = thrower > 0
            ? " vel=(" + in.readShort() + "," + in.readShort() + "," + in.readShort() + ")" : "";
        return WireDecoder.Decoded.of("VehicleSpawn", "entity=@E(" + eid + ") type=" + type
            + " pos=(" + x + "," + y + "," + z + ") thrower=" + th + vel);
      }
      case 0x18: {
        int eid = in.readInt();
        int type = in.readUnsignedByte();
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        byte yaw = in.readByte(), pitch = in.readByte(), headYaw = in.readByte();
        return WireDecoder.Decoded.of("MobSpawn", "entity=@E(" + eid + ") type=" + type
            + " pos=(" + x + "," + y + "," + z + ") rot=(" + yaw + "," + pitch + "," + headYaw
            + ") meta=[" + WireDecoderEntities.readDataWatcher(in) + "]");
      }
      case 0x1A: {
        int eid = in.readInt();
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        short xp = in.readShort();
        return WireDecoder.Decoded.of("EntityExpOrb", "entity=@E(" + eid + ") pos=("
            + x + "," + y + "," + z + ") xp=" + xp);
      }
      case 0x23:
        return WireDecoder.Decoded.of("EntityHeadRotation",
            "entity=@E(" + in.readInt() + ") headYaw=" + in.readByte());
      case 0x29:
        return WireDecoder.Decoded.of("EntityEffect", "entity=@E(" + in.readInt()
            + ") effect=" + in.readByte() + " amp=" + in.readByte()
            + " dur=" + in.readShort());
      case 0x2A:
        return WireDecoder.Decoded.of("RemoveEntityEffect",
            "entity=@E(" + in.readInt() + ") effect=" + in.readByte());
      case 0x2B: {
        float bar = in.readFloat();
        short level = in.readShort();
        short total = in.readShort();
        return WireDecoder.Decoded.of("Experience",
            "bar=" + bar + " level=" + level + " total=" + total);
      }
      default:
        return WireDecoderEntities.decode(id, in);
    }
  }
}
