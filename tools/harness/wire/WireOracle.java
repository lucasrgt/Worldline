import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Single-file JEP 330 entry point for the Worldline Wire-Transcript Oracle (JDK 21).
 *
 * <pre>
 * java tools/harness/wire/WireOracle.java verify [--game b1.7.3|1.2.5] [--multi|--session NAME|--all]
 * java tools/harness/wire/WireOracle.java freeze [--game b1.7.3|1.2.5] [--multi|--session NAME|--all]
 * java tools/harness/wire/WireOracle.java replay-verify [--fast]
 * java tools/harness/wire/WireOracle.java replay-freeze
 * java tools/harness/wire/WireOracle.java furnace-handoff [--server EXE]
 * java tools/harness/wire/WireOracle.java record [--game b1.7.3|1.2.5] [--multi|--session NAME] [--free] [--out DIR]
 * java tools/harness/wire/WireOracle.java compare A/session.trace B/session.trace
 * java tools/harness/wire/WireOracle.java verify [--game b1.7.3|1.2.5] --server &lt;exe&gt;
 * java tools/harness/wire/WireOracle.java verify [--game b1.7.3|1.2.5] --client &lt;cmd&gt;
 * java tools/harness/wire/WireOracle.java verify [--multi] --stepped-server &lt;exe&gt;
 * java tools/harness/wire/WireOracle.java selftest
 * </pre>
 */
public final class WireOracle {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private final Path root = Path.of("").toAbsolutePath().normalize();
  private final Path wireDir = root.resolve("tools/harness/wire");
  private final Path out = root.resolve(".worldline/wire");

