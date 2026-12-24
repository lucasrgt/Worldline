import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Single-file JDK 21 entry point of the real-time oracle: wall-clock behaviour of the official Beta
 * 1.7.3 server and client, frozen as tolerance bands ({@code evidence/b1.7.3/vanilla/realtime/}).
 *
 * <pre>
 * java -Xmx1g oracles/realtime/RealtimeOracle.java check
 * java -Xmx1g oracles/realtime/RealtimeOracle.java verify [--runs N] [--server EXE] [--fast]
 * java -Xmx1g oracles/realtime/RealtimeOracle.java freeze [--runs N]
 * java -Xmx1g oracles/realtime/RealtimeOracle.java measure [--runs N] [--ablation ID] [--server EXE]
 * </pre>
 *
 * {@code check} reads only the frozen bands and never starts the game; the gate runs it. The other
 * modes run the official JARs from {@code local/artifacts} on the game JDK (JDK 21, or the one
 * {@code WORLDLINE_TWIN_JAVA} names) and need a quiet machine.
 */
public final class RealtimeOracle {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private static final List<String> SHARED = List.of("oracles/harness/HexDigest.java",
      "oracles/harness/BoundedSleep.java", "oracles/harness/GameSlots.java", "oracles/harness/SafeTreeDelete.java",
      "oracles/harness/VerifyMode.java", "oracles/harness/VerifyReceipt.java", "oracles/harness/TwinJava.java",
      "oracles/harness/GameJdk.java", "oracles/harness/JvmThroughput.java",
      "oracles/wire/proxy/WireDecoder.java", "oracles/wire/proxy/WireDecoderEntities.java",
      "oracles/wire/proxy/WireDecoderWorld.java", "oracles/wire/proxy/WirePacket.java",
      "oracles/wire/proxy/WireExternalCommand.java");

  private RealtimeOracle() {
  }

