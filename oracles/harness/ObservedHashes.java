import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The hash every case of a verify or freeze produced, whether it matched its frozen hash or not:
 * {@code .worldline/observed/TARGET/COMMAND.properties}. A receipt is written only by a passing full run on
 * a JDK that records evidence; this dump is written by every run (fast or full, any game JDK) so that a
 * cross-JDK comparison (the release seal) reads each case's hash even when the run failed. It is a local
 * run output under the ignored {@code .worldline/}, never evidence: no gate, seal or proof reads it.
 *
 * <p>Keys: {@code target}, {@code command}, {@code mode} ({@code fast} files end in {@code -fast}),
 * {@code game.jdk} (the twin JVM), {@code jdk} (the harness),
 * {@code result} ({@code MATCH}, {@code DIFF} with the count, or {@code FROZE}), {@code cases},
 * {@code case.NAME=SHA256} for every case that produced a hash, and {@code frozen.NAME=SHA256} for each case
 * whose hash differs from the frozen one. A target is a manifest key ({@code 1.2.5/vanilla/wire}), with
 * {@code #mode} for a second mode of one entry, or an unpinned oracle ({@code render}, {@code census}).
 */
final class ObservedHashes {
  private ObservedHashes() {
  }

  /** Writes the dump; never throws, so a failing run still reports its own failure. */
  static void write(Path root, String target, String command, String gameJdk, Map<String, String> cases,
      Map<String, String> mismatches) {
    try {
      List<String> lines = new ArrayList<>();
      lines.add("schema=1");
      lines.add("target=" + target);
      lines.add("command=" + command);
      lines.add("mode=" + mode());
      lines.add("game.jdk=" + gameJdk);
      lines.add("jdk=" + System.getProperty("java.runtime.version"));
      lines.add("result=" + (command.contains("freeze") ? "FROZE"
          : mismatches.isEmpty() ? "MATCH" : "DIFF " + mismatches.size()));
      lines.add("cases=" + cases.size());
      for (Map.Entry<String, String> entry : new TreeMap<>(cases).entrySet())
        lines.add("case." + entry.getKey() + "=" + entry.getValue());
      for (Map.Entry<String, String> entry : new TreeMap<>(mismatches).entrySet())
        lines.add("frozen." + entry.getKey() + "=" + entry.getValue());
      Path file = file(root, target, command);
      Files.createDirectories(file.getParent());
      Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
      System.out.println("observed: " + root.relativize(file) + " (" + cases.size() + " cases, "
          + mismatches.size() + " differ from frozen)");
    } catch (IOException | RuntimeException error) {
      System.out.println("observed: could not write " + target + " " + command + ": " + error);
    }
  }

  /**
   * The frozen hash of each case whose frozen file (the first of {@code files} that exists) holds other text;
   * a file {@code comparable} rejects (a summary frozen in place of a large file) is left to the oracle.
   */
  static Map<String, String> differing(Map<String, String> cases, Function<String, List<Path>> files,
      Predicate<String> comparable) throws Exception {
    Map<String, String> differ = new TreeMap<>();
    for (Map.Entry<String, String> entry : cases.entrySet())
      for (Path file : files.apply(entry.getKey()))
        if (Files.isRegularFile(file)) {
          byte[] bytes = Files.readAllBytes(file);
          String sha = HexDigest.sha256Hex(bytes);
          if (comparable.test(new String(bytes, StandardCharsets.UTF_8)) && !sha.equals(entry.getValue()))
            differ.put(entry.getKey(), sha);
          break;
        }
    return differ;
  }

  static Path file(Path root, String target, String command) {
    return root.resolve(".worldline/observed").resolve(target.replace('#', '/'))
        .resolve(command.replaceAll("[^A-Za-z0-9.+-]", "-") + ("fast".equals(mode()) ? "-fast" : "")
            + ".properties");
  }

  /** {@code fast} under WORLDLINE_VERIFY=fast (VerifyMode), else {@code full}. */
  static String mode() {
    return "fast".equals(System.getenv("WORLDLINE_VERIFY")) ? "fast" : "full";
  }
}
