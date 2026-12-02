import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

/**
 * Line-oriented trace writer that hashes exactly the bytes it writes ("\n" line endings).
 *
 * <p>The runner chooses, per process, what happens to the bytes besides the hash:
 * {@code LOCKSTEP_TRACE_MODE=hash} writes no file (the hash is still printed), and
 * {@code LOCKSTEP_TRACE_REFERENCE=FILE} compares every line with that file as it is produced and
 * halts the JVM at the first difference, printing {@code LOCKSTEP_TRACE_MISMATCH}. Neither changes a
 * byte of the trace or its hash.
 */
final class LockstepTrace implements AutoCloseable {
  static final String MAGIC = "lockstep-trace 1", MAGIC_2 = "lockstep-trace 2",
      MAGIC_3 = "lockstep-trace 3", MAGIC_4 = "lockstep-trace 4";
  private final BufferedWriter out;
  private final BufferedReader reference;
  private final MessageDigest digest = HexDigest.sha256();
  private long lines;

  LockstepTrace(Path file, int version) throws IOException {
    out = "hash".equals(System.getenv("LOCKSTEP_TRACE_MODE")) ? null
        : Files.newBufferedWriter(file, StandardCharsets.UTF_8);
    String expected = System.getenv("LOCKSTEP_TRACE_REFERENCE");
    reference = expected == null || expected.isEmpty() ? null
        : Files.newBufferedReader(java.nio.file.Paths.get(expected), StandardCharsets.UTF_8);
    line(version == 1 ? MAGIC : version == 2 ? MAGIC_2 : version == 3 ? MAGIC_3 : MAGIC_4);
  }

  void line(String text) {
    byte[] bytes = (text + "\n").getBytes(StandardCharsets.UTF_8);
    digest.update(bytes);
    lines++;
    try {
      if (reference != null) {
        String expected = reference.readLine();
        if (!text.equals(expected))
          mismatch(expected, text);
      }
      if (out != null) {
        out.write(text);
        out.write('\n');
      }
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  /** Writes the closing line and returns the SHA-256 of the complete file. */
  String finish() throws IOException {
    line("end " + (lines + 1));
    if (reference != null && reference.readLine() != null)
      mismatch("(more lines)", "(end of trace)");
    close();
    return HexDigest.hex(digest.digest());
  }

  /** Stops the run at once: nothing after the first difference can match the reference. */
  private void mismatch(String expected, String actual) {
    System.out.println("LOCKSTEP_TRACE_MISMATCH line " + lines + ": expected " + expected + " | actual " + actual);
    System.out.flush();
    Runtime.getRuntime().halt(3);
  }

  @Override
  public void close() throws IOException {
    if (out != null)
      out.close();
    if (reference != null)
      reference.close();
  }
}
