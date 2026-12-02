import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Handles 4-process agreement checks, frozen evidence writing/verification, and recursive tree
 * utilities for SavesRunner.
 */
final class SavesEvidence {
  private SavesEvidence() {
  }

  static Map<String, String> agreeSchemas(String label, SchemaCollector[] collectors) {
    Map<String, String> base = collectors[0].renderAll();
    for (int index = 1; index < collectors.length; index++) {
      Map<String, String> other = collectors[index].renderAll();
      if (!base.equals(other)) {
        throw new IllegalStateException("schema mismatch for " + label + " between run 0 and "
            + index + " (keys " + base.keySet() + " vs " + other.keySet() + ")");
      }
    }
    return base;
  }

  static String agreeRoundTripDiff(List<WorldDigest.WorldSnapshot> before,
      List<WorldDigest.WorldSnapshot> after) throws IOException {
    String base = RoundTripDiff.compare(before.get(0), after.get(0));
    for (int index = 1; index < before.size(); index++) {
      String other = RoundTripDiff.compare(before.get(index), after.get(index));
      if (!base.equals(other)) {
        throw new IllegalStateException("roundtrip-diff mismatch between run 0 and " + index
            + ": " + firstDifference(base, other));
      }
    }
    return base;
  }

  static String renderIndex(List<SavesGameVersion.CaseSpec> cases, Map<String, String> digests,
      Map<String, String> diffs) {
    List<String> lines = new ArrayList<String>();
    lines.add("saves-index 1");
    for (SavesGameVersion.CaseSpec spec : cases) {
      lines.add("case " + spec.name() + " save-path=" + spec.savePath()
          + " digest_sha256=" + sha256(digests.get(spec.name())));
    }
    for (Map.Entry<String, String> entry : diffs.entrySet()) {
      String pathTag = entry.getKey().contains("-stop") ? "stop" : "save-all";
      lines.add("diff " + entry.getKey() + " save-path=" + pathTag
          + " sha256=" + sha256(entry.getValue()));
    }
    return String.join("\n", lines) + "\n";
  }

  static void freeze(Path root, Path evidenceDir, Path localDir,
      List<SavesGameVersion.CaseSpec> cases, Map<String, String> digests,
      Map<String, String> diffs, Map<String, String> schemas) throws IOException {
    Path schemasDir = evidenceDir.resolve("schemas");
    deleteTree(schemasDir);
    Files.createDirectories(schemasDir);
    for (SavesGameVersion.CaseSpec spec : cases) {
      String text = digests.get(spec.name());
      writeUtf8(evidenceDir.resolve(spec.name() + ".digest"), text);
      System.out.println("  froze " + spec.name() + " [save-path=" + spec.savePath()
          + "]: 4 processes MATCH, sha256 " + sha256(text));
    }
    for (Map.Entry<String, String> entry : diffs.entrySet()) {
      String diff = entry.getValue();
      String committed = diff;
      if (RoundTripDiffSummary.large(diff)) {
        Path local = localDir.resolve(entry.getKey());
        Files.createDirectories(localDir);
        writeUtf8(local, diff);
        committed = RoundTripDiffSummary.render(diff, slashes(root.relativize(local)));
        System.out.println("  kept the whole " + entry.getKey() + " at " + root.relativize(local)
            + "; the evidence file is its summary");
      }
      writeUtf8(evidenceDir.resolve(entry.getKey()), committed);
      System.out.println("  froze " + entry.getKey() + ": 4 processes MATCH, sha256 "
          + sha256(diff));
    }
    String indexText = renderIndex(cases, digests, diffs);
    writeUtf8(evidenceDir.resolve("index.txt"), indexText);
    System.out.println("  froze index.txt: sha256 " + sha256(indexText));
    for (Map.Entry<String, String> entry : schemas.entrySet()) {
      writeUtf8(schemasDir.resolve(entry.getKey()), entry.getValue());
    }
    System.out.println("  froze " + schemas.size() + " schema files under "
        + root.relativize(schemasDir));
  }

