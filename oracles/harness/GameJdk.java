import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * The game JDK of {@code toolchains/artifacts/game-jdk.properties}: the canonical build (Temurin 8) every twin
 * runs on for frozen evidence, the secondary JDK 21, and the entries that stay on the secondary because their
 * loader ships Java 17 bytecode. A PIN's {@code jdk=temurin-VERSION} names the game JDK of its evidence; a
 * receipt's {@code game.jdk} names the twin JVM of its run ({@code jdk} for receipts written before it, when
 * the twin was always the harness JVM).
 */
final class GameJdk {
  static final String FILE = "toolchains/artifacts/game-jdk.properties";
  static final String FREEZE = "freeze needs the canonical game JDK (" + FILE + ") or the default JDK 21";
  private final Properties values;
  private final Map<String, Integer> checked = new TreeMap<>(); // PIN jdk -> entries, for the gate's summary

  private GameJdk(Properties values) {
    this.values = values;
  }

  static GameJdk load(Path root) throws IOException {
    Path file = root.resolve(FILE);
    if (!Files.isRegularFile(file))
      throw new IllegalStateException("missing " + FILE);
    Properties values = new Properties();
    try (InputStream in = Files.newInputStream(file)) {
      values.load(in);
    }
    GameJdk jdk = new GameJdk(values);
    require("1".equals(jdk.value("schema")), FILE + " schema must be 1");
    require(major(jdk.canonical()) == Integer.parseInt(jdk.value("canonical.major")),
        FILE + " canonical.version is not of canonical.major");
    require(List.of("pending", "canonical").contains(jdk.value("evidence")), FILE + " evidence must be pending"
        + " or canonical");
    require(jdk.value("unpinned.jdk").startsWith("temurin-"), FILE + " unpinned.jdk must be temurin-VERSION");
    return jdk;
  }

  /** Whether {@code version} (a {@code java -version} build) is the canonical build; false without the file. */
  static boolean isCanonical(Path root, String version) {
    try {
      return Files.isRegularFile(root.resolve(FILE)) && load(root).canonical().equals(normalize(version));
    } catch (IOException error) {
      return false;
    }
  }

  String canonical() { return normalize(value("canonical.version")); }
  int canonicalMajor() { return major(canonical()); }
  int secondaryMajor() { return Integer.parseInt(value("secondary.major")); }
  boolean enforced() { return value("evidence").equals("canonical"); }
  Path localPath(Path root) { return root.resolve(value("canonical.local.path")); }
  List<String> secondaryEntries() { return Arrays.stream(value("secondary.entries").split(",")).map(String::trim)
      .filter(s -> !s.isEmpty()).toList(); }

  /** {@code temurin-VERSION} as a PIN spells it. */
  static String pinValue(String version) { return "temurin-" + normalize(version); }

  /** A version without the {@code temurin-} prefix of a PIN or the {@code -LTS} suffix of a runtime version. */
  static String normalize(String version) {
    String value = version.trim();
    if (value.startsWith("temurin-")) value = value.substring(8);
    return value.endsWith("-LTS") ? value.substring(0, value.length() - 4) : value;
  }

  static int major(String version) {
    String value = normalize(version);
    if (value.startsWith("1.")) value = value.substring(2);
    int end = 0;
    while (end < value.length() && Character.isDigit(value.charAt(end))) end++;
    require(end > 0, "no JDK major in " + version);
    return Integer.parseInt(value.substring(0, end));
  }

  /** The game JDK a receipt was made on: {@code game.jdk}, or {@code jdk} for a receipt written before it. */
  static String receiptJdk(Properties receipt) {
    return normalize(receipt.getProperty("game.jdk", receipt.getProperty("jdk", "")));
  }

  /**
   * Whether a receipt of game JDK {@code receipt} describes evidence of PIN JDK {@code pin}: the same build for
   * the canonical JDK, the same major for the secondary.
   */
  boolean sameEvidence(String pin, String receipt) {
    if (major(pin) == canonicalMajor())
      return normalize(pin).equals(normalize(receipt));
    return major(pin) == major(receipt);
  }

