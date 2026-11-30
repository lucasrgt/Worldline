import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The loader and mod set of one server-simulation variant, read from its schema-3 PIN
 * ({@code evidence/<game>/VARIANT/server-simulation/PIN}, or
 * {@code local/evidence/<game>/VARIANT/server-simulation/PIN} for local-only third-party mods)
 * and checked against the artifact descriptors and files in {@code local/mods/SHA256/}.
 */
final class ServerLockstepVariant {
  /** One pinned archive: {@code loader} or {@code mod}, its descriptor id, hash and local file. */
  record Archive(String kind, String id, String sha256, Path file) {
  }

  final String id, claim, launch, hooks;
  final Path pin, scriptsDir;
  final Properties properties;
  final List<Archive> archives = new ArrayList<>();
  final List<String> hazards = new ArrayList<>();
  final List<String> noops = new ArrayList<>();
  private final Path configBase;
  private final List<Path> configs = new ArrayList<>();

  private ServerLockstepVariant(Path root, ServerLockstepGame game, String id) throws IOException {
    this.id = id;
    Path committed = root.resolve("evidence").resolve(game.id).resolve(id).resolve("server-simulation/PIN");
    Path localOnly = root.resolve("local/evidence").resolve(game.id).resolve(id)
        .resolve("server-simulation/PIN");
    pin = Files.isRegularFile(committed) ? committed : localOnly;
    require(id.matches("[a-z0-9.-]+(?:\\+[a-z0-9.-]+)*") && !id.equals("vanilla")
        && Files.isRegularFile(pin),
        "no server-simulation variant " + id + " (" + root.relativize(committed) + ")");
    properties = load(pin);
    require("3".equals(properties.getProperty("schema"))
        && game.id.equals(properties.getProperty("game"))
        && id.equals(properties.getProperty("variant")),
        pin + " is not a schema-3 PIN of " + game.id + " variant " + id);
    claim = value("claim");
    require(claim.equals("loader-neutral") || claim.equals("native-era"),
        "claim is loader-neutral or native-era");
    launch = value("loader.launch");
    require(launch.equals("jar-mod"), "only jar-mod loaders run on the server lockstep yet: " + launch);
    hooks = value("loader.hooks");
    for (String kind : List.of("loader", "mod"))
      for (int index = 1; properties.containsKey(kind + "." + index); index++)
        archives.add(archive(root, kind, properties.getProperty(kind + "." + index)));
    require(archives.stream().anyMatch(archive -> archive.kind().equals("loader")), pin + " names no loader");
    for (int index = 1; properties.containsKey("hazard." + index); index++) {
      require(!properties.getProperty("hazard." + index + ".reason", "").isBlank(),
          "hazard." + index + " has no reason");
      hazards.add(properties.getProperty("hazard." + index));
    }
    for (int index = 1; properties.containsKey("noop." + index); index++) {
      require(!properties.getProperty("noop." + index + ".reason", "").isBlank(),
          "noop." + index + " has no reason");
      noops.add(properties.getProperty("noop." + index));
    }
    String directory = value("mod.config.dir");
    if (!directory.equals("-")) {
      configBase = root.resolve(directory);
      collectFiles(configBase, configs);
      configs.sort(null);
    } else {
      configBase = null;
    }
    require(configHash().equals(value("mod.config.sha256")), "mod.config.sha256 does not match " + directory);
    String scriptsProp = properties.getProperty("mod.scripts.dir", "").trim();
    scriptsDir = scriptsProp.isEmpty() ? pin.getParent() : root.resolve(scriptsProp);
  }

  static ServerLockstepVariant load(Path root, ServerLockstepGame game, String id) throws IOException {
    return new ServerLockstepVariant(root, game, id);
  }

  /** SHA-256 of the sorted {@code relPath<TAB>sha256\n} lines of the configuration files. */
  String configHash() throws IOException {
    TreeMap<String, String> lines = new TreeMap<>();
    for (Path file : configs) {
      String rel = configBase.relativize(file).toString().replace('\\', '/');
      lines.put(rel, sha256(file));
    }
    StringBuilder text = new StringBuilder();
    lines.forEach((name, hash) -> text.append(name).append('\t').append(hash).append('\n'));
    return HexDigest.hex(HexDigest.sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8)));
  }

  /**
   * Copies the loader archives into the run directory, mods into mods/ and configuration into
   * config/; returns the agent policy lines.
   */
  List<String> prepare(Path world) throws IOException {
    List<String> lines = new ArrayList<>(List.of("hooks " + hooks));
    Files.createDirectories(world.resolve("mods"));
    Files.createDirectories(world.resolve("config"));
    for (Archive archive : archives) {
      Path directory = archive.kind().equals("loader") ? world : world.resolve("mods");
      Path target = directory.resolve(archive.file().getFileName());
      Files.copy(archive.file(), target, StandardCopyOption.REPLACE_EXISTING);
      lines.add(archive.kind() + " " + archive.id() + " " + archive.sha256() + " " + target);
    }
    for (Path config : configs) {
      Path target = world.resolve("config").resolve(configBase.relativize(config));
      Files.createDirectories(target.getParent());
      Files.copy(config, target, StandardCopyOption.REPLACE_EXISTING);
    }
    hazards.forEach(hazard -> lines.add("allow " + hazard));
    noops.forEach(noop -> lines.add("noop " + noop));
    return lines;
  }

  /** Loader overlays in classpath order, ahead of the official JAR (the jar-mod install order). */
  List<Path> overlays(Path world) {
    return archives.stream().filter(archive -> archive.kind().equals("loader"))
        .map(archive -> world.resolve(archive.file().getFileName())).toList();
  }

  private static void collectFiles(Path dir, List<Path> out) throws IOException {
    try (Stream<Path> entries = Files.list(dir)) {
      for (Path entry : entries.sorted().toList()) {
        if (Files.isDirectory(entry))
          collectFiles(entry, out);
        else if (Files.isRegularFile(entry))
          out.add(entry);
      }
    }
  }

  private static Archive archive(Path root, String kind, String value) throws IOException {
    String[] part = value.split("@");
    require(part.length == 2 && part[1].matches("[0-9a-f]{64}"), kind + " entry is not id@sha256: " + value);
    Path descriptor = root.resolve(kind.equals("loader") ? "artifacts/loaders" : "artifacts/mods")
        .resolve(part[0] + ".properties");
    require(Files.isRegularFile(descriptor), "no descriptor for " + part[0]);
    Properties properties = load(descriptor);
    require(part[0].equals(properties.getProperty("id"))
        && part[1].equals(properties.getProperty("expected.sha256")),
        descriptor + " does not pin " + value);
    Path bucket = root.resolve("local/mods").resolve(part[1]);
    List<Path> files;
    try (Stream<Path> listing = Files.isDirectory(bucket) ? Files.list(bucket) : Stream.empty()) {
      files = listing.filter(Files::isRegularFile).toList();
    }
    require(files.size() == 1 && sha256(files.get(0)).equals(part[1]),
        part[0] + " is missing from " + root.relativize(bucket) + "; fetch "
            + properties.getProperty("source.url"));
    return new Archive(kind, part[0], part[1], files.get(0));
  }

  String value(String key) {
    String value = properties.getProperty(key, "").trim();
    require(!value.isEmpty(), pin + " lacks " + key);
    return value;
  }

  private static String sha256(Path file) throws IOException {
    return HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(file)));
  }

  private static Properties load(Path file) throws IOException {
    Properties properties = new Properties();
    try (InputStream in = Files.newInputStream(file)) {
      properties.load(in);
    }
    return properties;
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
