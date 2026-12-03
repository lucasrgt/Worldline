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
      Path serverJar, String game, int protocol, String tag, String session, String serverSpec,
      Path fixtureWorld, boolean freeRunning, boolean steppedServer, TwinJava twin,
      WireMappedArm arm) throws Exception {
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
        ? WireServerHandle.startOfficial(serverDir, classesDir, serverJar, fixtureWorld,
            game, session, !freeRunning, 60, twin, arm)
        : WireServerHandle.startExternal(serverDir, serverSpec, fixtureWorld, game, session, steppedServer);
        WireRecorder recorder = new WireRecorder("127.0.0.1", server.port(), protocol, 2);
        WireStepRelay relay = server.stepPort() > 0 ? new WireStepRelay(server.stepPort()) : null) {
      recorder.start();
      int exit = runDualClientHost(classesDir, clientJar, game, session, "127.0.0.1",
          recorder.listenPort(), relay == null ? 0 : relay.port(), stateC1, stateC2, runDir, twin);
      recorder.awaitFinished(exit == 0 ? 15 : 2);
      captured = relay != null ? WireStepRelay.tag(recorder.packets(), relay)
          : recorder.packetsWithArrivalTicks();
      proxyErrors = new ArrayList<>(recorder.errors());
      WireMappedArm.capture(arm, captured, proxyErrors);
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
    WireNormalizer.Result norm = WireMultiNormalizer.normalize(captured, protocol, game);
    return new WireRunner.SessionRun(captured, norm, combinedState, proxyErrors);
  }

  private static int runDualClientHost(Path classesDir, Path clientJar, String game,
      String session, String host, int port, int stepPort, Path stateC1, Path stateC2,
      Path runDir, TwinJava twin) throws Exception {
    boolean is125 = "1.2.5".equals(game);
    String clientClasses = is125 ? "client125" : "client";
    String sessionClass = is125 ? "OfficialClient125MultiSession" : "OfficialClientMultiSession";
    String hostMain = "rare-multi".equals(session) ? "WireMultiRareHost" : "WireMultiHost";
    String sep = java.io.File.pathSeparator;
    String peerCp = classesDir.resolve(clientClasses) + sep
        + classesDir.resolve("sync") + sep
        + classesDir.resolve("headless") + sep + clientJar;
    String hostCp = twin.isModular()
        ? classesDir.resolve("multihost") + sep + classesDir.resolve("launcher")
            + sep + classesDir.resolve("sync")
        : classesDir.resolve("multihost") + sep + classesDir.resolve("sync");
    List<String> cmd = new ArrayList<>(List.of(
        twin.executable(), "-Djava.awt.headless=true", "-Xms64m", "-Xmx1g"));
    if (twin.isModular()) {
      cmd.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
      if (is125) cmd.addAll(WireServerHandle.compat125("1.2.5-client"));
    } else {
      cmd.add("-Dwire.prerewritten=true");
      if (is125) cmd.addAll(List.of("-XX:+UnlockExperimentalVMOptions", "-XX:hashCode=2"));
    }
    cmd.addAll(List.of(
        "-cp", hostCp,
        hostMain, peerCp, sessionClass, host, Integer.toString(port),
        Integer.toString(stepPort), stateC1.toString(), stateC2.toString()));
    ProcessBuilder pb = new ProcessBuilder(JvmThroughput.command(cmd)).directory(runDir.toFile()).inheritIO();
    TwinJava.stripDisplay(pb);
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
