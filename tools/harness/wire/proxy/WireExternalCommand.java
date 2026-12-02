import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Resolves user-specified crossplay executables before switching to a private leg directory. */
final class WireExternalCommand {
  static List<String> server(String spec) {
    Path executable = Path.of(spec);
    if (Files.isRegularFile(executable)) return List.of(executable.toAbsolutePath().normalize().toString());
    var args = tokens(spec);
    if (args.isEmpty()) throw new IllegalArgumentException("empty server command");
    return resolveExecutable(Path.of(""), args);
  }

  static List<String> client(Path root, String spec, String host, int port, Path state) {
    var args = tokens(spec);
    args.replaceAll(s -> s.replace("{host}", host).replace("{port}", Integer.toString(port))
        .replace("{state}", state.toString()));
    return resolveExecutable(root, args);
  }

  private static List<String> tokens(String spec) {
    var args = new ArrayList<String>();
    for (String token : spec.trim().split("\\s+")) {
      if (!token.isEmpty()) args.add(token);
    }
    return args;
  }

  private static List<String> resolveExecutable(Path root, List<String> args) {
    if (!args.isEmpty()) {
      Path path = root.resolve(args.get(0));
      if (Files.isRegularFile(path)) args.set(0, path.toAbsolutePath().normalize().toString());
    }
    return args;
  }

  private WireExternalCommand() {}
}
