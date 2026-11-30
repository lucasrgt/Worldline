import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

/** Line-oriented trace writer that hashes exactly the bytes it writes ("\n" line endings). */
final class LockstepTrace implements AutoCloseable {
  static final String MAGIC = "lockstep-trace 1", MAGIC_2 = "lockstep-trace 2",
      MAGIC_3 = "lockstep-trace 3", MAGIC_4 = "lockstep-trace 4";
  private final BufferedWriter out;
  private final MessageDigest digest = HexDigest.sha256();
  private long lines;

  LockstepTrace(Path file, int version) throws IOException {
    out = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
    line(version == 1 ? MAGIC : version == 2 ? MAGIC_2 : version == 3 ? MAGIC_3 : MAGIC_4);
  }

  void line(String text) {
    byte[] bytes = (text + "\n").getBytes(StandardCharsets.UTF_8);
    digest.update(bytes);
    lines++;
    try {
      out.write(text);
      out.write('\n');
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  /** Writes the closing line and returns the SHA-256 of the complete file. */
  String finish() throws IOException {
    line("end " + (lines + 1));
    out.close();
    return HexDigest.hex(digest.digest());
  }

  @Override
  public void close() throws IOException {
    out.close();
  }
}
