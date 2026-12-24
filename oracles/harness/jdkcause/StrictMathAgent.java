import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Sends the {@code Math} functions whose last bit depends on the JDK to {@code StrictMath}, in every class
 * outside the JDK (cause {@code R6} of the cross-JDK matrix). It only adds two constants to a class and points the
 * method references at them, so it runs on Java 8 and JDK 21 alike.
 */
public final class StrictMathAgent implements ClassFileTransformer {
  private static final Set<String> FUNCTIONS = new HashSet<String>(Arrays.asList("sin", "cos", "tan", "asin", "acos",
      "atan", "atan2", "exp", "log", "log10", "pow"));

  public static void premain(String arguments, Instrumentation instrumentation) {
    instrumentation.addTransformer(new StrictMathAgent());
  }

  @Override
  public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] code) {
    try {
      return loader == null ? null : patch(code);
    } catch (IOException error) {
      throw new IllegalStateException("cannot patch " + name, error);
    }
  }

  static byte[] patch(byte[] code) throws IOException {
    int count = u2(code, 8), position = 10, hits = 0;
    int[] at = new int[count];
    for (int i = 1; i < count; i++) {
      at[i] = position;
      int tag = code[position];
      position += size(code, position);
      if (tag == 5 || tag == 6) // a long or a double takes two entries
        i++;
    }
    byte[] out = code.clone();
    for (int i = 1; i < count; i++)
      if (at[i] != 0 && code[at[i]] == 10 && name(code, at, u2(code, at[i] + 1)).equals("java/lang/Math")
          && FUNCTIONS.contains(name(code, at, u2(code, at[i] + 3)))) {
        out[at[i] + 1] = (byte) (count + 1 >> 8);
        out[at[i] + 2] = (byte) (count + 1);
        hits++;
      }
    if (hits == 0)
      return null;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    DataOutputStream data = new DataOutputStream(bytes);
    data.write(out, 0, 8);
    data.writeShort(count + 2);
    data.write(out, 10, position - 10);
    data.writeByte(1);
    data.writeUTF("java/lang/StrictMath");
    data.writeByte(7);
    data.writeShort(count);
    data.write(out, position, out.length - position);
    return bytes.toByteArray();
  }

  private static int size(byte[] code, int position) throws IOException {
    switch (code[position]) {
      case 1: return 3 + u2(code, position + 1);
      case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: return 5;
      case 5: case 6: return 9;
      case 7: case 8: case 16: case 19: case 20: return 3;
      case 15: return 4;
      default: throw new IOException("unknown constant " + code[position]);
    }
  }

  /** The name a class or name-and-type constant points at. */
  private static String name(byte[] code, int[] at, int index) throws IOException {
    int utf = at[u2(code, at[index] + 1)];
    return new DataInputStream(new ByteArrayInputStream(code, utf + 1, code.length - utf - 1)).readUTF();
  }

  private static int u2(byte[] code, int position) {
    return (code[position] & 255) << 8 | code[position + 1] & 255;
  }
}
