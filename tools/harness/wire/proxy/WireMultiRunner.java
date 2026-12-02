import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Orchestrates 2-client multi-client wire sessions using one dedicated server JVM and one
 * single-JVM dual-client host ({@code WireMultiHost}, max 2 concurrent game processes total)
 * synchronized per tick through {@code WireTickServer} and {@link WireRecorder}.
 */
final class WireMultiRunner {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";

  private WireMultiRunner() {
  }

  static WireRunner.SessionRun execute(Path outDir, Path classesDir, Path clientJar,
      Path serverJar, String game, int protocol, String tag, String serverSpec,
      Path fixtureWorld, boolean freeRunning, WireMappedArm arm) throws Exception {
    Path runDir = outDir.resolve("runs").resolve(tag);
    WireEvidence.deleteTree(runDir);
    Files.createDirectories(runDir);
    Path serverDir = runDir.resolve("server");
    Path stateC1 = runDir.resolve("client-c1-state.txt");
    Path stateC2 = runDir.resolve("client-c2-state.txt");
    List<WirePacket> captured;
    List<String> proxyErrors;
    GameSlots.Reservation slots = GameSlots.reserve(2, "wire two-client session " + tag); // server, host
    try (WireServerHandle server = serverSpec == null
        ? WireServerHandle.startGame(serverDir, classesDir, serverJar, fixtureWorld,
            game, true, !freeRunning, arm)
        : WireServerHandle.startExternal(serverDir, serverSpec, fixtureWorld, game, true);
        WireRecorder recorder = new WireRecorder("127.0.0.1", server.port(), protocol, 2);
        WireStepRelay relay = server.stepPort() > 0 ? new WireStepRelay(server.stepPort()) : null) {
      recorder.start();
      int exit = runDualClientHost(classesDir, clientJar, game, "127.0.0.1",
          recorder.listenPort(), relay == null ? 0 : relay.port(), stateC1, stateC2, runDir);
      recorder.awaitFinished(exit == 0 ? 15 : 2);
      captured = relay != null ? WireStepRelay.tag(recorder.packets(), relay)
          : recorder.packetsWithArrivalTicks();
      proxyErrors = new ArrayList<>(recorder.errors());
      if (exit != 0) {
        String err = "multi-client host exited with status " + exit;
        proxyErrors.add(err);
        if (serverSpec == null) {
          throw new IllegalStateException(err + "\nserver tail:\n" + server.tail());
        }
      }
    } finally {
      slots.close();
    }
    String combinedState = "[C1]\n" + readState(stateC1) + "[C2]\n" + readState(stateC2);
    WireEvidence.deleteTree(runDir);
    WireMappedArm.captureClock(arm, captured, proxyErrors);
    WireNormalizer.Result norm = WireMultiNormalizer.normalize(captured, protocol, game);
    return new WireRunner.SessionRun(captured, norm, combinedState, proxyErrors);
  }

  private static int runDualClientHost(Path classesDir, Path clientJar, String game, String host,
      int port, int stepPort, Path stateC1, Path stateC2, Path runDir) throws Exception {
    boolean is125 = "1.2.5".equals(game);
    String clientClasses = is125 ? "client125" : "client";
    String sessionClass = is125 ? "OfficialClient125MultiSession" : "OfficialClientMultiSession";
    String peerCp = classesDir.resolve(clientClasses) + java.io.File.pathSeparator
        + classesDir.resolve("sync") + java.io.File.pathSeparator
        + classesDir.resolve("headless") + java.io.File.pathSeparator + clientJar;
    String hostCp = classesDir.resolve("launcher") + java.io.File.pathSeparator
        + classesDir.resolve("sync");
    List<String> cmd = new ArrayList<>(List.of(
        WireServerHandle.javaBin(), "-Djava.awt.headless=true",
        "-Xms64m", "-Xmx1g",
        "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
    if (is125) {
      cmd.addAll(WireServerHandle.compat125("1.2.5-client"));
    }
    cmd.addAll(List.of(
        "-cp", hostCp,
        "WireMultiHost", peerCp, sessionClass, host, Integer.toString(port),
        Integer.toString(stepPort), stateC1.toString(), stateC2.toString()));
    ProcessBuilder pb = new ProcessBuilder(JvmThroughput.command(cmd)).directory(runDir.toFile()).inheritIO();
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    Process proc = GameSlots.start(pb, "wire two-client host");
    if (!proc.waitFor(120, TimeUnit.SECONDS)) {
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
