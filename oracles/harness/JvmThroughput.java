import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Default JVM flags for every game and oracle process the harness starts. Each twin runs a
 * single-threaded game loop, yet a default HotSpot JVM on a 16-thread host starts 13 G1 workers
 * and 12 JIT compiler threads, and those compete with the other twins. These flags give each
 * process one core's worth of runtime threads. They are harness-only inputs: no PIN, trace or
 * evidence hash records them, and garbage collection and JIT compilation do not change Java
 * semantics (see docs/reference/harness-jvm.md). {@code WORLDLINE_JVM_DEFAULT_FLAGS=0} turns them
 * off.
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
    result.addAll(command.subList(1, command.size()));
    return result;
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
