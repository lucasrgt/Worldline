import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * {@code --server-lockstep verify-VARIANT} and {@code freeze-VARIANT}: runs every case of a mod
 * variant on the official twin (two processes per case) and checks or rewrites
 * {@code traces.sha256} next to the variant's PIN. A {@code loader-neutral} variant runs the
 * vanilla server-simulation cases unchanged, and each trace must equal the frozen vanilla trace
 * unless the PIN lists {@code neutral.difference.CASE} with the reason. A {@code native-era}
 * variant runs the version-3 scripts in its PIN directory. See docs/SERVER_LOCKSTEP.md.
 */
final class ServerLockstepVariants {
  private ServerLockstepVariants() {
  }

  static void run(ServerLockstep lockstep, Path root, String gameId, Path classes, String id, boolean freeze)
      throws Exception {
    ServerLockstepVariant variant = ServerLockstepVariant.load(root, gameId, id);
    Path traces = variant.pin.resolveSibling("traces.sha256");
    Map<String, Path> cases = cases(root, variant);
    String only = System.getenv("WORLDLINE_LOCKSTEP_CASE"); // one unchecked case while developing
    require(only == null || !freeze && cases.containsKey(only), "WORLDLINE_LOCKSTEP_CASE names no case: " + only);
    require(System.getenv("WORLDLINE_LOCKSTEP_COLLECT") == null || only != null, "WORLDLINE_LOCKSTEP_COLLECT needs"
        + " WORLDLINE_LOCKSTEP_CASE: a run that lists hazards is never checked or frozen");
    if (only != null)
      cases.keySet().retainAll(java.util.Set.of(only));
    boolean check = !freeze && only == null;
    Map<String, String> expected = check ? read(traces) : Map.of(), produced = new TreeMap<>();
    require(!check || expected.keySet().equals(cases.keySet()), root.relativize(traces) + " does not list the cases "
        + cases.keySet());
    List<String> failures = new java.util.ArrayList<>(), runs = new java.util.ArrayList<>();
    for (Map.Entry<String, Path> entry : cases.entrySet()) {
      String name = entry.getKey(), sha = lockstep.agree(classes, entry.getValue(), variant);
      runs.add(id + "-" + stem(entry.getValue()));
      if (variant.claim.equals("loader-neutral"))
        try {
          neutral(lockstep, root, classes, variant, name, entry.getValue(), sha);
        } catch (IllegalStateException error) { // report every case before failing
          failures.add(error.getMessage());
          System.out.println("  " + id + " " + name + ": " + error.getMessage());
          continue;
        }
      require(!check || expected.get(name).equals(sha), id + " " + name + " diverged from its frozen sha256 "
          + expected.get(name) + ": " + sha);
      produced.put(name, sha);
      Path published = entry.getValue().resolveSibling(stem(entry.getValue()) + ".trace");
      boolean publish = Files.readAllLines(entry.getValue()).contains("# lockstep: publish-trace");
      if (variant.claim.equals("native-era") && publish) {
        Path trace = lockstep.outDir().resolve(id + "-" + stem(entry.getValue()) + ".trace");
        if (freeze)
          Files.copy(trace, published, StandardCopyOption.REPLACE_EXISTING);
        require(!check && !freeze || Files.mismatch(trace, published) == -1,
            "published " + root.relativize(published) + " differs from the run");
      }
      System.out.println("  " + id + " " + name + ": 2 " + variant.twin() + " processes, MATCH, sha256 " + sha);
    }
    require(failures.isEmpty(), String.join("; ", failures));
    ServerLockstepModCoverage.report(root, lockstep.outDir(), variant, runs);
    if (freeze) {
      StringBuilder text = new StringBuilder();
      produced.forEach((name, sha) -> text.append(name).append(' ').append(sha).append('\n'));
      Files.writeString(traces, text.toString(), StandardCharsets.UTF_8);
      System.out.println("  froze " + root.relativize(traces));
      if (variant.local)
        sealLocalPin(root, variant, traces, cases);
    }
  }