  static void verify(Path root, Path evidenceDir, Path localDir,
      List<SavesGameVersion.CaseSpec> cases, Map<String, String> digests,
      Map<String, String> diffs, Map<String, String> schemas, boolean collectAll)
      throws IOException {
    List<String> mismatches = new ArrayList<String>();
    for (SavesGameVersion.CaseSpec spec : cases) {
      Path frozen = evidenceDir.resolve(spec.name() + ".digest");
      requireFile(frozen);
      String expected = readUtf8(frozen);
      String actual = digests.get(spec.name());
      if (!expected.equals(actual)) {
        String msg = spec.name() + " diverged: actual sha256 " + sha256(actual)
            + " vs frozen " + sha256(expected) + " (" + firstDifference(expected, actual) + ")";
        if (!collectAll) {
          throw new IllegalStateException(msg);
        }
        System.out.println("  [DIFF] " + msg);
        mismatches.add(spec.name());
        continue;
      }
      System.out.println("  " + spec.name() + " [save-path=" + spec.savePath()
          + "]: " + VerifyMode.agreement("4 processes MATCH") + ", frozen sha256 " + sha256(actual));
    }
    for (Map.Entry<String, String> entry : diffs.entrySet()) {
      Path diffFile = evidenceDir.resolve(entry.getKey());
      requireFile(diffFile);
      String expectedDiff = readUtf8(diffFile);
      try {
        if (RoundTripDiffSummary.isSummary(expectedDiff)) {
          verifyLarge(root, localDir.resolve(entry.getKey()), expectedDiff, entry.getValue());
        } else if (!expectedDiff.equals(entry.getValue())) {
          throw new IllegalStateException(entry.getKey() + " diverged: actual sha256 "
              + sha256(entry.getValue()) + " vs frozen " + sha256(expectedDiff) + " ("
              + firstDifference(expectedDiff, entry.getValue()) + ")");
        }
        System.out.println("  " + entry.getKey() + ": " + VerifyMode.agreement("4 processes MATCH")
            + ", frozen sha256 " + sha256(entry.getValue()));
      } catch (IllegalStateException e) {
        if (!collectAll) {
          throw e;
        }
        System.out.println("  [DIFF] " + e.getMessage());
        mismatches.add(entry.getKey());
      }
    }
    Path indexFile = evidenceDir.resolve("index.txt");
    requireFile(indexFile);
    String expectedIndex = readUtf8(indexFile);
    String actualIndex = renderIndex(cases, digests, diffs);
    if (!expectedIndex.equals(actualIndex)) {
      String msg = "index.txt diverged: actual sha256 " + sha256(actualIndex)
          + " vs frozen " + sha256(expectedIndex);
      if (!collectAll) {
        throw new IllegalStateException(msg + " (" + firstDifference(expectedIndex, actualIndex) + ")");
      }
      System.out.println("  [DIFF] " + msg);
      mismatches.add("index.txt");
    } else {
      System.out.println("  index.txt: frozen sha256 " + sha256(actualIndex));
    }

    Path schemasDir = evidenceDir.resolve("schemas");
    List<String> existing = new ArrayList<String>();
    try (Stream<Path> stream = Files.list(schemasDir)) {
      for (Path p : stream.collect(Collectors.toList())) {
        if (Files.isRegularFile(p)) {
          existing.add(p.getFileName().toString());
        }
      }
    }
    Collections.sort(existing);
    List<String> produced = new ArrayList<String>(schemas.keySet());
    if (!existing.equals(produced)) {
      throw new IllegalStateException("schema file list mismatch: frozen=" + existing
          + " produced=" + produced);
    }
    int schemaDiffs = 0;
    for (Map.Entry<String, String> entry : schemas.entrySet()) {
      String expected = readUtf8(schemasDir.resolve(entry.getKey()));
      if (!expected.equals(entry.getValue())) {
        String msg = "schema diverged: " + entry.getKey() + " ("
            + firstDifference(expected, entry.getValue()) + ")";
        if (!collectAll) {
          throw new IllegalStateException(msg);
        }
        System.out.println("  [DIFF] " + msg);
        schemaDiffs++;
        mismatches.add("schema:" + entry.getKey());
      }
    }
    if (schemaDiffs == 0) {
      System.out.println("  schemas: " + VerifyMode.agreement("4 processes MATCH") + ", " + schemas.size()
          + " frozen files PASS");
    }
    if (!mismatches.isEmpty()) {
      throw new IllegalStateException("saves evidence diverged on " + mismatches.size()
          + " artifact(s): " + mismatches);
    }
  }