  public static void main(String[] arguments) {
    try {
      if (Runtime.version().feature() != 21) {
        throw new IllegalStateException(
            "wire oracle is pinned to JDK 21 (found JDK " + Runtime.version().feature() + ")");
      }
      if (arguments.length == 0) {
        throw new IllegalArgumentException(
            "usage: java tools/harness/wire/WireOracle.java "
                + "<verify|freeze|replay-verify|replay-freeze|replay-report|replay-case|record|"
                + "login-marker|selftest|compare|furnace-handoff|furnace-stepped>"
                + " [--game b1.7.3|1.2.5] [--multi|--session NAME|--all] [--free]"
                + " [--server <exe>|--stepped-server <exe>] [--client <cmd>]"
                + " [--client-timeout SECONDS] [--out DIR]");
      }
      List<String> rest = new ArrayList<>(Arrays.asList(arguments));
      boolean fast = rest.remove("--fast") || "fast".equals(System.getenv("WORLDLINE_VERIFY"));
      if (fast && ((!"verify".equals(rest.get(0)) && !"replay-verify".equals(rest.get(0)))
          || rest.contains("--server") || rest.contains("--stepped-server")
          || rest.contains("--client"))) {
        throw new IllegalArgumentException(String.join(" ", rest)
            + " refuses WORLDLINE_VERIFY=fast (official verify only)");
      }
      new WireOracle().execute(rest.toArray(String[]::new), fast);
    } catch (Exception error) {
      System.err.println("wire oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String[] arguments, boolean fast) throws Exception {
    Files.createDirectories(out);
    String mode = arguments[0];
    String game = parseGame(arguments);
    Path clientJar = jarPath("artifacts/minecraft-" + game + "-client.properties");
    Path serverJar = jarPath("artifacts/minecraft-" + game + "-server.properties");
    int clientWait = clientTimeout(arguments);
    Path classes = build(clientJar, serverJar, game,
        "selftest".equals(mode) || "compare".equals(mode));
    boolean sensitivity = mode.startsWith("sensitivity-");
    boolean reportMode = "replay-report".equals(mode) || "replay-case".equals(mode);
    String runnerMain = reportMode ? "WireReportRunner"
        : sensitivity ? "WireSensitivityRunner" : "WireRunner";
    List<String> cmd = new ArrayList<>(List.of(
        javaTool("java"),
        "-Xms64m", "-Xmx1g",
        "-Djava.awt.headless=true"));
    String timeoutProp = System.getProperty("worldline.wire.client.timeout.seconds");
    if (timeoutProp != null && !timeoutProp.isBlank()) {
      cmd.add("-Dworldline.wire.client.timeout.seconds=" + timeoutProp.trim());
    }
    cmd.addAll(List.of(
        "-cp", classes.resolve("proxy").toString(),
        runnerMain,
        root.toString(),
        out.toString(),
        classes.toString(),
        clientJar.toString(),
        serverJar.toString(),
        game));
    cmd.addAll(Arrays.asList(arguments));
    ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).inheritIO();
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    if (fast) {
      pb.environment().put("WORLDLINE_VERIFY", "fast");
    }
    Process process = pb.start();
    // Each furnace/replay leg bounds its own startup, client and save after acquiring host slots.
    int extraClientWait = Math.max(0, clientWait - 120);
    int exit = sensitivity || "furnace-stepped".equals(mode) || mode.startsWith("replay-")
        ? process.waitFor()
        : waitFor(process, "login-marker".equals(mode)
            ? 3600 : 600 + candidateStartup(arguments) + extraClientWait);
    if (exit != 0) {
      System.exit(exit);
    }
  }

  private static String parseGame(String[] arguments) {
    for (int i = 1; i < arguments.length - 1; i++) {
      if ("--game".equals(arguments[i])) {
        String g = arguments[i + 1];
        if (!"b1.7.3".equals(g) && !"1.2.5".equals(g)) {
          throw new IllegalArgumentException("unsupported --game: " + g);
        }
        return g;
      }
    }
    return "b1.7.3";
  }

  private Path build(Path clientJar, Path serverJar, String game, boolean proxyOnly)
      throws Exception {
    Path classes = out.resolve("classes");
    List<Path> proxySrc = new ArrayList<>(sources(wireDir.resolve("proxy")));
    proxySrc.add(root.resolve("tools/harness/HexDigest.java"));
    proxySrc.add(root.resolve("tools/harness/SensitivityRun.java"));
    proxySrc.add(root.resolve("tools/harness/BoundedSleep.java"));
    proxySrc.add(root.resolve("tools/harness/JvmThroughput.java"));
    proxySrc.add(root.resolve("tools/harness/VerifyMode.java"));
    proxySrc.add(root.resolve("tools/harness/GameSlots.java"));
    proxySrc.add(root.resolve("tools/harness/VerifyReceipt.java"));
    proxySrc.add(root.resolve("tools/harness/TwinJava.java"));
    proxySrc.add(root.resolve("tools/harness/GameJdk.java"));
    proxySrc.add(root.resolve("tools/harness/ObservedHashes.java"));
    proxySrc.add(root.resolve("tools/harness/saves/inspector/NbtModel.java"));
    proxySrc.add(root.resolve("tools/harness/saves/inspector/NbtCodec.java"));
    proxySrc.add(root.resolve("tools/harness/saves/inspector/RegionInspector.java"));
    proxySrc.add(root.resolve("tools/harness/saves/inspector/SchemaCollector.java"));
    List<Path> syncSrc = new ArrayList<>(sources(wireDir.resolve("sync")));
    syncSrc.add(root.resolve("tools/harness/BoundedSleep.java"));
    List<Path> launcherSrc = new ArrayList<>();
    List<Path> multiHostSrc = new ArrayList<>();
    for (Path p : sources(wireDir.resolve("launcher"))) {
      if (p.getFileName().toString().startsWith("WireMulti")) {
        multiHostSrc.add(p);
      } else {
        launcherSrc.add(p);
      }
    }
    List<Path> headlessSrc = new ArrayList<>();
    headlessSrc.addAll(sources(root.resolve("adapters/b173-client/headless-src/org/lwjgl/input")));
    headlessSrc.addAll(sources(root.resolve("adapters/b173-client/headless-src/org/lwjgl/opengl")));
    headlessSrc.addAll(walkSources(wireDir.resolve("headless")));
    boolean is125 = "1.2.5".equals(game);
    String srvDir = is125 ? "server125" : "server";
    String cliDir = is125 ? "client125" : "client";
    List<Path> serverSrc = sources(wireDir.resolve(srvDir));
    List<Path> clientSrc = new ArrayList<>(sources(wireDir.resolve(cliDir)));
    // one stamp for the last build: its mode, the JDK, and the size and time of every input
    StringBuilder key = new StringBuilder(game).append(proxyOnly ? " proxy\n" : " full\n")
        .append(System.getProperty("java.home")).append(' ').append(System.getProperty("java.vm.version"));
    List<Path> inputs = new ArrayList<>(List.of(wireDir.resolve("WireOracle.java"), clientJar, serverJar));
    for (List<Path> group : List.of(proxySrc, syncSrc, launcherSrc, multiHostSrc,
        headlessSrc, serverSrc, clientSrc)) {
      inputs.addAll(group);
    }
    for (Path input : inputs) {
      key.append('\n').append(input).append(' ').append(Files.size(input)).append(' ')
          .append(Files.getLastModifiedTime(input).toMillis());
    }
    Path stamp = out.resolve("classes.stamp");
    if (Files.isRegularFile(stamp) && Files.readString(stamp).equals(key.toString())) {
      return classes;
    }
    Files.deleteIfExists(stamp);
    deleteTree(classes);
    javac(classes.resolve("proxy"), null, proxySrc, false, "21");
    if (!proxyOnly) {
      javac(classes.resolve("sync"), null, syncSrc, false, "8");
      javac(classes.resolve("launcher"), classes.resolve("sync").toString(), launcherSrc, true, "21");
      javac(classes.resolve("multihost"), classes.resolve("sync").toString(), multiHostSrc, false, "8");
      javac(classes.resolve("headless"), null, headlessSrc, false, "8");
      String syncCp = classes.resolve("sync").toString();
      String srvCp = syncCp + java.io.File.pathSeparator + serverJar;
      javac(classes.resolve(srvDir), srvCp, serverSrc, false, "8");
      String clientCp = syncCp + java.io.File.pathSeparator + classes.resolve("headless")
          + java.io.File.pathSeparator + clientJar;
      javac(classes.resolve(cliDir), clientCp, clientSrc, false, "8");
    }
    Files.writeString(stamp, key.toString());
    return classes;
  }

  private void javac(Path output, String classpath, List<Path> sources, boolean internalAsm,
      String release) throws Exception {
    Files.createDirectories(output);
    List<String> cmd = new ArrayList<>(List.of(
        javaTool("javac"), "-J-Xmx1g", "-encoding", "UTF-8", "-Xlint:all,-options", "-Werror",
        "-d", output.toString()));
    if (internalAsm) {
      cmd.addAll(List.of(
          "--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    } else {
      cmd.addAll(List.of("--release", release));
    }
    if (classpath != null) {
      cmd.addAll(List.of("-cp", classpath));
    }
    for (Path source : sources) {
      cmd.add(source.toString());
    }
    ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).inheritIO();
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    int exit = waitFor(pb.start(), 180);
    if (exit != 0) {
      throw new IllegalStateException("javac failed for " + output + " (exit " + exit + ")");
    }
  }

  private Path jarPath(String propRel) throws IOException {
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve(propRel))) {
      props.load(in);
    }
    Path jar = root.resolve(props.getProperty("local.path")).toAbsolutePath().normalize();
    if (!Files.isRegularFile(jar)) {
      throw new IllegalStateException("official JAR missing: " + jar);
    }
    return jar;
  }