  /** The gate's check of one PIN's {@code jdk}: its format, its build, and the canonical policy. */
  void checkPin(Path path, String entry, Properties pin) {
    String jdk = pin.getProperty("jdk", "").trim();
    checked.merge(jdk, 1, Integer::sum);
    require(jdk.matches("temurin-[0-9][0-9A-Za-z._+-]*"), path + " jdk must be temurin-VERSION: " + jdk);
    int major = major(jdk);
    require(major == canonicalMajor() ? normalize(jdk).equals(canonical()) : major == secondaryMajor(),
        path + " jdk " + jdk + " is neither the canonical " + pinValue(canonical()) + " nor the secondary JDK "
            + secondaryMajor() + " (" + FILE + ")");
    boolean secondary = secondaryEntries().contains(entry);
    require(secondary == !pin.getProperty("jdk.secondary", "").isBlank(), path + (secondary
        ? " stays on the secondary JDK (" + FILE + ") and must give the reason in jdk.secondary"
        : " names jdk.secondary but is not in secondary.entries of " + FILE));
    require(!secondary || major == secondaryMajor(), path + " is a secondary-JDK entry but names " + jdk);
    require(!enforced() || secondary || major == canonicalMajor(), path + " names " + jdk + " but " + FILE
        + " says the evidence is canonical; reseal it on " + pinValue(canonical()));
  }

  /** The PINs {@link #checkPin} saw, by game JDK, and the policy. */
  String summary() {
    return checked + ", canonical " + pinValue(canonical()) + (enforced() ? "" : " (reseal pending)");
  }

  /** The game JDK of the evidence of manifest entry {@code key}, or of the unpinned evidence for "-". */
  String evidenceJdk(Path root, String key) throws IOException {
    if (key.equals("-"))
      return normalize(value("unpinned.jdk"));
    Properties manifest = load(root.resolve("evidence/manifest.properties"), false);
    String pin = manifest.getProperty(key + ".pin", "").trim();
    require(!pin.isEmpty(), "no manifest entry " + key);
    return normalize(load(root.resolve(pin), true).getProperty("jdk", ""));
  }

  /**
   * Points a child oracle at the twin JVM of {@code key}'s evidence: no {@code WORLDLINE_TWIN_JAVA} when the
   * evidence is on the harness JDK, the canonical build when it is on the canonical JDK. Fails closed when
   * that JDK is missing.
   */
  void selectTwin(Path root, String key, Map<String, String> environment) throws Exception {
    String jdk = evidenceJdk(root, key);
    environment.remove("WORLDLINE_TWIN_JAVA");
    environment.remove("WORLDLINE_GAME_JAVA");
    if (major(jdk) == Runtime.version().feature())
      return;
    require(major(jdk) == canonicalMajor(), key + " evidence is on " + jdk + ", no JDK this harness can select");
    Path home = localPath(root);
    require(Files.isExecutable(home.resolve("bin/java")), key + " evidence is on " + pinValue(jdk)
        + "; unpack " + value("canonical.archive") + " into " + root.relativize(home));
    environment.put("WORLDLINE_TWIN_JAVA", home.toString());
  }

  /**
   * The game JDK a seal records in the PIN: the canonical build when a receipt of the sealed evidence was made
   * on it, else the one other build such receipts name, else the PIN's current value.
   */
  String sealJdk(String current, List<Properties> receipts) {
    List<String> named = new ArrayList<>();
    for (Properties receipt : receipts)
      if (receipt.getProperty("game.jdk") != null && !"seal".equals(receipt.getProperty("mode")))
        named.add(normalize(receipt.getProperty("game.jdk")));
    if (named.contains(canonical()))
      return pinValue(canonical());
    List<String> distinct = named.stream().distinct().toList();
    require(distinct.size() <= 1, "receipts of the sealed evidence name several game JDKs: " + distinct);
    return distinct.isEmpty() ? current : pinValue(distinct.get(0));
  }

