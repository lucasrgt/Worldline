import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * One free-running dedicated server for a real-time session: the official Beta 1.7.3 server JAR
 * (plain, or through {@code RealtimeLauncher} with ablation patches) or a candidate executable. It
 * runs in its own directory with a copy of the fixture world, and can be frozen with SIGSTOP and
 * resumed with SIGCONT to inject a stall.
 */
final class RealtimeServer implements AutoCloseable {
  /** server.properties of every session: a quiet world (no mob spawning) in which the walker may fly. */
  static final String PROPERTIES = "level-name=world\nlevel-seed=17320110707\nserver-ip=127.0.0.1\n"
      + "online-mode=false\nview-distance=3\nallow-nether=true\nspawn-monsters=false\nspawn-animals=false\n"
      + "pvp=true\nallow-flight=true\nmax-players=20\nwhite-list=false\n";
  final int port;
  private final Path runDir;
  private final List<String> log = Collections.synchronizedList(new ArrayList<>());
  private Process process;

  private RealtimeServer(Path runDir, int port) {
    this.runDir = runDir;
    this.port = port;
  }

  /** Prepares {@code runDir} (fixture world copy unless null) and starts {@code command} in it. */
  static RealtimeServer start(Path runDir, Path fixtureWorld, List<String> command, int startupSeconds)
      throws Exception {
    RealtimeServer server = new RealtimeServer(runDir, freePort());
    Files.createDirectories(runDir);
    if (fixtureWorld != null)
      copyTree(fixtureWorld, runDir.resolve("world"));
    Files.writeString(runDir.resolve("server.properties"),
        PROPERTIES + "server-port=" + server.port + "\n", StandardCharsets.UTF_8);
    Files.writeString(runDir.resolve("ops.txt"), "", StandardCharsets.UTF_8);
    server.launch(command, startupSeconds);
    return server;
  }

  private void launch(List<String> command, int startupSeconds) throws Exception {
    ProcessBuilder builder = new ProcessBuilder(command).directory(runDir.toFile()).redirectErrorStream(true);
    builder.environment().remove("DISPLAY");
    builder.environment().remove("WAYLAND_DISPLAY");
    builder.environment().remove("XAUTHORITY");
    process = GameSlots.start(builder, "realtime server");
    Thread pump = new Thread(this::pump, "realtime-server-log");
    pump.setDaemon(true);
    pump.start();
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(startupSeconds);
    while (!contains("Done (")) {
      if (!process.isAlive())
        throw new IllegalStateException("server exited early (" + process.exitValue() + ")\n" + tail());
      if (System.nanoTime() > deadline) {
        close();
        throw new IllegalStateException("server did not print 'Done (' in " + startupSeconds + "s\n" + tail());
      }
      LockSupport.parkNanos(20_000_000L);
    }
  }

  private void pump() {
    try (BufferedReader reader = new BufferedReader(
        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      for (String line; (line = reader.readLine()) != null;)
        log.add(line);
    } catch (IOException ignored) {
      // the process ended
    }
  }

  boolean contains(String marker) {
    synchronized (log) {
      for (String line : log)
        if (line.contains(marker))
          return true;
    }
    return false;
  }

  /**
   * Freezes the server process tree for {@code millis} and resumes it. Returns {stop, resume} in
   * {@code System.nanoTime()}: the moment SIGSTOP was delivered and the moment SIGCONT was sent.
   */
  long[] stall(long millis) throws Exception {
    List<String> pids = new ArrayList<>(List.of(Long.toString(process.pid())));
    process.descendants().forEach(child -> pids.add(Long.toString(child.pid())));
    signal("-STOP", pids);
    long stopped = System.nanoTime();
    LockSupport.parkNanos(stopped + millis * 1_000_000L - System.nanoTime());
    long resumed = System.nanoTime();
    signal("-CONT", pids);
    return new long[] {stopped, resumed};
  }

  private static void signal(String signal, List<String> pids) throws Exception {
    List<String> command = new ArrayList<>(List.of("kill", signal));
    command.addAll(pids);
    Process kill = new ProcessBuilder(command).redirectErrorStream(true).start();
    if (!kill.waitFor(10, TimeUnit.SECONDS) || kill.exitValue() != 0)
      throw new IllegalStateException("kill " + signal + " failed for " + pids);
  }

  String tail() {
    synchronized (log) {
      return String.join("\n", log.subList(Math.max(0, log.size() - 25), log.size()));
    }
  }

  /** Sends {@code stop}, waits up to 60 s for the save, and writes the console to {@code logFile}. */
  void stop(Path logFile) throws Exception {
    try {
      if (process.isAlive()) {
        OutputStream console = process.getOutputStream();
        console.write("stop\n".getBytes(StandardCharsets.UTF_8));
        console.flush();
        process.waitFor(60, TimeUnit.SECONDS);
      }
    } catch (IOException closed) {
      // a candidate without a console closed its stdin
    } finally {
      close();
      synchronized (log) {
        Files.writeString(logFile, log.isEmpty() ? "" : String.join("\n", log) + "\n", StandardCharsets.UTF_8);
      }
    }
  }

  @Override
  public void close() {
    if (process == null)
      return;
    process.descendants().forEach(ProcessHandle::destroyForcibly);
    if (process.isAlive())
      process.destroyForcibly();
    try {
      process.waitFor(10, TimeUnit.SECONDS);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  static int freePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      return socket.getLocalPort();
    }
  }

  /** Copies a world directory tree, one level at a time, leaving out session.lock. */
  static void copyTree(Path source, Path target) throws IOException {
    Files.createDirectories(target);
    try (var entries = Files.list(source)) {
      for (Path path : entries.sorted().toList()) {
        Path destination = target.resolve(path.getFileName().toString());
        if (Files.isDirectory(path))
          copyTree(path, destination);
        else if (!path.getFileName().toString().equals("session.lock"))
          Files.copy(path, destination);
      }
    }
  }
}
