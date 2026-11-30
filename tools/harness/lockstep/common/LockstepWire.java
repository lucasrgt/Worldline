import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Wire encoding for LockstepClient (Protocol 14 and Protocol 29): packets, stacks and strings. */
final class LockstepWire {
  private LockstepWire() {
  }

  interface Body {
    void write(DataOutputStream out) throws IOException;
  }

  /** One client-to-server wire packet: the id byte, then the body. */
  static byte[] packet(int id, Body body) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      out.write(id);
      body.write(out);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
    return bytes.toByteArray();
  }

  static void stack(DataOutputStream out, int[] stack) throws IOException {
    if (stack == null) {
      out.writeShort(-1);
      return;
    }
    out.writeShort(stack[0]);
    out.writeByte(stack[1]);
    out.writeShort(stack[2]);
  }

  static void stackFor(DataOutputStream out, int protocol, int[] stack, byte[] nbt) throws IOException {
    stackFor(out, protocol, stack, nbt, LockstepWire::hasNbt29);
  }

  static void stackFor(DataOutputStream out, int protocol, int[] stack, byte[] nbt,
      java.util.function.IntPredicate hasNbt) throws IOException {
    if (protocol == 29)
      stack29(out, stack, nbt, hasNbt);
    else
      stack(out, stack);
  }

  static void login(DataOutputStream out, int protocol, String name) throws IOException {
    login(out, protocol, name, false);
  }

  static void login(DataOutputStream out, int protocol, String name, boolean forge125) throws IOException {
    if (protocol == 29) {
      login29(out, name, forge125);
      return;
    }
    out.writeInt(protocol);
    string(out, name);
    out.writeLong(0L);
    out.writeByte(0);
  }

  static int[] readLogin(DataInputStream in, int protocol) throws IOException {
    if (protocol == 29)
      return readLogin29(in);
    int entityId = in.readInt();
    in.skipBytes(in.readShort() * 2);
    in.readLong();
    return new int[] {entityId, in.readByte()};
  }

  static void respawn(DataOutputStream out, int protocol, int dimension) throws IOException {
    if (protocol == 29)
      respawn29(out, dimension);
    else
      out.writeByte(dimension);
  }

  /** Protocol 29 Packet.writeItemStack: adds conditional GZIP NBT for damageable/shareTag items. */
  static void stack29(DataOutputStream out, int[] stack, byte[] nbt) throws IOException {
    stack29(out, stack, nbt, LockstepWire::hasNbt29);
  }

  static void stack29(DataOutputStream out, int[] stack, byte[] nbt,
      java.util.function.IntPredicate hasNbt) throws IOException {
    if (stack == null) {
      out.writeShort(-1);
      return;
    }
    out.writeShort(stack[0]);
    out.writeByte(stack[1]);
    out.writeShort(stack[2]);
    if (hasNbt.test(stack[0])) {
      if (nbt == null) {
        out.writeShort(-1);
      } else {
        out.writeShort(nbt.length);
        out.write(nbt);
      }
    }
  }

  /** The 49 vanilla 1.2.5 damageable items that carry a conditional NBT length in Protocol 29. */
  static boolean hasNbt29(int id) {
    return id >= 256 && id <= 259 || id == 261 || id >= 267 && id <= 279 || id >= 283 && id <= 286
        || id >= 290 && id <= 294 || id >= 298 && id <= 317 || id == 346 || id == 359;
  }

  /** Protocol 29 Packet1Login (C2S); Forge 1.2.5 requires serverMode=68066119. */
  static void login29(DataOutputStream out, String name) throws IOException {
    login29(out, name, false);
  }

  static void login29(DataOutputStream out, String name, boolean forge125) throws IOException {
    out.writeInt(29);
    string(out, name);
    string(out, "");
    out.writeInt(forge125 ? LockstepForgeClient.FORGE_LOGIN_MAGIC : 0);
    out.writeInt(0);
    out.writeByte(0);
    out.writeByte(0);
    out.writeByte(0);
  }

  /** Protocol 29 Packet1Login (S2C): returns {entityId, dimension}. */
  static int[] readLogin29(DataInputStream in) throws IOException {
    int entityId = in.readInt();
    in.skipBytes(in.readShort() * 2);
    in.skipBytes(in.readShort() * 2);
    in.readInt();
    int dimension = in.readInt();
    in.skipBytes(3);
    return new int[] {entityId, dimension};
  }

  /** Protocol 29 Packet9Respawn (C2S). */
  static void respawn29(DataOutputStream out, int dimension) throws IOException {
    out.writeInt(dimension);
    out.writeByte(0);
    out.writeByte(0);
    out.writeShort(256);
    string(out, "");
  }

  /** Packet.writeString: UTF-16 length then chars. */
  static void string(DataOutputStream out, String value) throws IOException {
    out.writeShort(value.length());
    out.writeChars(value);
  }

  static String readString(DataInputStream in) throws IOException {
    int length = in.readShort();
    StringBuilder text = new StringBuilder();
    for (int index = 0; index < length; index++)
      text.append(in.readChar());
    return text.toString();
  }
}
