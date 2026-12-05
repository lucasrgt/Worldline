import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Cross-loader equivalence of a client variant, as ServerLockstepEquivalence does for the server:
 * {@code equivalent.variant} names a variant that runs the same cases under a different loader. A
 * {@code loader-neutral} variant's trace must hash like the reference's frozen trace of the case. A
 * {@code native-era} variant runs copies of the reference's scripts that differ only in
 * {@code loader}, {@code mod}, {@code mod-config} and comment lines; its trace must equal the
 * reference's once the mask drops the trace's copies of those lines, the {@code script} hash, the
 * {@code end} line and the runtime class name of {@code minecraft}-owned registry lines.
 * {@code equivalent.CASE.sha256} pins the reference's masked hash; a freeze runs the reference case
 * and prints the key to pin.
 */
final class ClientstepEquivalence {
  private ClientstepEquivalence() {
  }

  static boolean applies(ClientstepVariant variant) {
    return variant.properties.containsKey("equivalent.variant");
  }

  static void check(ClientstepWorkspace w, Path classes, ClientstepVariantTwins twins, Path agentJar,
      ClientstepVariant variant, String name, Path script, String sha, boolean freeze) throws Exception {
    String referenceId = variant.value("equivalent.variant");
    ClientstepVariant reference = ClientstepVariant.load(w.root, w.game.id, referenceId);
    String frozen = ClientstepVariants.readHashes(reference.pin.resolveSibling("traces.sha256")).get(name);
    if (variant.claim.equals("loader-neutral")) {
      require(sha.equals(frozen),
          variant.id + " " + name + " " + sha + " differs from " + referenceId + " " + frozen);
      System.out.println("  " + variant.id + " " + name + ": the same trace as " + referenceId);
      return;
    }
    String stem = ClientstepWorkspace.stem(script);
    String masked = masked(w.out.resolve(variant.id + "-" + stem + ".trace"));
    String key = "equivalent." + name + ".sha256";
    if (!freeze) {
      require(masked.equals(variant.value(key)), variant.id + " " + name + " masked trace " + masked
          + " differs from " + referenceId + " (" + variant.value(key) + ")");
      System.out.println("  " + variant.id + " " + name + ": equivalent to " + referenceId + ", masked " + masked);
      return;
    }
    Path referenceScript = reference.scriptsDir.resolve(stem + ".script");
    require(body(script).equals(body(referenceScript)), script + " differs from " + referenceScript
        + " beyond loader, mod, mod-config and comment lines");
    if (reference.launch.equals("knot"))
      ClientstepKnot.prepare(w, classes, reference);
    require(frozen != null && twins.agree(referenceScript, reference, agentJar).equals(frozen),
        referenceId + " " + name + " no longer matches its frozen sha256 " + frozen);
    String expected = masked(w.out.resolve(referenceId + "-" + stem + ".trace"));
    require(masked.equals(expected), variant.id + " " + name + " differs from " + referenceId
        + " beyond the mask (masked " + masked + " vs " + expected + ")");
    System.out.println("  " + variant.id + " " + name + ": equivalent to " + referenceId + "; pin " + key + "="
        + expected);
  }

  static String masked(Path trace) throws Exception {
    StringBuilder text = new StringBuilder();
    for (String line : Files.readAllLines(trace, StandardCharsets.UTF_8)) {
      String kept = mask(line);
      if (kept != null)
        text.append(kept).append('\n');
    }
    return HexDigest.sha256Hex(text.toString().getBytes(StandardCharsets.UTF_8));
  }

  static String mask(String line) {
    if (line.startsWith("loader ") || line.startsWith("mod ") || line.startsWith("mod-config ")
        || line.startsWith("script ") || line.startsWith("end ") || line.equals("end"))
      return null;
    String[] part = line.split(" ");
    if (part[0].equals("r") && part.length == 5 && part[3].startsWith("minecraft:"))
      return "r " + part[1] + " " + part[2] + " " + part[3];
    return line;
  }

  private static List<String> body(Path script) throws Exception {
    return Files.readAllLines(script, StandardCharsets.UTF_8).stream().filter(line -> !line.startsWith("#")
        && !line.startsWith("loader ") && !line.startsWith("mod ") && !line.startsWith("mod-config ")).toList();
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
