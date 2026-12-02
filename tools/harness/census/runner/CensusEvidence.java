import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/** Compares, verifies, and freezes entity/item census TSV evidence files. */
final class CensusEvidence {
  static final List<String> RELATIVE_FILES = List.of(
      "entities/attributes.tsv",
      "entities/drops.tsv",
      "entities/combat.tsv",
      "entities/knockback.tsv",
      "entities/despawn.tsv",
      "entities/spawn_conditions.tsv",
      "entities/biome_spawns.tsv",
      "entities/manifest.tsv",
      "items/attributes.tsv",
      "items/tool_mining.tsv",
      "items/use_behavior.tsv",
      "items/crafting.tsv",
      "items/crafting_summary.tsv",
      "items/manifest.tsv");

  private CensusEvidence() {
  }

  static void agreeAll(List<Path> runOutputs) throws Exception {
    CensusProcess.require(runOutputs.size() == VerifyMode.count(4), "expected " + VerifyMode.count(4)
        + " twin output directories");
    Path baseline = runOutputs.get(0);
    for (String rel : RELATIVE_FILES) {
      Path baseFile = baseline.resolve(rel);
      CensusProcess.require(Files.isRegularFile(baseFile), "missing output file: " + baseFile);
      for (int index = 1; index < runOutputs.size(); index++) {
        Path other = runOutputs.get(index).resolve(rel);
        CensusProcess.require(Files.isRegularFile(other), "missing output file: " + other);
        if (Files.mismatch(baseFile, other) != -1L) {
          throw new IllegalStateException("twin mismatch on " + rel + " (run 0 vs run "
              + index + "): " + firstDiff(baseFile, other));
        }
      }
    }
  }

  static void freeze(Path censusRoot, Path agreedOutput) throws Exception {
    for (String rel : RELATIVE_FILES) {
      Path src = agreedOutput.resolve(rel);
      Path dst = censusRoot.resolve(rel);
      Files.createDirectories(dst.getParent());
      Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
      String sha = HexDigest.sha256Hex(Files.readAllBytes(dst));
      long rows = countDataRows(dst);
      System.out.println("  froze behavior/functional-census/" + rel
          + " (rows=" + rows + ", sha256=" + sha + ")");
    }
  }

  static void verify(Path censusRoot, Path agreedOutput, boolean collectAll) throws Exception {
    List<String> diffs = new java.util.ArrayList<>();
    for (String rel : RELATIVE_FILES) {
      Path actual = agreedOutput.resolve(rel);
      Path expected = censusRoot.resolve(rel);
      CensusProcess.require(Files.isRegularFile(expected),
          "missing frozen census file: behavior/functional-census/" + rel);
      String sha = HexDigest.sha256Hex(Files.readAllBytes(actual));
      long rows = countDataRows(actual);
      if (Files.mismatch(expected, actual) != -1L) {
        String expSha = HexDigest.sha256Hex(Files.readAllBytes(expected));
        String msg = "behavior/functional-census/" + rel + " diverged: actual sha256 " + sha
            + " vs frozen " + expSha + " (" + firstDiff(expected, actual) + ")";
        if (!collectAll) {
          throw new IllegalStateException(msg);
        }
        System.out.println("  [DIFF] " + msg);
        diffs.add(rel);
        continue;
      }
      System.out.println("  behavior/functional-census/" + rel
          + ": 4 processes MATCH (rows=" + rows + ", sha256=" + sha + ")");
    }
    if (!diffs.isEmpty()) {
      throw new IllegalStateException("census diverged on " + diffs.size() + " file(s): " + diffs);
    }
  }

  private static long countDataRows(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    return Math.max(0L, lines.size() - 1L);
  }

  private static String firstDiff(Path left, Path right) throws IOException {
    List<String> a = Files.readAllLines(left, StandardCharsets.UTF_8);
    List<String> b = Files.readAllLines(right, StandardCharsets.UTF_8);
    for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
      if (!a.get(i).equals(b.get(i))) {
        return "line " + (i + 1) + ": " + a.get(i) + " | " + b.get(i);
      }
    }
    return "line " + (Math.min(a.size(), b.size()) + 1) + ": length " + a.size() + " vs "
        + b.size();
  }
}
