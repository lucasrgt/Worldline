import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * Receipts of full verifies, freezes and reseals: {@code receipts/COMMAND.properties} beside an
 * entry's PIN. A receipt names the commit and whether the tree had uncommitted changes, the command,
 * the result, the harness JDK ({@code jdk}), the game JDK its twins ran on ({@code game.jdk}: TwinJava, or
 * the PIN's {@code jdk} for a seal), the game-JVM flags, the evidence hash it saw and every case hash. The gate
 * requires each receipt's evidence hash, game, variant and domain to equal its PIN's
 * ({@code EvidencePin verify}), so a receipt can only describe the evidence that is sealed.
 * Integration can then trust a receipt instead of a new full verify when a merge did not touch the
 * entry's inputs (Gate.java --changed prints it). Fast mode never writes one.
 */
final class VerifyReceipt {
  private VerifyReceipt() {
  }

  /** The receipts directory of manifest entry {@code key}, beside its PIN. */
  static Path receipts(Path root, String key) throws IOException {
    Properties manifest = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve("evidence/manifest.properties"))) {
      manifest.load(in);
    }
    String pin = manifest.getProperty(key + ".pin", "").trim();
    if (pin.isEmpty())
      throw new IllegalStateException("no manifest entry " + key);
    return root.resolve(pin).resolveSibling("receipts");
  }

  /**
   * Writes the receipt of {@code command} for manifest entry {@code key} ({@code variant/domain} for
   * the default game, {@code game/variant/domain} otherwise).
   */
  static void write(Path root, String key, String command, String result, Map<String, String> cases)
      throws Exception {
    write(root, key, command, result, cases, Map.of());
  }

  /** As above; {@code confirmed} maps each case a freeze confirmed (FreezeProof) to the commit of its 4/4 run. */
  static void write(Path root, String key, String command, String result, Map<String, String> cases,
      Map<String, String> confirmed) throws Exception {
    if (VerifyMode.fast())
      return;
    Properties manifest = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve("evidence/manifest.properties"))) {
      manifest.load(in);
    }
    String pin = manifest.getProperty(key + ".pin", "").trim();
    if (pin.isEmpty())
      throw new IllegalStateException("no manifest entry " + key + " to write a receipt for");
    String[] parts = key.split("/");
    String game = parts.length == 3 ? parts[0] : manifest.getProperty("game").trim();
    List<String> lines = new ArrayList<>(List.of("schema=2", "game=" + game, "variant=" + parts[parts.length - 2],
        "domain=" + parts[parts.length - 1], "command=" + command,
        "mode=" + (command.equals("seal") ? "seal" : "full"), "result=" + result,
        "commit=" + git(root, "rev-parse", "HEAD"), "tree=" + tree(root),
        "jdk=" + System.getProperty("java.runtime.version"),
        "game.jdk=" + (command.equals("seal") ? GameJdk.normalize(pinJdk(root.resolve(pin)))
            : TwinJava.resolve().version()),
        "jvm.flags=" + (JvmThroughput.flags().isEmpty() ? "none" : String.join(" ", JvmThroughput.flags())),
        "evidence.sha256=" + evidenceHash(root, manifest.getProperty(key + ".evidence", ""),
            manifest.getProperty(key + ".evidence.legacy-prefix", "")),
        "cases=" + cases.size()));
    new TreeMap<>(cases).forEach((name, sha) -> lines.add("case." + name + "=" + sha));
    new TreeMap<>(confirmed).forEach((name, commit) -> lines.add("confirmed." + name + "=" + commit));
    Path receipt = receipts(root, key).resolve(command.replaceAll("[^a-z0-9.+-]", "-") + ".properties");
    Files.createDirectories(receipt.getParent());
    Files.writeString(receipt, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    System.out.println("receipt: " + root.relativize(receipt) + " (" + result + ", " + cases.size() + " cases)");
  }

  /**
   * EvidencePin's hash: the SHA-256 of the sorted "path TAB sha256" lines of the entry's files, each
   * path spelled under its old prefix when the longest matching NEW of a {@code NEW|OLD} pair in
   * {@code legacy} covers it (EvidencePin validates the pairs; the recorders compile this class
   * without it).
   */
  static String evidenceHash(Path root, String files, String legacy) throws Exception {
    TreeMap<String, String> prefixes = new TreeMap<>();
    for (String pair : legacy.split(","))
      if (!pair.isBlank()) {
        String[] parts = pair.trim().split("\\|", -1);
        prefixes.put(parts[0], parts[1]);
      }
    TreeMap<String, String> sorted = new TreeMap<>();
    for (String file : files.split(","))
      if (!file.isBlank()) {
        String path = file.trim(), spelled = path, best = "";
        for (String prefix : prefixes.keySet())
          if (path.startsWith(prefix) && prefix.length() > best.length())
            best = prefix;
        if (!best.isEmpty())
          spelled = prefixes.get(best) + path.substring(best.length());
        sorted.put(spelled, HexDigest.sha256Hex(Files.readAllBytes(root.resolve(path))));
      }
    StringBuilder listing = new StringBuilder();
    sorted.forEach((file, hash) -> listing.append(file).append('\t').append(hash).append('\n'));
    return HexDigest.sha256Hex(listing.toString().getBytes(StandardCharsets.UTF_8));
  }

  private static String pinJdk(Path pin) throws IOException {
    Properties values = new Properties();
    try (InputStream in = Files.newInputStream(pin)) {
      values.load(in);
    }
    return values.getProperty("jdk", "");
  }

  /** Whether anything but receipts differs from the commit (a freeze always leaves changes). */
  private static String tree(Path root) throws IOException {
    String status = git(root, "status", "--porcelain", "--", ".", ":(exclude,glob)**/receipts/**");
    return status.equals("unknown") ? "unknown" : status.isEmpty() ? "clean" : "uncommitted changes";
  }

  /** The trimmed output of a git command, or "unknown" outside a repository. */
  private static String git(Path root, String... arguments) throws IOException {
    List<String> command = new ArrayList<>(List.of("git"));
    command.addAll(List.of(arguments));
    Process process = new ProcessBuilder(command).directory(root.toFile())
        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
    try {
      return process.waitFor(60, TimeUnit.SECONDS) && process.exitValue() == 0 ? output : "unknown";
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IOException("interrupted", error);
    }
  }
}
