import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Protocol-14 wire encoding for LockstepClient: packet framing, item stacks and strings. */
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