  private static List<Path> sources(Path dir) throws IOException {
    try (Stream<Path> files = Files.list(dir)) {
      return new ArrayList<>(
          files.filter(p -> p.toString().endsWith(".java")).sorted().toList());
    }
  }

  private static List<Path> walkSources(Path dir) throws IOException {
    try (Stream<Path> files = Files.walk(dir)) {
      return new ArrayList<>(
          files.filter(p -> p.toString().endsWith(".java")).sorted().toList());
    }
  }

  private static void deleteTree(Path target) throws IOException {
    if (!Files.exists(target)) {
      return;
    }
    try (Stream<Path> walk = Files.walk(target)) {
      for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
        Files.deleteIfExists(p);
      }
    }
  }

  /** The extra startup budget a candidate server run declares in WORLDLINE_CANDIDATE_STARTUP_SECONDS. */
  private static int candidateStartup(String[] arguments) {
    String raw = System.getenv("WORLDLINE_CANDIDATE_STARTUP_SECONDS");
    boolean candidate = Arrays.asList(arguments).contains("--server")
        || Arrays.asList(arguments).contains("--stepped-server");
    return candidate && raw != null && !raw.isBlank() ? Integer.parseInt(raw.trim()) : 0;
  }

  private static int clientTimeout(String[] arguments) {
    for (int i = 1; i < arguments.length; i++) {
      if ("--client-timeout".equals(arguments[i])) {
        if (i + 1 >= arguments.length) {
          throw new IllegalArgumentException("--client-timeout requires SECONDS (1-3600)");
        }
        return parseClientTimeout(arguments[++i], "--client-timeout");
      }
    }
    String prop = System.getProperty("worldline.wire.client.timeout.seconds");
    if (prop != null && !prop.isBlank()) {
      return parseClientTimeout(prop, "-Dworldline.wire.client.timeout.seconds");
    }
    String env = System.getenv("WORLDLINE_WIRE_CLIENT_TIMEOUT_SECONDS");
    if (env != null && !env.isBlank()) {
      return parseClientTimeout(env, "WORLDLINE_WIRE_CLIENT_TIMEOUT_SECONDS");
    }
    return 120;
  }

  private static int parseClientTimeout(String raw, String source) {
    int seconds;
    try {
      seconds = Integer.parseInt(raw.trim());
    } catch (NumberFormatException error) {
      throw new IllegalArgumentException(source + " must be an integer between 1 and 3600: " + raw, error);
    }
    if (seconds < 1 || seconds > 3600) {
      throw new IllegalArgumentException(source + " must be between 1 and 3600 (got " + seconds + ")");
    }
    return seconds;
  }

  private static int waitFor(Process process, int seconds) throws Exception {
    if (process.waitFor(seconds, TimeUnit.SECONDS)) {
      return process.exitValue();
    }
    process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
        .forEach(ProcessHandle::destroyForcibly);
    process.destroyForcibly();
    throw new IllegalStateException("process timed out after " + seconds + "s");
  }

  private static String javaTool(String name) {
    return Path.of(System.getProperty("java.home"), "bin", name).toString();
  }
}
