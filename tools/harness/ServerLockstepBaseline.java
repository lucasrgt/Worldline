import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * {@code --server-lockstep baseline-VARIANT}: runs the frozen cases of a variant's loader-neutral
 * baseline ({@code baseline.variant}, or the id before {@code +}) on the variant and reports, per
 * case, a match with the baseline's frozen hash, a {@code pk}-only difference, or the first
 * divergent tick and line. It checks nothing and freezes nothing. Also seals a local-only PIN on
 * freeze.
 */
final class ServerLockstepBaseline {
  private ServerLockstepBaseline() {
  }

  static void run(ServerLockstep lockstep, Path root, Path classes, ServerLockstepGame game, String id)
      throws Exception {
    ServerLockstepVariant variant = ServerLockstepVariant.load(root, game, id);
    String baseId = variant.baselineId();
    require(baseId != null, id + " has no loader-neutral baseline variant");
    ServerLockstepVariant base = ServerLockstepVariant.load(root, game, baseId);
    require(base.claim.equals("loader-neutral"), baseId + " is not a loader-neutral variant");
    if (!variant.properties.containsKey("loader.mod-seed") && base.properties.containsKey("loader.mod-seed"))
      variant.fallbackModSeed = Long.parseLong(base.value("loader.mod-seed"));
    Map<String, String> baseHashes = ServerLockstepVariants.read(base.pin.resolveSibling("traces.sha256"));
    Map<String, Path> cases = ServerLockstepVariants.cases(root, game, base);
    cases.keySet().retainAll(baseHashes.keySet());
    String only = System.getenv("WORLDLINE_LOCKSTEP_CASE");
    if (only != null && !only.isBlank()) {
      require(cases.containsKey(only), "WORLDLINE_LOCKSTEP_CASE names no baseline case: " + only);
      cases.keySet().retainAll(java.util.Set.of(only));
    }
    Path out = game.out(root);
    for (Map.Entry<String, Path> entry : cases.entrySet()) {
      String name = entry.getKey(), stem = ServerLockstepVariants.stem(entry.getValue());
      String sha = lockstep.agree(classes, entry.getValue(), variant), expected = baseHashes.get(name);
      String label = "  baseline " + id + " vs " + baseId + " " + name + ": ";
      if (sha.equals(expected)) {
        System.out.println(label + "MATCH sha256 " + sha);
        continue;
      }
      Path reference = out.resolve(baseId + "-" + stem + ".trace");
      if (!Files.isRegularFile(reference) || !HexDigest.sha256Hex(Files.readAllBytes(reference)).equals(expected))
        require(lockstep.agree(classes, entry.getValue(), base).equals(expected),
            baseId + " " + name + " no longer matches its frozen sha256 " + expected);
      List<String> left = Files.readAllLines(reference);
      List<String> right = Files.readAllLines(out.resolve(id + "-" + stem + ".trace"));
      int[] masked = firstDifference(left, right);
      if (masked[0] < 0) {
        System.out.println(label + "DIFF pk-only (sha256 " + sha + ")");
        continue;
      }
      System.out.println(label + "DIVERGE tick " + masked[1] + " line " + (masked[0] + 1) + " (sha256 " + sha
          + " vs " + expected + ")");
      System.out.println("    " + baseId + ": " + clip(left, masked[0]));
      System.out.println("    " + id + ": " + clip(right, masked[0]));
    }
  }

  /** {line, tick} of the first line that differs once pk is masked; line -1 when none does. */
  private static int[] firstDifference(List<String> left, List<String> right) {
    int line = 0, tick = 0, limit = Math.min(left.size(), right.size());
    while (line < limit && ServerLockstepVariants.mask(left.get(line))
        .equals(ServerLockstepVariants.mask(right.get(line)))) {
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

  private static String clip(List<String> lines, int index) {
    if (index >= lines.size())
      return "<eof>";
    String line = lines.get(index);
    return line.length() <= 140 ? line : line.substring(0, 140) + "...";
  }

  /** Rewrites a local-only PIN's evidence.sha256 over its traces.sha256 and its case scripts. */
  static void sealLocalPin(Path root, ServerLockstepVariant variant, Path traces, Collection<Path> scripts)
      throws Exception {
    List<String> files = new ArrayList<>(List.of(relative(root, traces)));
    for (Path script : scripts)
      files.add(relative(root, script));
    String hash = EvidencePin.evidenceHash(root, files);
    List<String> lines = new ArrayList<>(Files.readAllLines(variant.pin, StandardCharsets.UTF_8));
    lines.removeIf(line -> line.startsWith("evidence.sha256="));
    lines.add("evidence.sha256=" + hash);
    Files.writeString(variant.pin, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    System.out.println("  sealed local PIN " + relative(root, variant.pin) + " evidence.sha256=" + hash);
  }

  private static String relative(Path root, Path path) {
    return root.toAbsolutePath().normalize().relativize(path.toAbsolutePath().normalize()).toString()
        .replace('\\', '/');
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
