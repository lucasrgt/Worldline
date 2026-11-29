import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Properties;

/**
 * Freezes the controlled client's tick-by-tick player movement trace (exact IEEE-754 bits of
 * position and motion per tick for a fixed scenario matrix). The trace is published next to the
 * smoke as movement-trace.txt so reimplementations can replay and compare every tick.
 */
public final class ClientMovementEvidence {
  public static final String PREFIX = "WORLDLINE_MOVEMENT_TRACE=";
  public static final String FILE = "movement-trace.txt";

  private ClientMovementEvidence() {
  }

  public static void verify(Path smoke, Properties config, String trace, Path build) throws Exception {
    String sha = sha256(trace);
    String expected = config.getProperty("expected.movement.sha256", "pending").trim();
    if (expected.equals("pending")) {
      if (!Boolean.getBoolean("worldline.client.physics.diagnostic"))
        throw new IllegalStateException("movement trace signature is pending");
      Path out = build.resolve(FILE);
      Files.writeString(out, trace + "\n", StandardCharsets.UTF_8);
      System.out.println("  diagnostic movement sha256: " + sha + " -> " + out);
      return;
    }
    require(expected.equals(sha), "movement trace diverged from frozen sha256: " + sha);
    require(frozen(smoke).equals(trace), "published movement-trace.txt differs from the run");
    System.out.println("  movement trace: " + trace.split("\\|").length + " scenarios, " + sha);
  }

  private static String frozen(Path smoke) throws IOException {
    Path file = smoke.resolve(FILE);
    require(Files.isRegularFile(file), "published movement-trace.txt is missing");
    return Files.readString(file, StandardCharsets.UTF_8).trim();
  }

  private static String sha256(String value) throws Exception {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
