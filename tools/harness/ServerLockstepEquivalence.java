import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Cross-loader equivalence: {@code equivalent.variant} names another variant that runs the same cases
 * under a different loader. A {@code loader-neutral} variant runs the vanilla scripts, so each trace
 * must hash like the reference's frozen trace of the case. A {@code native-era} variant runs its own
 * copies of the reference's scripts under a different loader (the lazuli-loader's ModLoaderMP
 * adapter against ModLoaderMP's own jar-mod). The two scripts may differ only in their
 * {@code loader}, {@code mod}, {@code mod-config} and comment lines. The mask drops what follows from
 * that alone: the trace's copies of those lines, the {@code script} hash and the {@code end} line
 * count, and the runtime class name of {@code minecraft}-owned {@code r} lines (official names under a
 * jar-mod, intermediary names under Knot). Every other line must be the same.
 * {@code equivalent.CASE.sha256} pins the SHA-256 of the reference variant's masked trace. A freeze
 * runs the reference case, checks it against the reference's own frozen hash and prints the key to
 * pin; a verify checks the run's masked hash against the pinned one.
 */
final class ServerLockstepEquivalence {
  private ServerLockstepEquivalence() {
  }

  static boolean applies(ServerLockstepVariant variant) {
    return variant.properties.containsKey("equivalent.variant");
  }

  static void check(ServerLockstep lockstep, Path root, Path classes, ServerLockstepGame game,
      ServerLockstepVariant variant, String name, Path script, String sha, boolean freeze) throws Exception {
    String stem = ServerLockstepVariants.stem(script);
    if (variant.claim.equals("loader-neutral")) {
      ServerLockstepVariant reference = ServerLockstepVariant.load(root, game, variant.value("equivalent.variant"));
      String frozen = ServerLockstepVariants.read(reference.pin.resolveSibling("traces.sha256")).get(name);
      require(sha.equals(frozen),
          variant.id + " " + name + " " + sha + " differs from " + reference.id + " " + frozen);
      System.out.println("  " + variant.id + " " + name + ": the same trace as " + reference.id);
      return;
    }
    String masked = masked(game.out(root).resolve(variant.id + "-" + stem + ".trace"));
    String key = "equivalent." + name + ".sha256";
    if (!freeze) {
      require(masked.equals(variant.value(key)), variant.id + " " + name + " masked trace " + masked
          + " differs from " + variant.value("equivalent.variant") + " (" + variant.value(key) + ")");
      System.out.println("  " + variant.id + " " + name + ": equivalent to " + variant.value("equivalent.variant")
          + " without loader/mod lines, masked sha256 " + masked);
      return;
    }
    ServerLockstepVariant reference = ServerLockstepVariant.load(root, game, variant.value("equivalent.variant"));
    Path referenceScript = reference.scriptsDir.resolve(stem + ".script");
    require(Files.isRegularFile(referenceScript), reference.id + " has no case " + stem);
    require(body(script).equals(body(referenceScript)), script + " differs from " + referenceScript
        + " beyond loader, mod, mod-config and comment lines");
    String frozen = ServerLockstepVariants.read(reference.pin.resolveSibling("traces.sha256")).get(name);
    require(frozen != null && lockstep.agree(classes, referenceScript, reference).equals(frozen),
        reference.id + " " + name + " no longer matches its frozen sha256 " + frozen);
    String expected = masked(game.out(root).resolve(reference.id + "-" + stem + ".trace"));
    require(masked.equals(expected), variant.id + " " + name + " differs from " + reference.id
        + " beyond loader/mod lines: " + firstDifference(game.out(root), variant.id, reference.id, stem));
    System.out.println("  " + variant.id + " " + name + ": equivalent to " + reference.id + "; pin " + key + "="
        + expected);
  }

  /** SHA-256 of the masked trace lines, each ended by a newline. */
  static String masked(Path trace) throws Exception {
    StringBuilder text = new StringBuilder();
    for (String line : unmasked(trace))
      text.append(line).append('\n');
    return HexDigest.hex(HexDigest.sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8)));
  }

  /** A script's lines without loader, mod, mod-config and comment lines. */
  private static List<String> body(Path script) throws Exception {
    return Files.readAllLines(script, StandardCharsets.UTF_8).stream().filter(line -> !line.startsWith("#")
        && !line.startsWith("loader ") && !line.startsWith("mod ") && !line.startsWith("mod-config ")).toList();
  }

  /** A trace line under the mask, or null when the mask drops it. */
  static String mask(String line) {
    if (line.startsWith("loader ") || line.startsWith("mod ") || line.startsWith("mod-config ")
        || line.startsWith("script ") || line.startsWith("end "))
      return null;
    String[] part = line.split(" ");
    if (part[0].equals("r") && part.length == 5 && part[3].startsWith("minecraft:"))
      return "r " + part[1] + " " + part[2] + " " + part[3];
    return line;
  }

  private static String firstDifference(Path out, String left, String right, String stem) throws Exception {
    List<String> a = unmasked(out.resolve(left + "-" + stem + ".trace"));
    List<String> b = unmasked(out.resolve(right + "-" + stem + ".trace"));
    for (int i = 0; i < Math.min(a.size(), b.size()); i++)
      if (!a.get(i).equals(b.get(i)))
        return "first at masked line " + (i + 1) + ": " + clip(a.get(i)) + " | " + clip(b.get(i));
    return "lengths " + a.size() + " and " + b.size();
  }

  private static List<String> unmasked(Path trace) throws Exception {
    return Files.readAllLines(trace, StandardCharsets.UTF_8).stream().map(ServerLockstepEquivalence::mask)
        .filter(java.util.Objects::nonNull).toList();
  }

  private static String clip(String line) {
    return line.length() > 160 ? line.substring(0, 160) + "..." : line;
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
