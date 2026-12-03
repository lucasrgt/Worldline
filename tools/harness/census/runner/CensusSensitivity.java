import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Runs control and mutated mapped census twins and concatenates the 14 frozen TSVs. */
final class CensusSensitivity {
  private CensusSensitivity() {}

  interface Launcher {
    Process launch(Path workDir, Path outputDir, Path log, List<String> options) throws Exception;
  }

  static void run(Path root, String selector, Launcher launcher) throws Exception {
    String name = SensitivityRun.caseName(selector);
    if (!"all".equals(name)) {
      throw new IllegalArgumentException("unknown census sensitivity case: " + name);
    }
    Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    SensitivityRun.pair(mappedBin, (dir, options) -> {
      Path workDir = Files.createDirectory(dir.resolve("work"));
      Path outputDir = Files.createDirectory(dir.resolve("output"));
      Path log = dir.resolve("census.log");
      Process child = launcher.launch(workDir, outputDir, log, options);
      if (!child.waitFor(600, java.util.concurrent.TimeUnit.SECONDS)) {
        CensusProcess.destroyTree(child);
        throw new IllegalStateException("census sensitivity timed out");
      }
      if (child.exitValue() != 0) {
        String text = Files.readString(log, StandardCharsets.UTF_8);
        throw new IllegalStateException("census sensitivity failed (exit " + child.exitValue()
            + "):\n" + text);
      }
      StringBuilder combined = new StringBuilder();
      for (String rel : CensusEvidence.RELATIVE_FILES) {
        combined.append("=== ").append(rel).append(" ===\n");
        combined.append(Files.readString(outputDir.resolve(rel), StandardCharsets.UTF_8));
      }
      Files.writeString(dir.resolve("observation"), combined.toString(), StandardCharsets.UTF_8);
    });
  }
}
