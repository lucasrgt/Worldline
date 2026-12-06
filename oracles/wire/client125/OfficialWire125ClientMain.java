import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Entry point for the untouched official Minecraft 1.2.5 client JAR running headlessly inside
 * {@code WireLauncher}. Connects over TCP to {@code WireRecorder}, executes
 * {@link OfficialClient125Session} (in per-tick lock-step when a {@code STEP_PORT} is given, or
 * real-time 20 TPS pacing for crossplay), and writes the client-observed state summary.
 */
public final class OfficialWire125ClientMain {
  private OfficialWire125ClientMain() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 3 || arguments.length > 4) {
      throw new IllegalArgumentException(
          "usage: OfficialWire125ClientMain HOST PORT STATE_OUT_FILE [STEP_PORT]");
    }
    String host = arguments[0];
    int port = Integer.parseInt(arguments[1]);
    Path stateOut = Paths.get(arguments[2]).toAbsolutePath().normalize();
    int stepPort = arguments.length == 4 ? Integer.parseInt(arguments[3]) : 0;
    WireRandom.seedMathRandom();
    OfficialClient125Stubs.HeadlessMinecraft mc =
        OfficialClient125Stubs.createClient("WirePlayer");
    try (WireTickClient tick = WireTickClient.connect(stepPort)) {
      boolean rare = "rare".equals(System.getProperty("wire.session"));
      String pingReply = rare && tick.isLockstep()
          ? OfficialClient125RareSession.pingServer(host, port, tick) : null;
      adl net = new adl(mc, host, port);
      Field nmField = adl.class.getDeclaredField("g");
      nmField.setAccessible(true);
      WireNetCounter counter = tick.isLockstep()
          ? WireNetCounter.attach(nmField.get(net)) : WireNetCounter.observe(nmField.get(net));
      tick.accept(0);
      OfficialClient125Session base = rare ? null
          : new OfficialClient125Session(mc, net, host, port, counter, tick);
      OfficialClient125RareSession rareSession = rare
          ? new OfficialClient125RareSession(mc, net, host, port, counter, tick) : null;
      Files.createDirectories(stateOut.getParent());
      try {
        List<String> lines = rare ? rareSession.execute(pingReply) : base.execute();
        Files.write(stateOut, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
      } catch (Exception error) {
        List<String> partial = new ArrayList<>(
            rare ? rareSession.snapshot() : base.snapshot());
        partial.add("stage.error " + error.getMessage());
        Files.write(stateOut,
            (String.join("\n", partial) + "\n").getBytes(StandardCharsets.UTF_8));
        throw error;
      }
    }
    System.exit(0);
  }
}