  /**
   * Runs the loader-neutral baseline cases on a modded variant and compares each trace against the
   * baseline loader variant's frozen traces, reporting exact matches, pk-only differences, or the
   * first divergent tick and line.
   */
  static void baseline(ServerLockstep lockstep, Path root, String gameId, Path classes, String id)
      throws Exception {
    ServerLockstepVariant variant = ServerLockstepVariant.load(root, gameId, id);
    String baseId = variant.baselineId();
    require(baseId != null, id + " has no loader-neutral baseline variant");
    ServerLockstepVariant base = ServerLockstepVariant.load(root, gameId, baseId);
    if (!variant.properties.containsKey("loader.mod-seed") && base.properties.containsKey("loader.mod-seed"))
      variant.fallbackModSeed = Long.parseLong(base.value("loader.mod-seed"));
    Map<String, String> baseHashes = read(base.pin.resolveSibling("traces.sha256"));
    Map<String, Path> cases = vanillaCases(root, gameId);
    cases.keySet().retainAll(baseHashes.keySet());
    String only = System.getenv("WORLDLINE_LOCKSTEP_CASE");
    if (only != null && !only.isBlank()) {
      require(cases.containsKey(only), "WORLDLINE_LOCKSTEP_CASE names no baseline case: " + only);
      cases.keySet().retainAll(java.util.Set.of(only));
    }
    Path out = lockstep.outDir();
    for (Map.Entry<String, Path> entry : cases.entrySet()) {
      String name = entry.getKey();
      Path script = entry.getValue();
      String sha = lockstep.agree(classes, script, variant);
      String expected = baseHashes.get(name);
      if (sha.equals(expected)) {
        System.out.println("  baseline " + id + " vs " + baseId + " " + name + ": MATCH sha256 " + sha);
        continue;
      }
      Path ref = out.resolve(baseId + "-" + stem(script) + ".trace");
      if (!Files.isRegularFile(ref) || !HexDigest.sha256Hex(Files.readAllBytes(ref)).equals(expected))
        require(lockstep.agree(classes, script, base).equals(expected),
            baseId + " " + name + " no longer matches its frozen sha256 " + expected);
      diffReport(id, baseId, name, ref, out.resolve(id + "-" + stem(script) + ".trace"), expected, sha);
    }
  }

  private static void diffReport(String id, String baseId, String name, Path ref, Path actual,
      String expectedSha, String actualSha) throws IOException {
    List<String> left = Files.readAllLines(ref), right = Files.readAllLines(actual);
    int[] masked = firstDiff(left, right, true), raw = firstDiff(left, right, false);
    if (masked[0] < 0) {
      System.out.println("  baseline " + id + " vs " + baseId + " " + name + ": DIFF pk-only (raw tick "
          + raw[1] + " line " + (raw[0] + 1) + ", sha256 " + actualSha + ")");
      return;
    }
    System.out.println("  baseline " + id + " vs " + baseId + " " + name + ": DIVERGE tick " + masked[1]
        + " line " + (masked[0] + 1) + " (sha256 " + actualSha + " vs " + expectedSha + ")");
    String l = masked[0] < left.size() ? clip(left.get(masked[0])) : "<eof>";
    String r = masked[0] < right.size() ? clip(right.get(masked[0])) : "<eof>";
    System.out.println("    " + baseId + ": " + l);
    System.out.println("    " + id + ": " + r);
  }

  private static int[] firstDiff(List<String> left, List<String> right, boolean maskPk) {
    int line = 0, tick = 0, limit = Math.min(left.size(), right.size());
    while (line < limit) {
      String a = maskPk ? mask(left.get(line)) : left.get(line);
      String b = maskPk ? mask(right.get(line)) : right.get(line);
      if (!a.equals(b))
        break;
      if (left.get(line).startsWith("t "))
        tick = Integer.parseInt(left.get(line).split(" ")[1]);
      line++;
    }
    if (line == limit && left.size() == right.size())
      return new int[] {-1, tick};
    if (line < left.size() && left.get(line).startsWith("t "))
      tick = Integer.parseInt(left.get(line).split(" ")[1]);
    return new int[] {line, tick};
  }

  private static String clip(String line) {
    return line.length() <= 140 ? line : line.substring(0, 140) + "...";
  }

