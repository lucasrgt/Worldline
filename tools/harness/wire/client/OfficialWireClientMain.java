import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Entry point for the untouched official Beta 1.7.3 client JAR running headlessly inside
 * {@code WireLauncher}. Connects over TCP to the {@code WireRecorder} proxy, executes
 * {@link OfficialClientSession}, and writes the client-observed state summary.
 */
public final class OfficialWireClientMain {
  private OfficialWireClientMain() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 3) {
      throw new IllegalArgumentException(
          "usage: OfficialWireClientMain HOST PORT STATE_OUT_FILE");
    }
    String host = arguments[0];
    int port = Integer.parseInt(arguments[1]);
    Path stateOut = Path.of(arguments[2]).toAbsolutePath().normalize();
    WireRandom.seedMathRandom();
    OfficialClientStubs.HeadlessMinecraft mc = OfficialClientStubs.createClient("WirePlayer");
    nb net = new nb(mc, host, port);
    OfficialClientSession session = new OfficialClientSession(mc, net);
    Files.createDirectories(stateOut.getParent());
    try {
      List<String> lines = session.execute();
      Files.writeString(stateOut, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    } catch (Exception error) {
      List<String> partial = new java.util.ArrayList<>(session.snapshot());
      partial.add("stage.error " + error.getMessage());
      Files.writeString(stateOut, String.join("\n", partial) + "\n", StandardCharsets.UTF_8);
      throw error;
    }
    System.exit(0);
  }
}
