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

  static void freeze(Path root, Path evidenceDir, List<String> cases, Map<String, String> digests,
      String roundTripDiff, Map<String, String> schemas) throws IOException {
    Path schemasDir = evidenceDir.resolve("schemas");
    deleteTree(schemasDir);
    Files.createDirectories(schemasDir);
    for (String caseName : cases) {
      String text = digests.get(caseName);
      Files.writeString(evidenceDir.resolve(caseName + ".digest"), text, StandardCharsets.UTF_8);
      System.out.println("  froze " + caseName + ": 4 processes MATCH, sha256 " + sha256(text));
    }
    Files.writeString(evidenceDir.resolve("roundtrip-diff.txt"), roundTripDiff,
        StandardCharsets.UTF_8);
    System.out.println("  froze roundtrip-diff.txt: 4 processes MATCH, sha256 "
        + sha256(roundTripDiff));
    for (Map.Entry<String, String> entry : schemas.entrySet()) {
      Files.writeString(schemasDir.resolve(entry.getKey()), entry.getValue(),
          StandardCharsets.UTF_8);
    }
    System.out.println("  froze " + schemas.size() + " schema files under "
        + root.relativize(schemasDir));
  }

  static void verify(Path evidenceDir, List<String> cases, Map<String, String> digests,
      String roundTripDiff, Map<String, String> schemas) throws IOException {
    for (String caseName : cases) {
      Path frozen = evidenceDir.resolve(caseName + ".digest");
      requireFile(frozen);
      String expected = Files.readString(frozen, StandardCharsets.UTF_8);
      String actual = digests.get(caseName);
      if (!expected.equals(actual)) {
        throw new IllegalStateException(caseName + " diverged from frozen digest ("
            + firstDifference(expected, actual) + ")");
      }
      System.out.println("  " + caseName + ": 4 processes MATCH, frozen sha256 " + sha256(actual));
    }
    Path diffFile = evidenceDir.resolve("roundtrip-diff.txt");
    requireFile(diffFile);
    String expectedDiff = Files.readString(diffFile, StandardCharsets.UTF_8);
    if (!expectedDiff.equals(roundTripDiff)) {
      throw new IllegalStateException("roundtrip-diff.txt diverged ("
          + firstDifference(expectedDiff, roundTripDiff) + ")");
    }
    System.out.println("  roundtrip-diff: 4 processes MATCH, frozen sha256 "
        + sha256(roundTripDiff));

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
