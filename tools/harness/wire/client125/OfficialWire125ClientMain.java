import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Entry point for the untouched official Minecraft 1.2.5 client JAR running headlessly inside
 * {@code WireLauncher}. Connects over TCP to {@code WireRecorder}, executes
 * {@link OfficialClient125Session}, and writes the client-observed state summary.
 */
public final class OfficialWire125ClientMain {
  private OfficialWire125ClientMain() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 3) {
      throw new IllegalArgumentException(
          "usage: OfficialWire125ClientMain HOST PORT STATE_OUT_FILE");
    }
    String host = arguments[0];
    int port = Integer.parseInt(arguments[1]);
    Path stateOut = Path.of(arguments[2]).toAbsolutePath().normalize();
    WireRandom.seedMathRandom();
    OfficialClient125Stubs.HeadlessMinecraft mc =
        OfficialClient125Stubs.createClient("WirePlayer");
    adl net = new adl(mc, host, port);
    OfficialClient125Session session = new OfficialClient125Session(mc, net, host, port);
    Files.createDirectories(stateOut.getParent());
    try {
      List<String> lines = session.execute();
      Files.writeString(stateOut, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    } catch (Exception error) {
      List<String> partial = new ArrayList<>(session.snapshot());
      partial.add("stage.error " + error.getMessage());
      Files.writeString(stateOut, String.join("\n", partial) + "\n", StandardCharsets.UTF_8);
      throw error;
    }
    System.exit(0);
  }
}
