import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Paths and process helpers shared by the client lockstep runner: the repository root, the
 * {@code .worldline/clientstep} output tree, the RetroMCP workspace and the pinned JaCoCo JARs.
 */
final class ClientstepWorkspace {
  static final String HOME = "tools/harness/clientstep";
  static final String EVIDENCE = HOME + "/evidence";
  static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  final Path root = Path.of("").toAbsolutePath().normalize();
  final Path out = root.resolve(".worldline/clientstep");
  final Path workspace = root.resolve("local/workspaces/b1.7.3");
  final boolean coverage = "1".equals(System.getenv("CLIENTSTEP_COVERAGE"));

  /** Runs a tool to completion in the repository root; a non-zero exit fails with its output. */
  void run(List<String> command, int seconds) throws Exception {
    Process process = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true).start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    if (!process.waitFor(seconds, TimeUnit.SECONDS) || process.exitValue() != 0)
      throw new IllegalStateException(command.get(0) + " failed:\n" + output);
  }

  /** Deletes a tree inside the output directory without following links. */
  void delete(Path target) throws IOException {
    require(target.startsWith(out) && !target.equals(out), "refusing to delete " + target);
    SafeTreeDelete.delete(target);
  }

  /** The official server JAR of artifacts/minecraft-b1.7.3-server.properties, its SHA-256 checked. */
  Path serverJar() throws Exception {
    java.util.Properties artifact = new java.util.Properties();
    Path properties = root.resolve("artifacts/minecraft-b1.7.3-server.properties");
    try (java.io.InputStream in = Files.newInputStream(properties)) {
      artifact.load(in);
    }
    Path jar = root.resolve(artifact.getProperty("local.path"));
    require(Files.isRegularFile(jar), "the official server JAR is missing: " + jar);
    require(HexDigest.sha256Hex(Files.readAllBytes(jar)).equals(artifact.getProperty("expected.sha256")),
        "the official server JAR drifted: " + jar);
    return jar;
  }

  Path jacoco(String part) {
    Path jar = root.resolve("local/jacoco/" + (part.equals("agent") ? "org.jacoco.agent-0.8.12-runtime.jar"
        : "org.jacoco.cli-0.8.12-nodeps.jar"));
    require(Files.isRegularFile(jar), "JaCoCo 0.8.12 is missing: " + jar + " (see docs/SERVER_LOCKSTEP.md)");
    return jar;
  }

  static String stem(Path script) {
    String name = script.getFileName().toString();
    return name.endsWith(".script") ? name.substring(0, name.length() - ".script".length()) : name;
  }

  static String java(String tool) {
    return Path.of(System.getProperty("java.home")).resolve("bin").resolve(tool).toString();
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
