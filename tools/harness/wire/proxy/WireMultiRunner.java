import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Orchestrates 2-client multi-client wire sessions (two headless official clients connected
 * concurrently through {@link WireRecorder} to one official dedicated server) for Beta 1.7.3
 * (Protocol 14) and Minecraft 1.2.5 (Protocol 29).
 */
final class WireMultiRunner {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";

  private WireMultiRunner() {
  }

  static WireRunner.SessionRun execute(Path outDir, Path classesDir, Path clientJar,
      Path serverJar, String game, int protocol, String tag, String serverSpec,
      Path fixtureWorld) throws Exception {
    Path runDir = outDir.resolve("runs").resolve(tag);
    WireEvidence.deleteTree(runDir);
    Files.createDirectories(runDir);
    Path serverDir = runDir.resolve("server");
    Path syncDir = runDir.resolve("sync");
    Files.createDirectories(syncDir);
    Path stateC1 = runDir.resolve("client-c1-state.txt");
    Path stateC2 = runDir.resolve("client-c2-state.txt");
    List<WirePacket> captured;
    List<String> proxyErrors;
    try (WireServerHandle server = serverSpec == null
        ? WireServerHandle.startOfficial(serverDir, classesDir, serverJar, fixtureWorld, game, true)
        : WireServerHandle.startExternal(serverDir, serverSpec, fixtureWorld, game, true);
        WireRecorder recorder = new WireRecorder("127.0.0.1", server.port(), protocol, 2)) {
      recorder.start();
      Process p1 = startClient(classesDir, clientJar, game, "127.0.0.1", recorder.listenPort(),
          stateC1, syncDir, "C1", runDir);
      awaitReadyFile(syncDir.resolve("c1.ready"), p1, 60, server);
      Process p2 = startClient(classesDir, clientJar, game, "127.0.0.1", recorder.listenPort(),
          stateC2, syncDir, "C2", runDir);
      int exit2 = waitClient(p2, 120);
      int exit1 = waitClient(p1, 120);
      recorder.awaitFinished(exit1 == 0 && exit2 == 0 ? 15 : 2);
      captured = recorder.packets();
      proxyErrors = new ArrayList<>(recorder.errors());
      if (exit1 != 0 || exit2 != 0) {
        String err = "multi-client exited c1=" + exit1 + " c2=" + exit2;
        proxyErrors.add(err);
        if (serverSpec == null) {
          throw new IllegalStateException(err + "\nserver tail:\n" + server.tail());
        }
      }
    }
    String combinedState = "[C1]\n" + readState(stateC1) + "[C2]\n" + readState(stateC2);
    WireEvidence.deleteTree(runDir);
    WireNormalizer.Result norm = WireMultiNormalizer.normalize(captured, protocol, game);
    return new WireRunner.SessionRun(captured, norm, combinedState, proxyErrors);
  }

  private static Process startClient(Path classesDir, Path clientJar, String game, String host,
      int port, Path stateOut, Path syncDir, String role, Path runDir) throws Exception {
    boolean is125 = "1.2.5".equals(game);
    String clientClasses = is125 ? "client125" : "client";
    String mainClass = is125 ? "OfficialWire125MultiClientMain" : "OfficialWireMultiClientMain";
    String cp = classesDir.resolve(clientClasses) + java.io.File.pathSeparator
        + classesDir.resolve("headless") + java.io.File.pathSeparator + clientJar;
    List<String> cmd = List.of(
        WireServerHandle.javaBin(), "-Djava.awt.headless=true",
        "-Xms64m", "-Xmx512m",
        "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED",
        "-cp", classesDir.resolve("launcher").toString(),
        "WireLauncher", cp, mainClass, host, Integer.toString(port),
        stateOut.toString(), syncDir.toString(), role);
    ProcessBuilder pb = new ProcessBuilder(cmd).directory(runDir.toFile()).inheritIO();
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    return pb.start();
  }

  private static void awaitReadyFile(Path marker, Process p1, int seconds,
      WireServerHandle server) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
    while (System.nanoTime() < deadline) {
      if (Files.isRegularFile(marker)) {
        return;
      }
      if (!p1.isAlive()) {
        throw new IllegalStateException("C1 exited before ready (" + p1.exitValue()
            + ")\nserver tail:\n" + server.tail());
      }
      BoundedSleep.millis(25);
    }
    p1.destroyForcibly();
    throw new IllegalStateException("timed out waiting for C1 ready marker\nserver tail:\n"
        + server.tail());
  }

  private static int waitClient(Process proc, int seconds) throws Exception {
    if (!proc.waitFor(seconds, TimeUnit.SECONDS)) {
      proc.destroyForcibly();
      return 124;
    }
    return proc.exitValue();
  }

  private static String readState(Path path) throws Exception {
    return Files.isRegularFile(path)
        ? Files.readString(path, StandardCharsets.UTF_8) : "client_error=missing_state\n";
  }
}