  public static void main(String[] arguments) {
    try {
      if (Runtime.version().feature() != 21)
        throw new IllegalStateException("real-time oracle is pinned to JDK 21");
      if (arguments.length == 0 || !List.of("check", "verify", "freeze", "measure").contains(arguments[0]))
        throw new IllegalArgumentException("usage: RealtimeOracle check|verify|freeze|measure [OPTIONS]");
      List<String> rest = new ArrayList<>(Arrays.asList(arguments));
      boolean fast = rest.remove("--fast") || "fast".equals(System.getenv("WORLDLINE_VERIFY"));
      if (fast && !rest.get(0).equals("verify") && !rest.get(0).equals("check"))
        throw new IllegalArgumentException(rest.get(0) + " refuses WORLDLINE_VERIFY=fast (verify only)");
      if (fast && rest.contains("--server"))
        throw new IllegalArgumentException("a candidate verify refuses WORLDLINE_VERIFY=fast");
      System.exit(new RealtimeOracle().execute(rest, fast));
    } catch (Exception error) {
      System.err.println("real-time oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private int execute(List<String> arguments, boolean fast) throws Exception {
    Path root = Path.of("").toAbsolutePath().normalize();
    Path out = root.resolve(".worldline/realtime");
    Path tools = root.resolve("oracles/realtime");
    Path runner = compile(root, out.resolve("classes/runner"), sources(tools.resolve("runner"), root), List.of());
    Path launcher = compile(root, out.resolve("classes/launcher"), listSources(tools.resolve("launcher")),
        List.of("--add-exports", ASM + "=ALL-UNNAMED"));
    boolean game = !arguments.get(0).equals("check");
    Path serverJar = game ? jar(root, "server") : root;
    Path clientJar = game ? jar(root, "client") : root;
    Path client = game ? compile(root, out.resolve("classes/client"), listSources(tools.resolve("client")),
        List.of("--release", "8", "-cp", clientJar.toString())) : root;
    List<String> command = new ArrayList<>(List.of(java("java"), "-Xmx1g", "-Djava.awt.headless=true", "-cp",
        runner.toString(), "RealtimeRunner", root.toString(), out.toString(), launcher.toString(),
        client.toString(), serverJar.toString(), clientJar.toString()));
    command.addAll(arguments);
    ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
    Map<String, String> environment = builder.environment();
    environment.remove("DISPLAY");
    environment.remove("WAYLAND_DISPLAY");
    environment.remove("XAUTHORITY");
    environment.put("WORLDLINE_JVM_DEFAULT_FLAGS", "0"); // real-time runs measure the game's own JVM defaults
    if (fast)
      environment.put("WORLDLINE_VERIFY", "fast");
    Process process = builder.start();
    if (!process.waitFor(4, TimeUnit.HOURS)) {
      process.destroyForcibly();
      throw new IllegalStateException("real-time runner timed out");
    }
    return process.exitValue();
  }

  private static List<Path> sources(Path directory, Path root) throws IOException {
    List<Path> sources = listSources(directory);
    for (String shared : SHARED)
      sources.add(root.resolve(shared));
    return sources;
  }

  private static List<Path> listSources(Path directory) throws IOException {
    try (Stream<Path> files = Files.list(directory)) {
      return new ArrayList<>(files.filter(path -> path.toString().endsWith(".java")).sorted().toList());
    }
  }

  /**
   * The official JAR of {@code games/b1.7.3/artifacts/minecraft-b1.7.3-ROLE.properties}; the runner checks its
   * SHA-256.
   */
  private static Path jar(Path root, String role) throws IOException {
    Properties descriptor = new Properties();
    try (var in = Files.newInputStream(root.resolve("games/b1.7.3/artifacts/minecraft-b1.7.3-" + role
        + ".properties"))) {
      descriptor.load(in);
    }
    Path jar = root.resolve(descriptor.getProperty("local.path")).toAbsolutePath().normalize();
    if (!Files.isRegularFile(jar))
      throw new IllegalStateException("official " + role + " JAR missing: " + jar);
    return jar;
  }

  /** Compiles {@code sources} into {@code target} unless a stamp of the same inputs is there. */
  private static Path compile(Path root, Path target, List<Path> sources, List<String> options) throws Exception {
    StringBuilder key = new StringBuilder(System.getProperty("java.version")).append(options);
    for (Path source : sources)
      key.append(root.relativize(source)).append(':').append(Files.size(source)).append(':')
          .append(Files.getLastModifiedTime(source).toMillis()).append('\n');
    Path stamp = target.resolve(".stamp");
    if (Files.isRegularFile(stamp) && Files.readString(stamp, StandardCharsets.UTF_8).equals(key.toString()))
      return target;
    if (Files.exists(target))
      run(List.of(java("java"), root.resolve("oracles/harness/SafeTreeDelete.java").toString(), target.toString(),
          root.resolve(".worldline").toString()), root);
    Files.createDirectories(target);
    List<String> javac = new ArrayList<>(List.of(java("javac"), "-J-Xmx1g", "-encoding", "UTF-8",
        "-Xlint:all,-options", "-Werror", "-d", target.toString()));
    // javac refuses to export a JDK package under --release; the client names its own release
    if (!options.contains("--add-exports") && !options.contains("--release"))
      javac.addAll(List.of("--release", "21"));
    javac.addAll(options);
    sources.forEach(source -> javac.add(source.toString()));
    run(javac, root);
    Files.writeString(stamp, key.toString(), StandardCharsets.UTF_8);
    return target;
  }

  private static void run(List<String> command, Path root) throws Exception {
    Process process = new ProcessBuilder(command).directory(root.toFile()).inheritIO().start();
    if (!process.waitFor(300, TimeUnit.SECONDS) || process.exitValue() != 0)
      throw new IllegalStateException(command.get(0) + " failed");
  }

  private static String java(String tool) {
    return Path.of(System.getProperty("java.home"), "bin", tool).toString();
  }
}