  /**
   * A diff committed as a summary: the whole local copy, when present, must carry the committed
   * hash and equal the run line for line; the run's summary (which holds the hash) must equal the
   * committed one either way.
   */
  private static void verifyLarge(Path root, Path local, String summary, String diff)
      throws IOException {
    String name = local.getFileName().toString();
    if (Files.isRegularFile(local)) {
      String whole = readUtf8(local);
      if (!sha256(whole).equals(RoundTripDiffSummary.fullSha256(summary))) {
        throw new IllegalStateException(root.relativize(local) + " does not have the committed "
            + "sha256 " + RoundTripDiffSummary.fullSha256(summary));
      }
      if (!whole.equals(diff)) {
        throw new IllegalStateException(name + " diverged (" + firstDifference(whole, diff) + ")");
      }
      System.out.println("  " + name + ": whole diff at " + root.relativize(local)
          + " has the committed sha256");
    } else {
      System.out.println("  " + name + ": no whole diff at " + root.relativize(local)
          + "; checking its summary and sha256");
    }
    String actual = RoundTripDiffSummary.render(diff, slashes(root.relativize(local)));
    if (!summary.equals(actual)) {
      throw new IllegalStateException(name + " summary diverged ("
          + firstDifference(summary, actual) + ")");
    }
  }

  private static String slashes(Path relative) {
    return relative.toString().replace('\\', '/');
  }

  static String readUtf8(Path path) throws IOException {
    return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
  }

  static void writeUtf8(Path path, String text) throws IOException {
    Files.write(path, text.getBytes(StandardCharsets.UTF_8));
  }

  static String sha256(String text) {
    return NbtModel.sha256Hex(text.getBytes(StandardCharsets.UTF_8));
  }

  static String firstDifference(String left, String right) {
    String[] a = left.split("\n", -1);
    String[] b = right.split("\n", -1);
    int min = Math.min(a.length, b.length);
    for (int index = 0; index < min; index++) {
      if (!a[index].equals(b[index])) {
        return "line " + (index + 1) + ": " + a[index] + " | " + b[index];
      }
    }
    return "length " + a.length + " vs " + b.length;
  }

  static void copyTree(Path source, Path target) throws IOException {
    Files.createDirectories(target);
    List<Path> children;
    try (Stream<Path> stream = Files.list(source)) {
      children = stream.sorted().collect(Collectors.toList());
    }
    for (Path child : children) {
      Path dest = target.resolve(child.getFileName());
      if (Files.isDirectory(child)) {
        copyTree(child, dest);
      } else {
        Files.copy(child, dest, StandardCopyOption.REPLACE_EXISTING);
      }
    }
  }

  static void copyMissingTree(Path source, Path target) throws IOException {
    if (!Files.isDirectory(source)) {
      return;
    }
    List<Path> children;
    try (Stream<Path> stream = Files.list(source)) {
      children = stream.sorted().collect(Collectors.toList());
    }
    for (Path child : children) {
      Path dest = target.resolve(child.getFileName());
      if (Files.isDirectory(child)) {
        copyMissingTree(child, dest);
      } else if (!Files.exists(dest)) {
        Files.createDirectories(dest.getParent());
        Files.copy(child, dest);
      }
    }
  }

  static void deleteTree(Path target) throws IOException {
    if (!Files.exists(target)) {
      return;
    }
    if (Files.isDirectory(target)) {
      List<Path> children;
      try (Stream<Path> stream = Files.list(target)) {
        children = stream.collect(Collectors.toList());
      }
      for (Path child : children) {
        deleteTree(child);
      }
    }
    Files.deleteIfExists(target);
  }

  private static void requireFile(Path file) {
    if (!Files.isRegularFile(file)) {
      throw new IllegalStateException("missing frozen evidence file: " + file);
    }
  }
}
