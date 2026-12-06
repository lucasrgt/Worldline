import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Reads and writes frozen {@code wire-trace 2} evidence and client-state checkpoints under
 * {@code evidence/b1.7.3/vanilla/wire/}. Never stores raw chunk payloads.
 */
final class WireEvidence {
  private final Path evidenceDir;

  static void writeRecord(Path dir, WireRunner.SessionRun run) throws Exception {
    Files.createDirectories(dir);
    Files.writeString(dir.resolve("raw.trace"), run.norm().rawDumpText, StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("session.trace"), run.norm().traceText, StandardCharsets.UTF_8);
    String sha = HexDigest.sha256Hex(run.norm().traceText.getBytes(StandardCharsets.UTF_8));
    Files.writeString(dir.resolve("session.sha256"), sha + "\n", StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("client-state.txt"), run.clientState(), StandardCharsets.UTF_8);
  }

  WireEvidence(Path root) {
    this(root, "b1.7.3", false);
  }

  WireEvidence(Path root, String game, boolean multi) {
    this(root, game, multi ? "multi" : "base");
  }

  WireEvidence(Path root, String game, String session) {
    Path base = root.resolve("evidence/b1.7.3/vanilla/wire");
    if ("b1.7.3".equals(game) && "base".equals(session)) {
      this.evidenceDir = base;
    } else if ("1.2.5".equals(game) && "base".equals(session)) {
      this.evidenceDir = base.resolve("1.2.5");
    } else {
      this.evidenceDir = base.resolve(game + "-" + session);
    }
  }

  Path directory() {
    return evidenceDir;
  }

  void write(String traceText, String stateText) throws Exception {
    Files.createDirectories(evidenceDir);
    String traceSha = HexDigest.sha256Hex(traceText.getBytes(StandardCharsets.UTF_8));
    String stateSha = HexDigest.sha256Hex(stateText.getBytes(StandardCharsets.UTF_8));
    Files.writeString(evidenceDir.resolve("session.trace"), traceText, StandardCharsets.UTF_8);
    Files.writeString(evidenceDir.resolve("session.sha256"), traceSha + "\n",
        StandardCharsets.UTF_8);
    Files.writeString(evidenceDir.resolve("client-state.txt"), stateText, StandardCharsets.UTF_8);
    Files.writeString(evidenceDir.resolve("client-state.sha256"), stateSha + "\n",
        StandardCharsets.UTF_8);
  }

  Frozen read() throws Exception {
    Path traceFile = evidenceDir.resolve("session.trace");
    Path traceShaFile = evidenceDir.resolve("session.sha256");
    Path stateFile = evidenceDir.resolve("client-state.txt");
    Path stateShaFile = evidenceDir.resolve("client-state.sha256");
    requireFile(traceFile);
    requireFile(traceShaFile);
    requireFile(stateFile);
    requireFile(stateShaFile);
    String trace = Files.readString(traceFile, StandardCharsets.UTF_8);
    String traceSha = Files.readString(traceShaFile, StandardCharsets.UTF_8).trim();
    String actualTraceSha = HexDigest.sha256Hex(trace.getBytes(StandardCharsets.UTF_8));
    if (!traceSha.equals(actualTraceSha)) {
      throw new IllegalStateException("frozen session.trace SHA-256 mismatch: "
          + actualTraceSha + " != " + traceSha);
    }
    String state = Files.readString(stateFile, StandardCharsets.UTF_8);
    String stateSha = Files.readString(stateShaFile, StandardCharsets.UTF_8).trim();
    String actualStateSha = HexDigest.sha256Hex(state.getBytes(StandardCharsets.UTF_8));
    if (!stateSha.equals(actualStateSha)) {
      throw new IllegalStateException("frozen client-state.txt SHA-256 mismatch: "
          + actualStateSha + " != " + stateSha);
    }
    return new Frozen(trace, traceSha, state, stateSha);
  }

  static void verifyOfficialJar(Path root, String propRel, Path jar) throws Exception {
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve(propRel))) {
      props.load(in);
    }
    String expected = props.getProperty("expected.sha256");
    String actual = HexDigest.sha256Hex(Files.readAllBytes(jar));
    if (!expected.equals(actual)) {
      throw new IllegalStateException("SHA-256 mismatch for " + jar);
    }
  }

  static void deleteTree(Path target) throws IOException {
    if (!Files.exists(target)) {
      return;
    }
    try (Stream<Path> walk = Files.walk(target)) {
      for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
        Files.deleteIfExists(p);
      }
    }
  }

  private static void requireFile(Path p) throws IOException {
    if (!Files.isRegularFile(p)) {
      throw new IOException("frozen evidence file missing: " + p + " (run freeze first)");
    }
  }

  record Frozen(String trace, String traceSha, String state, String stateSha) {
  }
}
