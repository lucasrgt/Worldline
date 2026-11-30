import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
    for (int index = 1; index < 4; index++) {
      String other = RoundTripDiff.compare(before.get(index), after.get(index));
      if (!base.equals(other)) {
        throw new IllegalStateException("roundtrip-diff mismatch between run 0 and " + index
            + ": " + firstDifference(base, other));
      }
    }
    return base;
  }

  static String renderIndex(List<SavesRunner.CaseSpec> cases, Map<String, String> digests,
      Map<String, String> diffs) {
    List<String> lines = new ArrayList<>();
    lines.add("saves-index 1");
    for (SavesRunner.CaseSpec spec : cases) {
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

  static void freeze(Path root, Path evidenceDir, List<SavesRunner.CaseSpec> cases,
      Map<String, String> digests, Map<String, String> diffs, Map<String, String> schemas)
      throws IOException {
    Path schemasDir = evidenceDir.resolve("schemas");
    deleteTree(schemasDir);
    Files.createDirectories(schemasDir);
    for (SavesRunner.CaseSpec spec : cases) {
      String text = digests.get(spec.name());
      Files.writeString(evidenceDir.resolve(spec.name() + ".digest"), text,
          StandardCharsets.UTF_8);
      System.out.println("  froze " + spec.name() + " [save-path=" + spec.savePath()
          + "]: 4 processes MATCH, sha256 " + sha256(text));
    }
    for (Map.Entry<String, String> entry : diffs.entrySet()) {
      Files.writeString(evidenceDir.resolve(entry.getKey()), entry.getValue(),
          StandardCharsets.UTF_8);
      System.out.println("  froze " + entry.getKey() + ": 4 processes MATCH, sha256 "
          + sha256(entry.getValue()));
    }
    String indexText = renderIndex(cases, digests, diffs);
    Files.writeString(evidenceDir.resolve("index.txt"), indexText, StandardCharsets.UTF_8);
    System.out.println("  froze index.txt: sha256 " + sha256(indexText));
    for (Map.Entry<String, String> entry : schemas.entrySet()) {
      Files.writeString(schemasDir.resolve(entry.getKey()), entry.getValue(),
          StandardCharsets.UTF_8);
    }
    System.out.println("  froze " + schemas.size() + " schema files under "
        + root.relativize(schemasDir));
  }

  static void verify(Path evidenceDir, List<SavesRunner.CaseSpec> cases,
      Map<String, String> digests, Map<String, String> diffs, Map<String, String> schemas)
      throws IOException {
    for (SavesRunner.CaseSpec spec : cases) {
      Path frozen = evidenceDir.resolve(spec.name() + ".digest");
      requireFile(frozen);
      String expected = Files.readString(frozen, StandardCharsets.UTF_8);
      String actual = digests.get(spec.name());
      if (!expected.equals(actual)) {
        throw new IllegalStateException(spec.name() + " diverged from frozen digest ("
            + firstDifference(expected, actual) + ")");
      }
      System.out.println("  " + spec.name() + " [save-path=" + spec.savePath()
          + "]: 4 processes MATCH, frozen sha256 " + sha256(actual));
    }
    for (Map.Entry<String, String> entry : diffs.entrySet()) {
      Path diffFile = evidenceDir.resolve(entry.getKey());
      requireFile(diffFile);
      String expectedDiff = Files.readString(diffFile, StandardCharsets.UTF_8);
      if (!expectedDiff.equals(entry.getValue())) {
        throw new IllegalStateException(entry.getKey() + " diverged ("
            + firstDifference(expectedDiff, entry.getValue()) + ")");
      }
      System.out.println("  " + entry.getKey() + ": 4 processes MATCH, frozen sha256 "
          + sha256(entry.getValue()));
    }
    Path indexFile = evidenceDir.resolve("index.txt");
    requireFile(indexFile);
    String expectedIndex = Files.readString(indexFile, StandardCharsets.UTF_8);
    String actualIndex = renderIndex(cases, digests, diffs);
    if (!expectedIndex.equals(actualIndex)) {
      throw new IllegalStateException("index.txt diverged ("
          + firstDifference(expectedIndex, actualIndex) + ")");
    }
    System.out.println("  index.txt: frozen sha256 " + sha256(actualIndex));

    Path schemasDir = evidenceDir.resolve("schemas");
    List<String> existing;
    try (Stream<Path> stream = Files.list(schemasDir)) {
      existing = stream.filter(Files::isRegularFile)
          .map(p -> p.getFileName().toString()).sorted().toList();
    }
    List<String> produced = new ArrayList<>(schemas.keySet());
    if (!existing.equals(produced)) {
      throw new IllegalStateException("schema file list mismatch: frozen=" + existing
          + " produced=" + produced);
    }
    for (Map.Entry<String, String> entry : schemas.entrySet()) {
      String expected = Files.readString(schemasDir.resolve(entry.getKey()),
          StandardCharsets.UTF_8);
      if (!expected.equals(entry.getValue())) {
        throw new IllegalStateException("schema diverged: " + entry.getKey() + " ("
            + firstDifference(expected, entry.getValue()) + ")");
      }
    }
    System.out.println("  schemas: 4 processes MATCH, " + schemas.size() + " frozen files PASS");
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
      children = stream.sorted().toList();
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

  static void deleteTree(Path target) throws IOException {
    if (!Files.exists(target)) {
      return;
    }
    if (Files.isDirectory(target)) {
      List<Path> children;
      try (Stream<Path> stream = Files.list(target)) {
        children = stream.toList();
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
