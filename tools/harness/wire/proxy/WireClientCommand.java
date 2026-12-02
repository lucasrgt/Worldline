import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Expands the endpoint and output placeholders of an external wire client command. */
final class WireClientCommand {
  private WireClientCommand() {}

  static List<String> expand(Path root, String spec, String host, int port,
      Path stateOut) {
    List<String> out = new ArrayList<>();
    for (String token : spec.trim().split("\\s+")) {
      if (!token.isEmpty()) {
        out.add(token.replace("{host}", host)
            .replace("{port}", Integer.toString(port))
            .replace("{state}", stateOut.toString()));
      }
    }
    if (!out.isEmpty() && Files.isRegularFile(root.resolve(out.get(0)))) {
      out.set(0, root.resolve(out.get(0)).toAbsolutePath().normalize().toString());
    }
    return out;
  }
}
