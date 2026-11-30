import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Entry point for one headless Beta 1.7.3 client participating in a 2-client multi-client
 * wire session ({@code C1} as {@code WirePlayer1}, {@code C2} as {@code WirePlayer2}).
 */
public final class OfficialWireMultiClientMain {
  private OfficialWireMultiClientMain() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 5) {
      throw new IllegalArgumentException(
          "usage: OfficialWireMultiClientMain HOST PORT STATE_OUT SYNC_DIR ROLE");
    }
    String host = arguments[0];
    int port = Integer.parseInt(arguments[1]);
    Path stateOut = Path.of(arguments[2]).toAbsolutePath().normalize();
    Path syncDir = Path.of(arguments[3]).toAbsolutePath().normalize();
    String role = arguments[4];
    String username = "C1".equals(role) ? "WirePlayer1" : "WirePlayer2";
    WireRandom.seedMathRandom();
    OfficialClientStubs.HeadlessMinecraft mc = OfficialClientStubs.createClient(username);
    nb net = new nb(mc, host, port);
    OfficialClientMultiSession session = new OfficialClientMultiSession(mc, net, syncDir, role);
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
