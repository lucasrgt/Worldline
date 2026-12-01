import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The verification mode of every oracle. {@code full}, the default, runs the official JAR and the
 * RetroMCP recompile twice each and requires every run to agree. {@code fast} runs only the official
 * JAR, once per case, and compares it with the frozen hash, which already carries the full agreement
 * of its freeze. Fast mode only confirms that nothing changed: it never writes evidence, so every
 * freeze, seal, coverage, qualify and ad-hoc command refuses it.
 *
 * <p>{@code WORLDLINE_VERIFY=fast|full} selects the mode; the oracle entry points and the gate turn
 * {@code --fast} into that variable for the processes they start. Any other value fails.
 * {@code WORLDLINE_VERIFY_EVIDENCE=DIR} points a fast server lockstep verify at a copy of its
 * evidence directory (the gate's mutation self-test); full mode refuses it.
 */
final class VerifyMode {
  static final String ENV = "WORLDLINE_VERIFY";
  static final String EVIDENCE_ENV = "WORLDLINE_VERIFY_EVIDENCE";
  static final String MARK = "mode=fast";

  private VerifyMode() {
  }

  static boolean fast() {
    String value = System.getenv(ENV);
    if (value == null || value.isEmpty() || value.equals("full"))
      return false;
    if (value.equals("fast"))
      return true;
    throw new IllegalStateException(ENV + " must be fast or full, not " + value);
  }

  /** Fails in fast mode unless the command only verifies: fast never writes or seals evidence. */
  static void require(boolean verifies, String command) {
    if (fast() && !verifies)
      throw new IllegalStateException(command + " refuses " + ENV + "=fast: fast mode only confirms"
          + " frozen evidence and never writes it; run it in full mode");
  }

  /** The twins to run: both in full mode, only the official JAR in fast mode. */
  static String[] twins(String... full) {
    return fast() ? new String[] {"official"} : full;
  }

  /** Runs of each twin: two in full mode, one in fast mode. */
  static int runs() {
    return fast() ? 1 : 2;
  }

  /** The process count of one case: {@code full} in full mode, one in fast mode. */
  static int count(int full) {
    return fast() ? 1 : full;
  }

  /** The agreement wording of an oracle's result line, marked {@code mode=fast} in fast mode. */
  static String agreement(String full) {
    return fast() ? "1 official process, " + MARK + ", MATCH" : full;
  }

  /** The evidence directory to read: the default, or in fast mode an override for self-tests. */
  static Path evidence(Path standard) {
    String override = System.getenv(EVIDENCE_ENV);
    if (override == null || override.isEmpty())
      return standard;
    if (!fast())
      throw new IllegalStateException(EVIDENCE_ENV + " is only read in fast mode");
    Path directory = Path.of(override).toAbsolutePath().normalize();
    if (!Files.isDirectory(directory))
      throw new IllegalStateException(EVIDENCE_ENV + " is not a directory: " + directory);
    return directory;
  }
}
