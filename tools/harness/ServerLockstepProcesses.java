import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Starts one lockstep twin JVM with its log beside the trace and waits for a batch of them. */
final class ServerLockstepProcesses {
  private ServerLockstepProcesses() {
  }

  static void finish(List<Process> processes, List<Path> traces, int index) throws Exception {
    Process process = processes.get(index);
    if (!process.waitFor(3600, TimeUnit.SECONDS)) { // a Knot twin rebuilds flattened chunks: slower
      processes.forEach(Process::destroyForcibly);
      throw new IllegalStateException("lockstep twin timed out: " + traces.get(index));
    }
    if (process.exitValue() != 0)
      throw new IllegalStateException("lockstep twin failed (see " + traces.get(index) + ".log)");
  }

  static Process start(List<String> command, Path world, Path trace) throws IOException {
    Path log = trace.resolveSibling(trace.getFileName() + ".log");
    ProcessBuilder builder = new ProcessBuilder(JvmThroughput.command(command)).directory(world.toFile())
        .redirectErrorStream(true).redirectOutput(log.toFile());
    for (String name : List.of("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY"))
      builder.environment().remove(name);
    return GameSlots.start(builder, "server lockstep " + trace.getFileName());
  }
}
