import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Entry point for one headless Minecraft 1.2.5 client participating in a 2-client multi-client
 * wire session ({@code C1} as {@code WirePlayer1}, {@code C2} as {@code WirePlayer2}).
 */
public final class OfficialWire125MultiClientMain {
  private OfficialWire125MultiClientMain() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 5) {
      throw new IllegalArgumentException(
          "usage: OfficialWire125MultiClientMain HOST PORT STATE_OUT SYNC_DIR ROLE");
    }
    String host = arguments[0];
    int port = Integer.parseInt(arguments[1]);
    Path stateOut = Path.of(arguments[2]).toAbsolutePath().normalize();
    Path syncDir = Path.of(arguments[3]).toAbsolutePath().normalize();
    String role = arguments[4];
    String username = "C1".equals(role) ? "WirePlayer1" : "WirePlayer2";
    WireRandom.seedMathRandom();
    OfficialClient125Stubs.HeadlessMinecraft mc = OfficialClient125Stubs.createClient(username);
    adl net = new adl(mc, host, port);
    OfficialClient125MultiSession session =
        new OfficialClient125MultiSession(mc, net, host, port, syncDir, role);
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