  private static void sealLocalPin(Path root, ServerLockstepVariant variant, Path traces,
      Map<String, Path> cases) throws Exception {
    List<String> files = new java.util.ArrayList<>();
    files.add(rel(root, traces));
    for (Path script : cases.values())
      files.add(rel(root, script));
    String hash = EvidencePin.evidenceHash(root, files);
    List<String> lines = new java.util.ArrayList<>(Files.readAllLines(variant.pin, StandardCharsets.UTF_8));
    boolean updated = false;
    for (int index = 0; index < lines.size(); index++)
      if (lines.get(index).startsWith("evidence.sha256=")) {
        lines.set(index, "evidence.sha256=" + hash);
        updated = true;
      }
    if (!updated)
      lines.add("evidence.sha256=" + hash);
    Files.writeString(variant.pin, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    System.out.println("  sealed local PIN " + rel(root, variant.pin) + " evidence.sha256=" + hash);
  }

  private static String rel(Path root, Path path) {
    return root.toAbsolutePath().normalize().relativize(path.toAbsolutePath().normalize())
        .toString().replace('\\', '/');
  }

  /**
   * The trace equals the frozen vanilla trace, or the PIN explains why not. With
   * {@code neutral.difference.CASE} (a reason) the traces are equal line by line once the fields
   * named by {@code neutral.mask} are masked ({@code pk}: the packet summary of {@code p} lines).
   * With {@code neutral.divergence.CASE} (a reason) and {@code neutral.divergence.CASE.tick=N} the
   * masked traces first differ inside tick N. The vanilla trace is taken from .worldline/lockstep
   * when it carries the frozen hash, else run again.
   */
  private static void neutral(ServerLockstep lockstep, Path root, Path classes, ServerLockstepVariant variant,
      String name, Path script, String sha) throws Exception {
    String vanilla = Files.readString(script.resolveSibling(stem(script) + ".sha256"), StandardCharsets.UTF_8).trim();
    String difference = variant.properties.getProperty("neutral.difference." + name, "").trim();
    String divergence = variant.properties.getProperty("neutral.divergence." + name, "").trim();
    String label = variant.id + " " + name;
    require(difference.isEmpty() || divergence.isEmpty(), label + " lists both a difference and a divergence");
    require(sha.equals(vanilla) == (difference.isEmpty() && divergence.isEmpty()), label + (sha.equals(vanilla)
        ? " equals vanilla but the PIN still lists a neutral difference or divergence"
        : " differs from vanilla " + vanilla + " (" + sha + ") and the PIN lists no neutral difference"
            + " or divergence"));
    if (sha.equals(vanilla))
      return;
    require(variant.value("neutral.mask").equals("pk"), "neutral.mask supports pk only");
    Path out = root.resolve(".worldline/lockstep"), reference = out.resolve(stem(script) + ".trace");
    if (!Files.isRegularFile(reference) || !HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(reference)))
        .equals(vanilla))
      require(lockstep.agree(classes, script, null).equals(vanilla), name + " no longer matches its vanilla hash");
    List<String> left = Files.readAllLines(reference), right = Files.readAllLines(out.resolve(variant.id + "-"
        + stem(script) + ".trace"));
    int first = 0, tick = 0;
    while (first < Math.min(left.size(), right.size()) && mask(left.get(first)).equals(mask(right.get(first))))
      if (left.get(first++).startsWith("t "))
        tick = Integer.parseInt(left.get(first - 1).split(" ")[1]);
    if (first < left.size() && left.get(first).startsWith("t ")) // the tick's own summary line differs
      tick = Integer.parseInt(left.get(first).split(" ")[1]);
    boolean equal = first == left.size() && left.size() == right.size();
    if (!difference.isEmpty())
      require(equal, label + " line " + (first + 1) + " differs from vanilla beyond neutral.mask");
    else
      require(!equal && Integer.toString(tick).equals(variant.value("neutral.divergence." + name + ".tick")),
          label + " first diverges from vanilla in tick " + tick + " (line " + (first + 1) + ")");
  }

  private static String mask(String line) {
    return line.startsWith("p ") ? line.replaceAll(" pk=\\S+", " pk=*") : line;
  }

  private static Map<String, Path> cases(Path root, ServerLockstepVariant variant) throws IOException {
    if (variant.claim.equals("loader-neutral"))
      return vanillaCases(root, variant.game);
    Map<String, Path> cases = new TreeMap<>();
    try (Stream<Path> files = Files.list(variant.scriptsDir(root))) {
      files.filter(path -> path.toString().endsWith(".script")).forEach(path -> cases.put(stem(path), path));
    }
    require(!cases.isEmpty(), variant.id + " has no cases");
    return cases;
  }

  private static Map<String, Path> vanillaCases(Path root, String gameId) throws IOException {
    Map<String, Path> cases = new TreeMap<>();
    Properties manifest = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve("evidence/manifest.properties"))) {
      manifest.load(in);
    }
    String prefix = gameId.equals("b1.7.3") ? "vanilla/server-simulation" : gameId + "/vanilla/server-simulation";
    for (String name : manifest.getProperty(prefix + ".cases").split(","))
      cases.put(name.trim(), root.resolve(manifest.getProperty(prefix + ".case." + name.trim()) + ".script"));
    require(!cases.isEmpty(), "no vanilla cases for " + gameId);
    return cases;
  }

  private static Map<String, String> read(Path traces) throws IOException {
    require(Files.isRegularFile(traces), "frozen hashes are missing: " + traces);
    Map<String, String> hashes = new TreeMap<>();
    for (String line : Files.readAllLines(traces, StandardCharsets.UTF_8)) {
      String[] part = line.split(" ");
      require(part.length == 2 && part[1].matches("[0-9a-f]{64}") && hashes.put(part[0], part[1]) == null,
          "malformed line in " + traces + ": " + line);
    }
    return hashes;
  }

  private static String stem(Path script) {
    String name = script.getFileName().toString();
    return name.substring(0, name.length() - ".script".length());
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
