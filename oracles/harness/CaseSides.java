import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Side-under-test runs for twin oracles: when only one twin's inputs changed since a case last passed, replay
 * only that twin, twice, against the frozen hash instead of all four processes. The frozen hash is the agreed
 * output of both twins, so the side whose inputs are unchanged is represented by it.
 *
 * <p>Each side has a key: the case key without the paths that only the other side reads
 * ({@link #officialOnly} and {@link #mappedOnly}). A full PASS records both side keys in
 * {@code ledger-sides.tsv} beside the case ledger as {@code CASE@official} and {@code CASE@mapped}; a side
 * run records its own side. An attempt then runs only {@code mapped} when the official key still holds a
 * PASS, only {@code official} when the mapped key does, and both otherwise. Retries always run both.
 * {@code WORLDLINE_SIDE_UNDER_TEST=1} turns it on; off, every attempt runs both twins.
 */
final class CaseSides {
  static final String ENV = "WORLDLINE_SIDE_UNDER_TEST";
  private final CaseLedger ledger;
  private final Map<String, String> official, mapped;
  private final String commit, gameJdk;

  CaseSides(Path caseLedger, Map<String, String> official, Map<String, String> mapped, String commit, String gameJdk)
      throws IOException {
    this.ledger = CaseLedger.load(caseLedger.resolveSibling("ledger-sides.tsv"), "side", List.of(
        "# Side keys of each case's last pass: CASE@official and CASE@mapped (CaseSides)."));
    this.official = official;
    this.mapped = mapped;
    this.commit = commit;
    this.gameJdk = gameJdk;
  }

  static boolean enabled() {
    return "1".equals(System.getenv(ENV));
  }

  /** Paths only the official twin reads, for an entry's domain. */
  static List<String> officialOnly(String entry) {
    return entry.endsWith("/server-simulation") ? List.of("oracles/server-simulation/official/",
        "oracles/server-simulation/official125/") : List.of();
  }

  /** Paths only the mapped (RetroMCP recompile) twin reads, for an entry's domain. */
  static List<String> mappedOnly(String entry) {
    List<String> paths = new ArrayList<>(List.of("games/b1.7.3/artifacts/retromcp-b1.7.3-version.json",
        "games/1.2.5/artifacts/retromcp-1.2.5-version.json"));
    if (entry.endsWith("/server-simulation"))
      paths.addAll(List.of("oracles/server-simulation/mapped/", "oracles/server-simulation/mapped125/"));
    return paths;
  }

  /** The twins the first attempt of {@code id} runs: {@code mapped}, {@code official}, or null for both. */
  String plan(String id) {
    boolean officialHolds = holds(id + "@official", official.get(id));
    boolean mappedHolds = holds(id + "@mapped", mapped.get(id));
    if (officialHolds && !mappedHolds) return "mapped";
    if (mappedHolds && !officialHolds) return "official";
    return null;
  }

  private boolean holds(String side, String key) {
    return key != null && !CaseLedger.needsRun(ledger.get(side), key, false);
  }

  /** Records the side keys a passing attempt proved: both after a full run, else the side that ran. */
  void passed(String id, String side) throws IOException {
    if (side == null || side.equals("official")) record(id + "@official", official.get(id));
    if (side == null || side.equals("mapped")) record(id + "@mapped", mapped.get(id));
  }

  private void record(String side, String key) throws IOException {
    if (key != null)
      ledger.record(new CaseLedger.Entry(side, CaseLedger.PASS, key, commit, gameJdk, CaseLedger.now(),
          CaseLedger.PASS, ""));
  }
}
