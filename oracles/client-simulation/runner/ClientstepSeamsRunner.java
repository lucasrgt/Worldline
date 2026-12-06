import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Runner for the opt-in sound and AWT boundary seam suite ({@code evidence/<game>/vanilla/client-seams}).
 * Supports {@code seams:NAME}, {@code seams-verify[:NAME]} and {@code seams-freeze[:NAME]} for both
 * Beta 1.7.3 and 1.2.5 without touching the vanilla {@code client-simulation} evidence or PINs.
 */
final class ClientstepSeamsRunner {
  private ClientstepSeamsRunner() {
  }

  static boolean handles(String selector) {
    return selector.equals("seams-verify") || selector.equals("seams-freeze")
        || selector.startsWith("seams-verify:") || selector.startsWith("seams-freeze:")
        || selector.startsWith("seams:");
  }

  static void run(ClientstepWorkspace w, ClientstepTwins twins, String selector) throws Exception {
    Path dir = w.root.resolve("evidence/" + w.game.id + "/vanilla/client-seams");
    String entry = (w.game.is125() ? "1.2.5/" : "") + "vanilla/client-seams";
    if (selector.startsWith("seams:")) {
      Path script = dir.resolve(selector.substring(6) + ".script");
      ClientstepWorkspace.require(Files.isRegularFile(script), "seam script not found: " + script);
      String sha = twins.agree(script);
      System.out.println("client seams (" + w.game.id + "): 4 processes (2 mapped, 2 official),"
          + " twins MATCH, trace sha256 " + sha);
      return;
    }
    boolean freeze = selector.equals("seams-freeze") || selector.startsWith("seams-freeze:");
    List<Path> scripts;
    if (selector.contains(":")) {
      String name = selector.substring(selector.indexOf(':') + 1);
      Path script = dir.resolve(name + ".script");
      ClientstepWorkspace.require(Files.isRegularFile(script), "seam script not found: " + script);
      scripts = List.of(script);
    } else {
      scripts = scripts(dir, w.root);
    }
    Map<String, String> checked = new TreeMap<>(), differ = new TreeMap<>();
    List<String> diffs = new ArrayList<>();
    for (Path script : scripts) {
      String name = ClientstepWorkspace.stem(script);
      String sha = twins.agree(script);
      checked.put(name, sha);
      Path produced = w.out.resolve(name + ".trace");
      Path frozen = script.resolveSibling(name + ".sha256");
      Path published = script.resolveSibling(name + ".trace");
      boolean publish = Files.readAllLines(script).contains("# clientstep: publish-trace");
      if (freeze) {
        if (publish)
          Files.copy(produced, published, StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(frozen, sha + "\n", StandardCharsets.UTF_8);
        System.out.println("  froze seam " + name + ": " + sha);
        continue;
      }
      ClientstepWorkspace.require(Files.isRegularFile(frozen),
          "frozen seam hash missing: " + w.root.relativize(frozen));
      String expected = Files.readString(frozen, StandardCharsets.UTF_8).trim();
      if (!expected.equals(sha)) {
        System.out.println("  [DIFF jdk" + w.twin.major() + "] " + name + ": twins MATCH, jdk"
            + w.twin.major() + " sha256 " + sha + ", frozen " + expected);
        diffs.add(name);
        differ.put(name, expected);
        continue;
      }
      ClientstepWorkspace.require(!publish || (Files.isRegularFile(published)
          && Files.mismatch(published, produced) == -1),
          "published seam trace differs: " + w.root.relativize(published));
      System.out.println("  " + name + ": " + VerifyMode.agreement("4 processes, twins MATCH")
          + ", frozen sha256 " + sha + " (" + Files.readAllLines(produced).size() + " lines)");
    }
    ObservedHashes.write(w.root, entry, selector, w.twin.version(), checked, differ);
    if (!diffs.isEmpty())
      throw new IllegalStateException("client seams (" + w.game.id + "): " + diffs.size()
          + " script(s) diverged from frozen hashes: " + diffs);
    if (!selector.contains(":") && w.twin.recordsEvidence() && hasManifestEntry(w.root, entry))
      VerifyReceipt.write(w.root, entry, selector, "4/4 MATCH", checked, Map.of());
  }

  private static boolean hasManifestEntry(Path root, String entry) throws IOException {
    java.util.Properties manifest = new java.util.Properties();
    try (java.io.InputStream in = Files.newInputStream(root.resolve("evidence/manifest.properties"))) {
      manifest.load(in);
    }
    return manifest.containsKey(entry + ".pin");
  }

  private static List<Path> scripts(Path directory, Path root) throws IOException {
    ClientstepWorkspace.require(Files.isDirectory(directory),
        "no seam evidence directory under " + root.relativize(directory));
    try (Stream<Path> files = Files.list(directory)) {
      List<Path> list = new ArrayList<>(files.filter(p -> p.toString().endsWith(".script"))
          .sorted().toList());
      ClientstepWorkspace.require(!list.isEmpty(),
          "no seam scripts under " + root.relativize(directory));
      return list;
    }
  }
}
