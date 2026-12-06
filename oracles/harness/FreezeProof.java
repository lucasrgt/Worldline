import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Which frozen cases of an evidence entry already carry a valid 4/4 proof, so that a freeze may confirm
 * them on the official JAR once instead of running both twins twice again.
 *
 * <p>The twins only differ in how the game classes were made: the official JAR, or the RetroMCP decompile
 * recompiled. Their agreement proves the case deterministic and the decompile faithful. That proof stays
 * valid while the case's script, the pinned toolchain ({@code artifacts/}: game JARs, RetroMCP, patched
 * Fernflower, mappings), the mapped twin's sources and both JDKs stay the same: the harness JDK, which
 * hashes and compiles the mapped twin, and the game JDK the twins run on (toolchains/artifacts/game-jdk
 * .properties, WORLDLINE_TWIN_JAVA). A case keeps its proof when a full receipt of its entry
 * ({@code mode=full}, {@code 4/4 MATCH}, the running harness JDK, the running game JDK, a commit in HEAD's
 * history) lists it with its current frozen hash and none of those paths changed since that commit. Its
 * official run must then reproduce the frozen hash. Every other case, and every case when
 * {@code WORLDLINE_FREEZE_FULL=1}, runs the full 4/4. A receipt names each confirmed case with the
 * commit of its 4/4 run ({@code confirmed.NAME}), so proofs chain across freezes.
 */
final class FreezeProof {
  static final FreezeProof NONE = new FreezeProof(Path.of("."), List.of());
  private final Path root;
  private final List<String> toolchain;
  private final Map<String, String[]> proven = new HashMap<>(); // case -> {sha256, commit of its 4/4 run}
  private final Map<String, Boolean> unchanged = new java.util.concurrent.ConcurrentHashMap<>();

  private FreezeProof(Path root, List<String> toolchain) {
    this.root = root;
    this.toolchain = toolchain;
  }

  /**
   * Reads the full verify and freeze receipts in {@code receipts}; toolchain paths are repository-relative and
   * {@code gameJdk} is the version of the twin JVM (TwinJava.version).
   */
  static FreezeProof load(Path root, Path receipts, List<String> toolchain, String gameJdk) throws Exception {
    return load(root, receipts, toolchain, "", "4/4 MATCH", gameJdk);
  }

  /**
   * As above, for the receipts {@code PREFIXverify} and {@code PREFIXfreeze} (a mode such as
   * {@code connect-} shares the directory) whose result starts with {@code agreement}.
   */
  static FreezeProof load(Path root, Path receipts, List<String> toolchain, String prefix, String agreement,
      String gameJdk) throws Exception {
    FreezeProof proof = new FreezeProof(root, toolchain);
    if ("1".equals(System.getenv("WORLDLINE_FREEZE_FULL")) || !Files.isDirectory(receipts))
      return proof;
    List<Path> files;
    try (Stream<Path> listing = Files.list(receipts)) {
      files = listing.filter(path -> List.of(prefix + "verify.properties", prefix + "freeze.properties")
          .contains(path.getFileName().toString())).sorted().toList();
    }
    for (Path file : files) {
      Properties receipt = new Properties();
      try (InputStream in = Files.newInputStream(file)) {
        receipt.load(in);
      }
      String commit = receipt.getProperty("commit", "");
      if (!"full".equals(receipt.getProperty("mode")) || !receipt.getProperty("result", "").startsWith(agreement)
          || !System.getProperty("java.runtime.version").equals(receipt.getProperty("jdk"))
          || !GameJdk.normalize(gameJdk).equals(GameJdk.receiptJdk(receipt))
          || !commit.matches("[0-9a-f]{40}") || !proof.ancestor(commit))
        continue;
      for (String key : receipt.stringPropertyNames())
        if (key.startsWith("case.")) {
          String name = key.substring(5), base = receipt.getProperty("confirmed." + name, commit);
          if (base.matches("[0-9a-f]{40}") && proof.ancestor(base))
            proof.proven.putIfAbsent(name, new String[] {receipt.getProperty(key).trim(), base});
        }
    }
    return proof;
  }

  /** The commit of the 4/4 run that still proves {@code name} at {@code frozen}, or null to run it 4/4. */
  String base(String name, String frozen, Path script) throws Exception {
    String[] entry = proven.get(name);
    if (entry == null || frozen == null || !entry[0].equals(frozen))
      return null;
    List<String> paths = new ArrayList<>(toolchain);
    paths.add(root.relativize(script.toAbsolutePath().normalize()).toString());
    String key = entry[1] + " " + String.join(" ", paths);
    Boolean same = unchanged.get(key);
    if (same == null) {
      List<String> command = new ArrayList<>(List.of("git", "diff", "--quiet", entry[1], "--"));
      command.addAll(paths); // against the working tree, so uncommitted edits count as changes
      same = run(command) == 0;
      unchanged.put(key, same);
    }
    return same ? entry[1] : null;
  }

  private boolean ancestor(String commit) throws IOException, InterruptedException {
    return run(List.of("git", "merge-base", "--is-ancestor", commit, "HEAD")) == 0;
  }

  private int run(List<String> command) throws IOException, InterruptedException {
    ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD);
    builder.environment().keySet().removeIf(name -> name.startsWith("GIT_")); // a hook's GIT_DIR is not ours
    Process process = builder.start();
    return process.waitFor();
  }
}
