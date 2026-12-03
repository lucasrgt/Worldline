import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/**
 * Resolves client-simulation variant PINs, artifact descriptors, and mod config directories.
 */
final class ClientstepVariantPin {
  private ClientstepVariantPin() {
  }

  static Path resolvePin(Path root, String game, String id) {
    Path tracked = root.resolve("evidence/" + game + "/" + id + "/client-simulation/PIN");
    if (Files.isRegularFile(tracked))
      return tracked;
    Path localPin = root.resolve("local/evidence/" + game + "/" + id + "/client-simulation/PIN");
    ClientstepWorkspace.require(Files.isRegularFile(localPin),
        "missing variant PIN: " + root.relativize(tracked) + " or " + root.relativize(localPin));
    return localPin;
  }

  static ClientstepVariant.Archive archive(Path root, String kind, String value, String extraDir)
      throws IOException {
    String[] part = value.split("@");
    ClientstepWorkspace.require(part.length == 2 && part[1].matches("[0-9a-f]{64}"),
        kind + " entry is not id@sha256: " + value);
    String dir = kind.equals("mod") ? "mods" : "loaders";
    Path descriptor = root.resolve("artifacts").resolve(dir).resolve(part[0] + ".properties");
    if (!Files.isRegularFile(descriptor) && extraDir != null && !extraDir.isEmpty() && !extraDir.equals("-"))
      descriptor = root.resolve(extraDir).normalize().resolve(part[0] + ".properties");
    if (!Files.isRegularFile(descriptor))
      descriptor = root.resolve("local/artifacts").resolve(dir).resolve(part[0] + ".properties");
    ClientstepWorkspace.require(Files.isRegularFile(descriptor),
        "no descriptor for " + part[0] + ": " + descriptor);
    Properties props = load(descriptor);
    ClientstepWorkspace.require(part[0].equals(props.getProperty("id"))
        && part[1].equals(props.getProperty("expected.sha256")),
        descriptor + " does not pin " + value);
    Path bucket = root.resolve("local/mods").resolve(part[1]);
    List<Path> files = new ArrayList<Path>();
    if (Files.isDirectory(bucket)) {
      try (Stream<Path> listing = Files.list(bucket)) {
        for (Path p : listing.toList())
          if (Files.isRegularFile(p))
            files.add(p);
      }
    }
    ClientstepWorkspace.require(files.size() == 1
        && sha256(Files.readAllBytes(files.get(0))).equals(part[1]),
        part[0] + " is missing from " + root.relativize(bucket));
    String bytes = props.getProperty("expected.bytes", "").trim();
    ClientstepWorkspace.require(bytes.isEmpty() || Files.size(files.get(0)) == Long.parseLong(bytes),
        part[0] + " size differs from expected.bytes in " + descriptor);
    return new ClientstepVariant.Archive(kind, part[0], part[1],
        props.getProperty("loader", ""), files.get(0));
  }

  static void collectFiles(Path dir, List<Path> out) throws IOException {
    List<Path> children = new ArrayList<Path>();
    try (Stream<Path> stream = Files.list(dir)) {
      children.addAll(stream.toList());
    }
    Collections.sort(children);
    for (int i = 0; i < children.size(); i++) {
      Path child = children.get(i);
      if (Files.isDirectory(child))
        collectFiles(child, out);
      else if (Files.isRegularFile(child))
        out.add(child);
    }
  }

  static Properties load(Path file) throws IOException {
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(file)) {
      props.load(in);
    }
    return props;
  }

  static String sha256(byte[] bytes) {
    return HexDigest.hex(HexDigest.sha256().digest(bytes));
  }

  static String expectedClientSource(ClientstepVariant variant, ClientstepGame game, Path runDir)
      throws IOException {
    if (variant.launch.equals("knot")) {
      return "client-intermediary.jar!/net/minecraft/client/Minecraft.class";
    }
    String entry = "net/minecraft/client/Minecraft.class";
    List<Path> overlays = variant.overlays(runDir);
    for (int i = 0; i < overlays.size(); i++) {
      try (ZipFile zip = new ZipFile(overlays.get(i).toFile())) {
        if (zip.getEntry(entry) != null) {
          return overlays.get(i).toString().replace('\\', '/') + "!/" + entry;
        }
      }
    }
    return game.officialSourceMarker;
  }
}
