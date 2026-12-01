import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.GZIPOutputStream;

/** Protocol 29 C2S packet writers, raw/fragmented 0xFA framing, and GZIP ItemStack NBT encoder. */
final class Protocol29WireWrite {
  private Protocol29WireWrite() {
  }

  static void writeString16(DataOutputStream out, String value) throws IOException {
    out.writeShort(value.length());
    out.writeChars(value);
  }

  static void writeItemStack(DataOutputStream out, Protocol29Packet.ItemSlot item) throws IOException {
    if (item == null || item.isEmpty()) {
      out.writeShort(-1);
      return;
    }
    out.writeShort(item.itemId);
    out.writeByte(item.count);
    out.writeShort(item.damage);
    if (Protocol29Codec.isDamageableItem(item.itemId)) {
      if (item.nbtGzip == null) {
        out.writeShort(-1);
      } else {
        out.writeShort(item.nbtGzip.length);
        out.write(item.nbtGzip);
      }
    }
  }

  static void sendKeepAlive(DataOutputStream out, int id) throws IOException {
    out.writeByte(0x00);
    out.writeInt(id);
    out.flush();
  }

  static void sendHandshake(DataOutputStream out, String userHost) throws IOException {
    out.writeByte(0x02);
    writeString16(out, userHost);
    out.flush();
  }

  static void sendLogin(DataOutputStream out, int protocol, String user, String levelType,
      int serverMode, int dim, int diff, int height, int maxPlayers) throws IOException {
    out.writeByte(0x01);
    out.writeInt(protocol);
    writeString16(out, user);
    writeString16(out, levelType);
    out.writeInt(serverMode);
    out.writeInt(dim);
    out.writeByte(diff);
    out.writeByte(height);
    out.writeByte(maxPlayers);
    out.flush();
  }

  static void sendChat(DataOutputStream out, String message) throws IOException {
    out.writeByte(0x03);
    writeString16(out, message);
    out.flush();
  }

  static void sendUseEntity(DataOutputStream out, int userEid, int targetEid, int leftClick)
      throws IOException {
    out.writeByte(0x07);
    out.writeInt(userEid);
    out.writeInt(targetEid);
    out.writeByte(leftClick);
    out.flush();
  }

  static void sendFlying(DataOutputStream out, boolean onGround) throws IOException {
    out.writeByte(0x0A);
    out.writeByte(onGround ? 1 : 0);
    out.flush();
  }

  static void sendPositionLook(DataOutputStream out, double x, double y, double stance, double z,
      float yaw, float pitch, boolean onGround) throws IOException {
    out.writeByte(0x0D);
    out.writeDouble(x);
    out.writeDouble(y);
    out.writeDouble(stance);
    out.writeDouble(z);
    out.writeFloat(yaw);
    out.writeFloat(pitch);
    out.writeByte(onGround ? 1 : 0);
    out.flush();
  }

  static void sendBlockDig(DataOutputStream out, int status, int x, int y, int z, int face)
      throws IOException {
    out.writeByte(0x0E);
    out.writeByte(status);
    out.writeInt(x);
    out.writeByte(y);
    out.writeInt(z);
    out.writeByte(face);
    out.flush();
  }

  static void sendPlace(DataOutputStream out, int x, int y, int z, int dir,
      Protocol29Packet.ItemSlot item) throws IOException {
    out.writeByte(0x0F);
    out.writeInt(x);
    out.writeByte(y);
    out.writeInt(z);
    out.writeByte(dir);
    writeItemStack(out, item);
    out.flush();
  }

  static void sendHeldItem(DataOutputStream out, int slot) throws IOException {
    out.writeByte(0x10);
    out.writeShort(slot);
    out.flush();
  }

  static void sendEntityAction(DataOutputStream out, int eid, int action) throws IOException {
    out.writeByte(0x13);
    out.writeInt(eid);
    out.writeByte(action);
    out.flush();
  }

  static void sendCloseWindow(DataOutputStream out, int winId) throws IOException {
    out.writeByte(0x65);
    out.writeByte(winId);
    out.flush();
  }

  static void sendWindowClick(DataOutputStream out, int winId, int slot, int btn, int action,
      boolean shift, Protocol29Packet.ItemSlot item) throws IOException {
    out.writeByte(0x66);
    out.writeByte(winId);
    out.writeShort(slot);
    out.writeByte(btn);
    out.writeShort(action);
    out.writeBoolean(shift);
    writeItemStack(out, item);
    out.flush();
  }

