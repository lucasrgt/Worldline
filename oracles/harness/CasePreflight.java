import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The static preflight of the ledger-backed lockstep suites, run by the default gate as {@code case-preflight}
 * and by each verify before it starts a JVM: for the vanilla client (headless and connect) and server
 * lockstep entries of both games, every evidence script has its frozen hash and every case key computes.
 * It lists every bad case and starts nothing.
 */
final class CasePreflight {
  private CasePreflight() {
  }

  public static void main(String[] arguments) {
    try {
      if (arguments.length != 0) throw new IllegalArgumentException("usage: CasePreflight");
      Path root = Path.of("").toAbsolutePath().normalize();
      long started = System.nanoTime();
      List<String> client = ManifestCaseKeys.clientClosure(root), server = ManifestCaseKeys.serverClosure(root);
      int count = 0;
      for (String entry : List.of("vanilla/client-simulation", "1.2.5/vanilla/client-simulation",
          "vanilla/server-simulation", "1.2.5/vanilla/server-simulation")) {
        ManifestCaseKeys keys = new ManifestCaseKeys(root, entry);
        Path directory = root.resolve(keys.pin()).getParent();
        List<ManifestCaseKeys.Case> cases = new ArrayList<>(ManifestCaseKeys.scripts(root, directory, ""));
        if (Files.isDirectory(directory.resolve("connect")))
          cases.addAll(ManifestCaseKeys.scripts(root, directory.resolve("connect"), "connect/"));
        Map<String, String> frozen = new LinkedHashMap<>();
        for (ManifestCaseKeys.Case item : cases) {
          Path sha = root.resolve(item.stems().get(0) + ".sha256");
          if (Files.isRegularFile(sha)) frozen.put(item.id(), Files.readString(sha).trim());
        }
        keys.requirePreflight(cases, entry.contains("client") ? client : server, frozen);
        count += cases.size();
      }
      System.out.println("case preflight: " + count + " lockstep cases have frozen hashes and keys ("
          + (System.nanoTime() - started) / 1_000_000 + " ms)");
    } catch (Exception error) {
      System.err.println("case preflight failed: " + error.getMessage());
      System.exit(1);
    }
  }
}
