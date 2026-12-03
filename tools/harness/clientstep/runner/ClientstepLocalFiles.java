import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Resolves committed or {@code local/} PINs and descriptors for client-simulation mod variants,
 * and seals local PIN {@code evidence.sha256} hashes on freeze.
 */
final class ClientstepLocalFiles {
  private ClientstepLocalFiles() {
  }

  static Path pin(Path root, String gameId, String id) {
    String custom = System.getenv("CLIENTSTEP_EVIDENCE_ROOT");
    if (custom != null && !custom.isBlank()) {
      Path candidate = root.resolve(custom.trim()).resolve(gameId).resolve(id)
          .resolve("client-simulation/PIN");
      require(Files.isRegularFile(candidate), "missing variant PIN: " + candidate);
      return candidate;
    }
    Path committed = root.resolve("evidence").resolve(gameId).resolve(id)
        .resolve("client-simulation/PIN");
    if (Files.isRegularFile(committed))
      return committed;
    Path local = root.resolve("local/evidence").resolve(gameId).resolve(id)
        .resolve("client-simulation/PIN");
    require(Files.isRegularFile(local), "missing variant PIN: " + committed + " or " + local);
    return local;
  }

  static boolean local(Path root, Path pin) {
    return pin.toAbsolutePath().normalize()
        .startsWith(root.resolve("local").toAbsolutePath().normalize());
  }

  static Path descriptor(Path root, String kind, String id, String extraDir) {
    String bucket = kind.equals("mod") ? "mods" : "loaders";
    List<Path> candidates = new ArrayList<Path>();
    candidates.add(root.resolve("artifacts").resolve(bucket).resolve(id + ".properties"));
    if (extraDir != null && !extraDir.isBlank() && !extraDir.equals("-"))
      candidates.add(root.resolve(extraDir.trim()).normalize().resolve(id + ".properties"));
    String envDir = System.getenv("CLIENTSTEP_DESCRIPTORS");
    if (envDir != null && !envDir.isBlank())
      candidates.add(root.resolve(envDir.trim()).resolve(id + ".properties"));
    candidates.add(root.resolve("local/artifacts").resolve(bucket).resolve(id + ".properties"));
    for (int i = 0; i < candidates.size(); i++)
      if (Files.isRegularFile(candidates.get(i)))
        return candidates.get(i);
    return null;
  }

  static Path resolveArchiveFile(Path root, String id, String sha256, String expectedBytes,
      Path descriptor) throws IOException {
    Path bucket = root.resolve("local/mods").resolve(sha256);
    List<Path> files = new ArrayList<Path>();
    if (Files.isDirectory(bucket)) {
      try (var listing = Files.list(bucket)) {
        listing.filter(Files::isRegularFile).forEach(files::add);
      }
    }
    require(files.size() == 1
        && sha256(Files.readAllBytes(files.get(0))).equals(sha256),
        id + " is missing from " + root.relativize(bucket));
    require(expectedBytes.isEmpty() || Files.size(files.get(0)) == Long.parseLong(expectedBytes),
        id + " size differs from expected.bytes in " + descriptor);
    return files.get(0);
  }

  static void readConfigDir(Path configBase, Map<String, byte[]> configs) throws IOException {
    List<Path> files = new ArrayList<Path>();
    collectFiles(configBase, files);
    files.sort(null);
    for (int i = 0; i < files.size(); i++) {
      Path file = files.get(i);
      configs.put(configBase.relativize(file).toString().replace('\\', '/'),
          Files.readAllBytes(file));
    }
  }

  private static void collectFiles(Path dir, List<Path> files) throws IOException {
    List<Path> children = new ArrayList<Path>();
    try (var listing = Files.list(dir)) {
      listing.forEach(children::add);
    }
    children.sort(null);
    for (int i = 0; i < children.size(); i++) {
      Path child = children.get(i);
      if (Files.isSymbolicLink(child))
        continue;
      if (Files.isDirectory(child))
        collectFiles(child, files);
      else if (Files.isRegularFile(child))
        files.add(child);
    }
  }

  /** Rewrites a local PIN's evidence.sha256 over traces.sha256 and its case scripts. */
  static void sealLocalPin(Path root, ClientstepVariant variant, Path traces,
      Collection<Path> scripts) throws IOException {
    Map<String, String> sorted = new TreeMap<String, String>();
    addHash(root, sorted, traces);
    for (Path script : scripts)
      addHash(root, sorted, script);
    StringBuilder text = new StringBuilder();
    for (Map.Entry<String, String> entry : sorted.entrySet())
      text.append(entry.getKey()).append('\t').append(entry.getValue()).append('\n');
    String hash = sha256(text.toString().getBytes(StandardCharsets.UTF_8));
    List<String> lines = new ArrayList<String>(
        Files.readAllLines(variant.pin, StandardCharsets.UTF_8));
    lines.removeIf(line -> line.startsWith("evidence.sha256="));
    lines.add("evidence.sha256=" + hash);
    Files.write(variant.pin, lines, StandardCharsets.UTF_8);
    System.out.println("  sealed local PIN " + rel(root, variant.pin)
        + " evidence.sha256=" + hash);
  }

  private static void addHash(Path root, Map<String, String> sorted, Path file)
      throws IOException {
    String key = rel(root, file);
    sorted.put(key, sha256(Files.readAllBytes(file)));
  }

  private static String sha256(byte[] bytes) {
    return HexDigest.hex(HexDigest.sha256().digest(bytes));
  }

  private static String rel(Path root, Path path) {
    return root.toAbsolutePath().normalize().relativize(path.toAbsolutePath().normalize())
        .toString().replace('\\', '/');
  }

  private static void require(boolean condition, String message) {
    ClientstepWorkspace.require(condition, message);
  }
}
