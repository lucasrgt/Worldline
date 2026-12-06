import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Entry point for the untouched official Beta 1.7.3 client JAR running headlessly inside
 * {@code WireLauncher}. Connects over TCP to {@code WireRecorder}, executes
 * {@link OfficialClientSession} (in per-tick lock-step when a {@code STEP_PORT} is given, or
 * real-time 20 TPS pacing for crossplay), and writes the client-observed state summary.
 */
public final class OfficialWireClientMain {
  private OfficialWireClientMain() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 3 || arguments.length > 4) {
      throw new IllegalArgumentException(
          "usage: OfficialWireClientMain HOST PORT STATE_OUT_FILE [STEP_PORT]");
    }
    String host = arguments[0];
    int port = Integer.parseInt(arguments[1]);
    Path stateOut = Paths.get(arguments[2]).toAbsolutePath().normalize();
    int stepPort = arguments.length == 4 ? Integer.parseInt(arguments[3]) : 0;
    WireRandom.seedMathRandom();
    OfficialClientStubs.HeadlessMinecraft mc = OfficialClientStubs.createClient("WirePlayer");
    try (WireTickClient tick = WireTickClient.connect(stepPort)) {
      nb net = new nb(mc, host, port);
      Field nmField = nb.class.getDeclaredField("e");
      nmField.setAccessible(true);
      WireNetCounter counter = tick.isLockstep()
          ? WireNetCounter.attach(nmField.get(net)) : WireNetCounter.observe(nmField.get(net));
      tick.accept(0);
      String phase = System.getProperty("wire.furnace");
      boolean rare = phase == null && "rare".equals(System.getProperty("wire.session"));
      OfficialClientSession session = phase == null && !rare
          ? new OfficialClientSession(mc, net, counter, tick) : null;
      OfficialClientRareSession rareSession = rare
          ? new OfficialClientRareSession(mc, net, counter, tick) : null;
      Files.createDirectories(stateOut.getParent());
      try {
        List<String> lines = rare ? rareSession.execute() : phase == null ? session.execute()
            : new OfficialFurnaceSession(mc, net, counter, tick).execute(phase);
        String stopTick = System.getProperty("wire.furnaceStopTick");
        if (stopTick != null) {
          long active = tick.finishAt(Integer.parseInt(stopTick));
          Files.write(stateOut.resolveSibling("ticks"),
              ("clientFinished=" + active + " stop=" + stopTick + "\n").getBytes(StandardCharsets.UTF_8));
        }
        Files.write(stateOut, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
      } catch (Exception error) {
        List<String> partial = new java.util.ArrayList<>(rare ? rareSession.snapshot()
            : session == null ? java.util.Collections.<String>emptyList() : session.snapshot());
        partial.add("stage.error " + error.getMessage());
        Files.write(stateOut,
            (String.join("\n", partial) + "\n").getBytes(StandardCharsets.UTF_8));
        throw error;
      }
    }
    System.exit(0);
  }
}