  static void sendTransaction(DataOutputStream out, int winId, int action, boolean accepted)
      throws IOException {
    out.writeByte(0x6A);
    out.writeByte(winId);
    out.writeShort(action);
    out.writeByte(accepted ? 1 : 0);
    out.flush();
  }

  static void sendCreativeSetSlot(DataOutputStream out, int slot, Protocol29Packet.ItemSlot item)
      throws IOException {
    out.writeByte(0x6B);
    out.writeShort(slot);
    writeItemStack(out, item);
    out.flush();
  }

  static void sendUpdateSign(DataOutputStream out, int x, int y, int z, String[] lines)
      throws IOException {
    out.writeByte(0x82);
    out.writeInt(x);
    out.writeShort(y);
    out.writeInt(z);
    for (int i = 0; i < 4; i++) {
      writeString16(out, lines[i]);
    }
    out.flush();
  }

  static void sendCustomPayload(DataOutputStream out, String channel, int declaredLen, byte[] data)
      throws IOException {
    out.writeByte(0xFA);
    writeString16(out, channel);
    out.writeShort(declaredLen);
    if (data != null && data.length > 0) {
      out.write(data);
    }
    out.flush();
  }

  static byte[] encodeCustomPayloadFrame(String channel, int declaredLen, byte[] data)
      throws IOException {
    ByteArrayOutputStream baos = new ByteArrayOutputStream(64 + (data == null ? 0 : data.length));
    DataOutputStream dos = new DataOutputStream(baos);
    dos.writeByte(0xFA);
    writeString16(dos, channel);
    dos.writeShort(declaredLen);
    if (data != null && data.length > 0) {
      dos.write(data);
    }
    dos.flush();
    return baos.toByteArray();
  }

  static void writeFragmented(OutputStream rawOut, byte[] frame, int[] cuts) throws IOException {
    int pos = 0;
    for (int cut : cuts) {
      int end = Math.min(frame.length, cut);
      if (end > pos) {
        rawOut.write(frame, pos, end - pos);
        rawOut.flush();
        pos = end;
      }
    }
    if (pos < frame.length) {
      rawOut.write(frame, pos, frame.length - pos);
      rawOut.flush();
    }
  }

  static void sendServerPing(DataOutputStream out) throws IOException {
    out.writeByte(0xFE);
    out.flush();
  }

  static void sendDisconnect(DataOutputStream out, String reason) throws IOException {
    out.writeByte(0xFF);
    writeString16(out, reason);
    out.flush();
  }

  /** Builds a GZIP-compressed 1.2.5 {@code tag} compound containing one enchantment entry. */
  static Protocol29Packet.ItemSlot enchantedItem(int itemId, int count, int dmg,
      int enchId, int enchLvl) throws IOException {
    ByteArrayOutputStream rawBuf = new ByteArrayOutputStream();
    DataOutputStream nbt = new DataOutputStream(rawBuf);
    nbt.writeByte(10); // TAG_Compound root
    nbt.writeUTF("tag");
    nbt.writeByte(9); // TAG_List "ench"
    nbt.writeUTF("ench");
    nbt.writeByte(10); // element type TAG_Compound
    nbt.writeInt(1); // 1 enchantment
    nbt.writeByte(2); // TAG_Short "lvl" (HashMap bucket order before "id")
    nbt.writeUTF("lvl");
    nbt.writeShort(enchLvl);
    nbt.writeByte(2); // TAG_Short "id"
    nbt.writeUTF("id");
    nbt.writeShort(enchId);
    nbt.writeByte(0); // end compound element
    nbt.writeByte(0); // end root compound
    nbt.flush();
    byte[] raw = rawBuf.toByteArray();
    ByteArrayOutputStream gzBuf = new ByteArrayOutputStream();
    try (GZIPOutputStream gz = new GZIPOutputStream(gzBuf)) {
      gz.write(raw);
    }
    return new Protocol29Packet.ItemSlot(itemId, count, dmg, raw.length,
        Protocol29Digest.sha256(raw), gzBuf.toByteArray());
  }

  static Protocol29Packet.ItemSlot plainItem(int itemId, int count, int dmg) {
    return new Protocol29Packet.ItemSlot(itemId, count, dmg, -1, "", null);
  }
}
