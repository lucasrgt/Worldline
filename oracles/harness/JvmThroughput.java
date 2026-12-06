import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Default JVM flags for every game and oracle process the harness starts. Each twin runs a
 * single-threaded game loop, yet a default HotSpot JVM on a 16-thread host starts 13 G1 workers
 * and 12 JIT compiler threads, and those compete with the other twins. These flags give each
 * process one core's worth of runtime threads. They are harness-only inputs: no PIN, trace or
 * evidence hash records them, and garbage collection and JIT compilation do not change Java
 * semantics (see docs/reference/harness-jvm.md). {@code WORLDLINE_JVM_DEFAULT_FLAGS=0} turns them
 * off.
 *
 * <p>Two opt-in additions, both harness-only: while a thread has a class-log directory
 * ({@link #classLogs}), every game JVM it starts logs its class loading there for per-case dependency
 * tracking (CaseDependencies); and {@code WORLDLINE_JVM_APPCDS=1} gives a JDK 19+ game JVM a dynamic AppCDS
 * archive per java executable and class path under {@code ~/.cache/worldline/cds/}, created on first exit and
 * mapped afterwards. Class data sharing changes where class metadata comes from, not what the code computes.
 */
final class JvmThroughput {
  static final String SWITCH = "WORLDLINE_JVM_DEFAULT_FLAGS";
  /** CICompilerCount=2 is the smallest count HotSpot accepts with tiered compilation (C1 + C2). */
  static final List<String> FLAGS = List.of("-XX:+UseSerialGC", "-XX:ActiveProcessorCount=1",
      "-XX:CICompilerCount=2", "-Xshare:auto");

  private JvmThroughput() {
  }

  static boolean enabled() {
    String value = System.getenv(SWITCH);
    if (value == null || value.isEmpty() || value.equals("1"))
      return true;
    if (value.equals("0"))
      return false;
    throw new IllegalArgumentException(SWITCH + " must be 0 or 1: " + value);
  }

  static List<String> flags() {
    return enabled() ? FLAGS : List.of();
  }

  /**
   * A copy of {@code command} (java executable first) with the default flags right after the
   * executable, so options later on the line, such as a PIN's jvm.options, still take precedence.
   */
  static List<String> command(List<String> command) {
    List<String> result = new ArrayList<>(command.size() + FLAGS.size());
    result.add(command.get(0));
    result.addAll(flags());
    Path logs = CLASS_LOGS.get();
    if (logs != null) // fails when the version is unknown: a case must never record a partial set
      result.addAll(classLogFlags(major(command.get(0)),
          logs.resolve("jvm-" + LOG_INDEX.incrementAndGet() + ".log")));
    if ("1".equals(System.getenv(APPCDS))) {
      try {
        if (major(command.get(0)) >= 19) result.addAll(appCds(command));
      } catch (IllegalStateException unknown) {
        // an executable without a release file runs without the archive
      }
    }
    result.addAll(command.subList(1, command.size()));
    return result;
  }

  static final String APPCDS = "WORLDLINE_JVM_APPCDS";
  private static final ThreadLocal<Path> CLASS_LOGS = new ThreadLocal<>();
  private static final AtomicInteger LOG_INDEX = new AtomicInteger();

  /** Game JVMs this thread starts log their class loading into {@code directory}; null stops it. */
  static void classLogs(Path directory) {
    if (directory == null) CLASS_LOGS.remove();
    else CLASS_LOGS.set(directory);
  }

  /** Class-load logging to a file without touching stdout: the VM log on JDK 8, unified logging later. */
  static List<String> classLogFlags(int major, Path log) {
    return major <= 8
        ? List.of("-XX:+UnlockDiagnosticVMOptions", "-XX:-DisplayVMOutput", "-XX:+LogVMOutput",
            "-XX:LogFile=" + log, "-XX:+TraceClassLoading")
        : List.of("-Xlog:class+load=info:file=" + log);
  }

  /** The dynamic AppCDS flags of one java executable and class path. */
  static List<String> appCds(List<String> command) {
    int cp = Math.max(command.indexOf("-cp"), command.indexOf("-classpath"));
    String classPath = cp > 0 && cp + 1 < command.size() ? command.get(cp + 1) : "";
    String name = HexDigest.hex(HexDigest.sha256().digest((command.get(0) + "\n" + classPath)
        .getBytes(StandardCharsets.UTF_8))).substring(0, 32);
    Path archive = Path.of(System.getProperty("user.home"), ".cache/worldline/cds", name + ".jsa");
    try {
      Files.createDirectories(archive.getParent());
    } catch (IOException error) {
      return List.of();
    }
    return List.of("-XX:+AutoCreateSharedArchive", "-XX:SharedArchiveFile=" + archive);
  }

  /** The feature version of a java executable, from its home's release file; fails when it cannot tell. */
  static int major(String java) {
    Path home = Path.of(java).toAbsolutePath().getParent().getParent();
    try {
      for (String line : Files.readAllLines(home.resolve("release"), StandardCharsets.UTF_8))
        if (line.startsWith("JAVA_VERSION=")) {
          String version = line.substring(13).replace("\"", "");
          return version.startsWith("1.") ? Integer.parseInt(version.substring(2, 3))
              : Integer.parseInt(version.split("[.+-]")[0]);
        }
    } catch (IOException | NumberFormatException error) {
      throw new IllegalStateException("cannot read the java version of " + java + ": " + error.getMessage());
    }
    throw new IllegalStateException("no JAVA_VERSION in " + home.resolve("release"));
  }

  /**
   * For a child that starts game JVMs in code the harness does not own (the protocol smokes start
   * the official server from the b1.7.3 adapter): the java launcher of that child and of every JVM
   * it starts reads JDK_JAVA_OPTIONS, and prints one "Picked up" note on stderr.
   */
  static void environment(Map<String, String> environment) {
    if (!enabled())
      return;
    String inherited = environment.getOrDefault("JDK_JAVA_OPTIONS", "").trim();
    String flags = String.join(" ", FLAGS);
    environment.put("JDK_JAVA_OPTIONS", inherited.isEmpty() ? flags : flags + " " + inherited);
  }
}
