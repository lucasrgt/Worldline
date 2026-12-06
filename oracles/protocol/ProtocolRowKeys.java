import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The input key of each protocol suite row: a SHA-256 over everything that can change the row's result.
 *
 * <p>A key covers the row's own recorded files under {@link #SMOKES}{@code <id>/} and scenario sources under
 * {@link #SCENARIOS}{@code <id>/}, the shared inputs every row runs on, the official server JAR hash its
 * descriptor pins, and the game JDK. The shared inputs are the manifest's
 * {@code vanilla/protocol.producers} (without {@code suite.tsv}, which only lists the rows), the
 * {@link #EXTRA} paths, and every top-level harness source (a gate class-path source in one of
 * {@link HarnessLayout#TOP_LEVEL}) that {@code ExternalConformance.java} reaches by class name in its code
 * (not in comments or strings), transitively. The ledger and receipt classes in
 * {@link #BOOKKEEPING} record results and never produce them, so they stay out. Each file enters as its
 * path and git blob id, so a key computed from the working tree equals the key computed from a commit with
 * the same content.
 */
final class ProtocolRowKeys {
  static final String SUITE = "evidence/b1.7.3/vanilla/protocol/suite.tsv";
  static final String SERVER = "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties";
  static final String SMOKES = "evidence/b1.7.3/vanilla/protocol/smokes/";
  static final String SCENARIOS = "oracles/protocol/scenarios/";
  static final List<String> EXTRA = List.of("oracles/protocol/runners/", "toolchains/",
      "oracles/protocol/adapters/", "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties",
      "games/b1.7.3/artifacts/retromcp-b1.7.3-version.json", "games/b1.7.3/mappings/",
      "gate/architecture/layers.properties");
  static final Set<String> BOOKKEEPING = Set.of("ProtocolQualify", "ProtocolLedger", "ProtocolReceipt",
      "ProtocolRowKeys", "ProtocolLedgerTest", "ObservedHashes", "CaseLedger", "CaseKeys", "CaseRun",
      "CaseEvents", "CaseCache", "CaseStore", "CaseLedgerTest");

  private final CaseKeys tree;

  /** Keys of the working tree when {@code commit} is null, else of that commit's tree. */
  ProtocolRowKeys(Path root, String commit) {
    this.tree = new CaseKeys(root, commit);
  }

  /** The key of one row. Pure: the unit tests pin what changes it. */
  static String key(String row, String shared, String serverSha, String gameJdk,
      SortedMap<String, String> rowFiles) throws Exception {
    StringBuilder text = new StringBuilder("worldline-protocol-row-key 1\nrow " + row + "\nshared " + shared
        + "\nserver " + serverSha + "\ngame.jdk " + gameJdk + "\n");
    rowFiles.forEach((path, blob) -> text.append(path).append(' ').append(blob).append('\n'));
    return HexDigest.sha256Hex(text.toString().getBytes(StandardCharsets.UTF_8));
  }

  /** The digest of a sorted set of files, as path and blob id lines. */
  static String digest(SortedMap<String, String> files) throws Exception {
    return CaseKeys.digest(files);
  }

  /** The key of every row of {@code rows} for {@code gameJdk}. */
  Map<String, String> keys(Collection<String> rows, String gameJdk) throws Exception {
    List<String> shared = sharedPaths();
    List<String> paths = new ArrayList<>(shared);
    paths.add(SMOKES);
    paths.add(SCENARIOS);
    SortedMap<String, String> blobs = tree.blobs(paths);
    String sharedDigest = digest(CaseKeys.under(blobs, shared));
    String server = properties(SERVER).getProperty("expected.sha256", "").trim();
    if (!server.matches("[0-9a-f]{64}")) throw new IllegalStateException(SERVER + " has no expected.sha256");
    Map<String, String> keys = new LinkedHashMap<>();
    for (String row : rows) {
      SortedMap<String, String> own = new TreeMap<>();
      for (String base : List.of(SMOKES, SCENARIOS)) own.putAll(CaseKeys.prefixed(blobs, base + row + "/"));
      if (own.isEmpty()) throw new IllegalStateException("row has no smoke files: " + row);
      keys.put(row, key(row, sharedDigest, server, gameJdk, own));
    }
    return keys;
  }

  private List<String> sharedPaths() throws Exception {
    TreeSet<String> paths = new TreeSet<>(EXTRA);
    for (String producer : properties("evidence/manifest.properties")
        .getProperty("vanilla/protocol.producers", "").split(","))
      if (!producer.isBlank() && !producer.trim().equals(SUITE)) paths.add(producer.trim());
    if (paths.size() == EXTRA.size()) throw new IllegalStateException("manifest names no protocol producers");
    paths.addAll(harnessClosure());
    return List.copyOf(paths);
  }

  /** {@code ExternalConformance.java} and every top-level harness source it reaches by class name. */
  List<String> harnessClosure() throws Exception {
    if (tree.list(List.of("oracles/protocol/ExternalConformance.java"), false).isEmpty())
      throw new IllegalStateException("no ExternalConformance.java");
    return tree.closure(HarnessLayout.TOP_LEVEL, List.of("ExternalConformance"), BOOKKEEPING);
  }

  private Properties properties(String path) throws Exception {
    return tree.properties(path);
  }
}
