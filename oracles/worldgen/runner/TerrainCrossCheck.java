import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Compares the terrain oracle's zero-tick seed 17320110707 Overworld output against the existing
 * frozen m111-fixed-seed-terrain and m121-fixed-seed-region smoke expectations.
 */
final class TerrainCrossCheck {
  private TerrainCrossCheck() {
  }

  static void verify(Path root, Path twinLog) throws IOException {
    String m111Line = null, m121Line = null;
    for (String line : Files.readAllLines(twinLog, StandardCharsets.UTF_8)) {
      if (line.startsWith("M111_METRIC="))
        m111Line = line.substring("M111_METRIC=".length());
      if (line.startsWith("M121_METRIC="))
        m121Line = line.substring("M121_METRIC=".length());
    }
    TerrainProcess.require(m111Line != null && m121Line != null,
        "missing M111/M121 metrics in " + twinLog);
    checkM111(root, m111Line);
    checkM121(root, m121Line);
  }

  private static void checkM111(Path root, String actual) throws IOException {
    Properties props = loadProps(root
            .resolve("evidence/b1.7.3/vanilla/protocol/smokes/m111-fixed-seed-terrain/smoke.properties"));
    String expected = "nonair=" + props.getProperty("expected.nonair")
        + ",solid=" + props.getProperty("expected.solid")
        + ",terrain=" + props.getProperty("expected.terrain.sha256")
        + ",surface=" + props.getProperty("expected.surface.sha256");
    boolean match = expected.equals(actual);
    System.out.println("  m111 cross-check (chunk 0,0): " + (match ? "EXACT MATCH" : "DIFFERS"));
    System.out.println("    expected: " + expected);
    System.out.println("    actual:   " + actual);
    TerrainProcess.require(match, "m111 cross-check failed");
  }

  private static void checkM121(Path root, String actual) throws IOException {
    Properties props = loadProps(root
            .resolve("evidence/b1.7.3/vanilla/protocol/smokes/m121-fixed-seed-region/smoke.properties"));
    String region = props.getProperty("expected.region");
    String expected = region.substring(region.indexOf("solid="));
    boolean match = expected.equals(actual);
    System.out.println("  m121 cross-check (region -1..1): "
        + (match ? "EXACT MATCH" : "DIFFERS"));
    System.out.println("    expected: " + expected);
    System.out.println("    actual:   " + actual);
    TerrainProcess.require(match, "m121 cross-check failed");
  }

  private static Properties loadProps(Path path) throws IOException {
    Properties props = new Properties();
    try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
      props.load(reader);
    }
    return props;
  }
}
