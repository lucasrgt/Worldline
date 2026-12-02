import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Starts one lockstep twin JVM with its log beside the trace and waits for a batch of them.
 *
 * <p>A twin always hashes its trace while it streams it and prints {@code LOCKSTEP_TRACE_SHA256}.
 * {@link #HASH_ONLY} keeps the file from being written, and {@link #reference} makes the twin compare
 * each line with a trace known to match and stop at the first difference (LockstepTrace).
 */
final class ServerLockstepProcesses {
  static final Map<String, String> HASH_ONLY = Map.of("LOCKSTEP_TRACE_MODE", "hash");
  private static final String SHA = "LOCKSTEP_TRACE_SHA256=", MISMATCH = "LOCKSTEP_TRACE_MISMATCH";

  private ServerLockstepProcesses() {
  }

  /** Hash only, checked line by line against {@code trace}, a byte-exact copy of the frozen trace. */
  static Map<String, String> reference(Path trace) {
    return Map.of("LOCKSTEP_TRACE_MODE", "hash", "LOCKSTEP_TRACE_REFERENCE", trace.toString());
  }

  static void finish(List<Process> processes, List<Path> traces, int index) throws Exception {
    Process process = processes.get(index);
    if (!process.waitFor(3600, TimeUnit.SECONDS)) { // a Knot twin rebuilds flattened chunks: slower
      processes.forEach(Process::destroyForcibly);
      throw new IllegalStateException("lockstep twin timed out: " + traces.get(index));
    }
    if (process.exitValue() != 0)
      throw new IllegalStateException("lockstep twin failed (see " + traces.get(index) + ".log)"
          + logLine(traces.get(index), MISMATCH).map(line -> ": " + line).orElse(""));
  }

  /** The hash a finished twin printed for its trace. */
  static String sha(Path trace) throws IOException {
    return logLine(trace, SHA).map(line -> line.substring(SHA.length()).trim())
        .orElseThrow(() -> new IllegalStateException("no " + SHA + " in " + trace + ".log"));
  }

  private static java.util.Optional<String> logLine(Path trace, String prefix) throws IOException {
    Path log = trace.resolveSibling(trace.getFileName() + ".log");
    if (!Files.isRegularFile(log))
      return java.util.Optional.empty();
    try (var lines = Files.lines(log, StandardCharsets.UTF_8)) {
      return lines.filter(line -> line.startsWith(prefix)).reduce((first, second) -> second);
    }
  }

  static Process start(List<String> command, Path world, Path trace, Map<String, String> traceMode)
      throws IOException {
    Path log = trace.resolveSibling(trace.getFileName() + ".log");
    ProcessBuilder builder = new ProcessBuilder(JvmThroughput.command(command)).directory(world.toFile())
        .redirectErrorStream(true).redirectOutput(log.toFile());
    for (String name : List.of("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY", "LOCKSTEP_TRACE_MODE",
        "LOCKSTEP_TRACE_REFERENCE"))
      builder.environment().remove(name);
    builder.environment().putAll(traceMode);
    return GameSlots.start(builder, "server lockstep " + trace.getFileName());
  }

  /** The first differing line of two traces, numbered from 1, or where the shorter one ends. */
  static String firstDifference(Path left, Path right) throws IOException {
    List<String> a = Files.readAllLines(left), b = Files.readAllLines(right);
    for (int index = 0; index < Math.min(a.size(), b.size()); index++)
      if (!a.get(index).equals(b.get(index)))
        return (index + 1) + ": " + a.get(index) + " | " + b.get(index);
    return Math.min(a.size(), b.size()) + 1 + ": length";
  }

  /** Static duration estimate of a case without a recorded time: about 20 ms per scripted tick. */
  static long estimate(Path script) {
    try (Stream<String> lines = Files.lines(script)) {
      return lines.filter(line -> line.startsWith("ticks ")).mapToLong(line -> 20 * Long.parseLong(line.substring(6)
          .trim())).findFirst().orElse(10_000) + 2_000;
    } catch (IOException | NumberFormatException error) {
      return 10_000;
    }
  }
}
