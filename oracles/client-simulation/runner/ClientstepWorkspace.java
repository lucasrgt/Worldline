import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Paths and process helpers shared by the client lockstep runner: repository root, per-game
 * output tree, RetroMCP workspace, official client JAR, and pinned JaCoCo JARs.
 */
final class ClientstepWorkspace {
  static final String HOME = "oracles/client-simulation";
  static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  /** The b1.7.3 evidence directory, which window mode (b1.7.3 only) reads. */
  static final String EVIDENCE = "evidence/b1.7.3/vanilla/client-simulation";
  final ClientstepGame game;
  final Path root = Paths.get("").toAbsolutePath().normalize();
  final Path out;
  final Path workspace;
  final boolean coverage = "1".equals(System.getenv("CLIENTSTEP_COVERAGE"));
  TwinJava twin;

  ClientstepWorkspace(ClientstepGame game) {
    this.game = game;
    this.out = game.out(root);
    this.workspace = game.workspace(root);
  }

  void resolveTwin() throws Exception {
    twin = TwinJava.resolve();
  }

  Path[] preRewritten(Path classes, String mode, List<String> propsMapped,
      List<String> propsOfficial) throws Exception {
    List<Path> extraCp = game.is125() ? List.of(classes.resolve("resources")) : List.of();
    Path mappedR8 = TwinJava.compileMappedRelease8(root, game.id, classes.resolve("mapped-r8"),
        true, extraCp);
    String is125 = Boolean.toString(game.is125());
    Path preMapped = TwinJava.runPreRewrite(root, classes.resolve("launcher"), propsMapped,
        "ClientstepRewriter", "clientstep", mappedR8, classes.resolve("pre-" + mode + "-mapped"),
        "net/minecraft/src/", is125);
    Path preOfficial = TwinJava.runPreRewrite(root, classes.resolve("launcher"), propsOfficial,
        "ClientstepRewriter", "clientstep", officialJar(),
        classes.resolve("pre-" + mode + "-official.jar"), "", is125);
    return new Path[] {preMapped, preOfficial};
  }

  Path officialJar() throws Exception {
    return game.officialJar(root);
  }

  /** Runs a tool to completion in the repository root; a non-zero exit fails with its output. */
  void run(List<String> command, int seconds) throws Exception {
    Process process = new ProcessBuilder(command).directory(root.toFile())
        .redirectErrorStream(true).start();
    String output = new String(readAll(process.getInputStream()), StandardCharsets.UTF_8);
    if (!process.waitFor(seconds, TimeUnit.SECONDS) || process.exitValue() != 0) {
      throw new IllegalStateException(command.get(0) + " failed:\n" + output);
    }
  }

  /** Deletes a tree inside the output directory without following links. */
  void delete(Path target) throws IOException {
    require(target.startsWith(out) && !target.equals(out), "refusing to delete " + target);
    SafeTreeDelete.delete(target);
  }

  /** The official server JAR of the game's server descriptor, its SHA-256 checked. */
  Path serverJar() throws Exception {
    java.util.Properties artifact = new java.util.Properties();
    String descriptor = game.is125() ? "games/1.2.5/artifacts/minecraft-1.2.5-server.properties"
        : "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties";
    Path properties = root.resolve(descriptor);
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
    Path jar = root.resolve("local/jacoco/"
        + (part.equals("agent") ? "org.jacoco.agent-0.8.12-runtime.jar"
            : "org.jacoco.cli-0.8.12-nodeps.jar"));
    require(Files.isRegularFile(jar),
        "JaCoCo 0.8.12 is missing: " + jar + " (see docs/reference/server-simulation.md)");
    return jar;
  }

  static byte[] readAll(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int n;
    while ((n = in.read(buffer)) >= 0) {
      out.write(buffer, 0, n);
    }
    return out.toByteArray();
  }

  static String readUtf8(Path path) throws IOException {
    return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
  }

  static void writeUtf8(Path path, String text) throws IOException {
    Files.write(path, text.getBytes(StandardCharsets.UTF_8));
  }

  static boolean sameBytes(Path left, Path right) throws IOException {
    return java.util.Arrays.equals(Files.readAllBytes(left), Files.readAllBytes(right));
  }

  static String stem(Path script) {
    String name = script.getFileName().toString();
    return name.endsWith(".script") ? name.substring(0, name.length() - ".script".length()) : name;
  }

  static String java(String tool) {
    return Paths.get(System.getProperty("java.home")).resolve("bin").resolve(tool).toString();
  }

  static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