  /**
   * A seal's game JDK: {@link #sealJdk} over the receipts of evidence {@code hash} beside {@code pin} and its
   * {@code receipt.properties}, written to the PIN's {@code jdk} line when it changes. Returns it.
   */
  String seal(Path pin, String hash) throws IOException {
    List<Properties> receipts = new ArrayList<>();
    if (Files.isRegularFile(pin.resolveSibling("receipt.properties")))
      receipts.add(load(pin.resolveSibling("receipt.properties"), true));
    if (Files.isDirectory(pin.resolveSibling("receipts")))
      try (var files = Files.list(pin.resolveSibling("receipts"))) {
        for (Path file : files.sorted().toList()) {
          Properties receipt = load(file, true);
          if (hash.equals(receipt.getProperty("evidence.sha256"))) receipts.add(receipt);
        }
      }
    String current = load(pin, true).getProperty("jdk", "").trim(), sealed = sealJdk(current, receipts);
    if (!sealed.equals(current)) {
      List<String> lines = new ArrayList<>(Files.readAllLines(pin));
      lines.replaceAll(line -> line.startsWith("jdk=") ? "jdk=" + sealed : line);
      Files.writeString(pin, String.join("\n", lines) + "\n");
      System.out.println(pin + " jdk=" + sealed + " (was " + current + ")");
    }
    return sealed;
  }

  /**
   * Compiles {@code sources} (and HexDigest) with the canonical JDK's own javac when a checkout has it unpacked:
   * a unit that only parses at {@code --release 8} because it uses the JDK-internal ASM (the lockstep agent)
   * still has its JDK 8 API checked, as ServerLockstepBuild compiles it for Temurin 8 twins. Returns whether it
   * ran.
   */
  static boolean compileOnCanonical(Path root, String label, List<Path> sources, Path out) throws Exception {
    Path javac = load(root).localPath(root).resolve("bin/javac");
    if (!Files.isExecutable(javac)) return false;
    Files.createDirectories(out);
    List<String> command = new ArrayList<>(List.of(javac.toString(), "-J-Xmx1g", "-encoding", "UTF-8",
        "-XDignore.symbol.file", "-Xlint:all,-options", "-Werror", "-proc:none", "-d", out.toString(),
        root.resolve("oracles/harness/HexDigest.java").toString()));
    sources.forEach(source -> command.add(source.toString()));
    Process process = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true).start();
    String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    require(process.waitFor() == 0, "the canonical JDK's javac rejects " + label + ":\n" + output);
    return true;
  }

  /** {@code status}: each entry's game JDK, and what the reseal still has to move. */
  public static void main(String[] arguments) throws Exception {
    require(arguments.length == 1 && arguments[0].equals("status"), "usage: GameJdk status");
    Path root = Path.of("").toAbsolutePath().normalize();
    GameJdk jdk = load(root);
    Properties manifest = load(root.resolve("evidence/manifest.properties"), false);
    Map<String, String> entries = new TreeMap<>();
    for (String game : manifest.getProperty("games").split(","))
      for (String raw : manifest.getProperty(game.equals(manifest.getProperty("game")) ? "entries"
          : game + ".entries").split(",")) {
        String key = (game.equals(manifest.getProperty("game")) ? "" : game + "/") + raw.trim();
        entries.put(key, jdk.evidenceJdk(root, key));
      }
    entries.put("render, census (unpinned)", jdk.evidenceJdk(root, "-"));
    int pending = 0;
    for (Map.Entry<String, String> entry : entries.entrySet()) {
      boolean secondary = jdk.secondaryEntries().contains(entry.getKey());
      boolean done = secondary || major(entry.getValue()) == jdk.canonicalMajor();
      if (!done) pending++;
      System.out.printf("  %-44s %-24s %s%n", entry.getKey(), pinValue(entry.getValue()),
          secondary ? "secondary (jdk.secondary)" : done ? "canonical" : "reseal pending");
    }
    System.out.println("game JDK: canonical " + pinValue(jdk.canonical()) + ", evidence=" + jdk.value("evidence")
        + ", " + pending + " of " + entries.size() + " entries still on the secondary JDK");
  }

  private String value(String key) {
    String raw = values.getProperty(key, "").trim();
    require(!raw.isEmpty(), FILE + " lacks " + key);
    return raw;
  }

  private static Properties load(Path path, boolean mustExist) throws IOException {
    Properties properties = new Properties();
    require(!mustExist || Files.isRegularFile(path), "missing " + path);
    try (InputStream in = Files.newInputStream(path)) {
      properties.load(in);
    }
    return properties;
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalStateException(message);
  }
}
