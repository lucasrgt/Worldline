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
 * ({@code evidence/<game>/VARIANT/server-simulation/PIN} or a local-only PIN under
 * {@code local/evidence/<game>/VARIANT/server-simulation/PIN} /
 * {@code WORLDLINE_LOCKSTEP_EVIDENCE_ROOT}) and checked against the artifact descriptors and
 * the files in {@code local/mods/SHA256/}. {@link #prepare} lays one run directory out the way
 * the loader expects it and returns the agent policy lines; see docs/SERVER_LOCKSTEP.md.
 */
final class ServerLockstepVariant {
  /**
   * One pinned archive: {@code loader}, {@code mod} or {@code library} (a runtime library of a knot
   * launch), its descriptor id, hash, the descriptor's {@code loader} family and the local file.
   */
  record Archive(String kind, String id, String sha256, String family, Path file) {
    /** A Fabric mod (StationAPI, or any mod of a knot launch) goes into mods/, not the classpath. */
    boolean fabricMod() {
      return kind.equals("mod") || family.equals("stationapi");
    }
  }

  final String id, game, claim, launch, hooks;
  final Path pin;
  final boolean local;
  final Properties properties;
  final List<Archive> archives = new ArrayList<>();
  final List<String> hazards = new ArrayList<>();
  Long fallbackModSeed;
  private final List<Path> configs = new ArrayList<>();

  private ServerLockstepVariant(Path root, String gameId, String id) throws IOException {
    this.id = id;
    this.game = gameId;
    require(id.matches("[a-z0-9.-]+(?:\\+[a-z0-9.-]+)*") && !id.equals("vanilla"),
        "invalid server-simulation variant id: " + id);
    pin = resolvePin(root, gameId, id);
    local = pin.toAbsolutePath().normalize().startsWith(root.resolve("local").toAbsolutePath().normalize());
    properties = load(pin);
    require("3".equals(properties.getProperty("schema")) && id.equals(properties.getProperty("variant")),
        pin + " is not a schema-3 PIN of variant " + id);
    require(gameId.equals(properties.getProperty("game", "b1.7.3")),
        pin + " is for game " + properties.getProperty("game") + ", not " + gameId);
    claim = value("claim");
    require(claim.equals("loader-neutral") || claim.equals("native-era"), "claim is loader-neutral or native-era");
    launch = value("loader.launch");
    require(launch.equals("jar-mod") || launch.equals("knot"), "loader.launch is jar-mod or knot: " + launch);
    hooks = value("loader.hooks");
    String extraDesc = properties.getProperty("mod.descriptors.dir", "").trim();
    Path descDir = extraDesc.isEmpty() || extraDesc.equals("-") ? null : root.resolve(extraDesc).normalize();
    for (String kind : List.of("loader", "library", "mod"))
      for (int index = 1; properties.containsKey(kind + "." + index); index++)
        archives.add(archive(root, kind, properties.getProperty(kind + "." + index), descDir));
    require(archives.stream().anyMatch(archive -> archive.kind().equals("loader")), pin + " names no loader");
    for (int index = 1; properties.containsKey("hazard." + index); index++) {
      require(!properties.getProperty("hazard." + index + ".reason", "").isBlank(),
          "hazard." + index + " has no reason");
      hazards.add(properties.getProperty("hazard." + index));
    }
    for (int index = 1; properties.containsKey("hazard.archive." + index); index++) {
      require(!properties.getProperty("hazard.archive." + index + ".reason", "").isBlank(),
          "hazard.archive." + index + " has no reason");
      hazards.add("archive " + properties.getProperty("hazard.archive." + index));
    }
    String directory = value("mod.config.dir");
    if (!directory.equals("-"))
      try (Stream<Path> files = Files.list(root.resolve(directory))) {
        configs.addAll(files.filter(Files::isRegularFile).sorted().toList());
      }
    require(configHash().equals(value("mod.config.sha256")), "mod.config.sha256 does not match " + directory);
  }

  static ServerLockstepVariant load(Path root, String id) throws IOException {
    return load(root, "b1.7.3", id);
  }

  static ServerLockstepVariant load(Path root, String gameId, String id) throws IOException {
    return new ServerLockstepVariant(root, gameId, id);
  }

  private static Path resolvePin(Path root, String gameId, String id) {
    String custom = System.getenv("WORLDLINE_LOCKSTEP_EVIDENCE_ROOT");
    if (custom != null && !custom.isBlank()) {
      Path candidate = root.resolve(custom.trim()).resolve(gameId).resolve(id).resolve("server-simulation/PIN");
      require(Files.isRegularFile(candidate), "no server-simulation variant " + id + " (" + candidate + ")");
      return candidate;
    }
    Path committed = root.resolve("evidence").resolve(gameId).resolve(id).resolve("server-simulation/PIN");
    if (Files.isRegularFile(committed))
      return committed;
    Path localPin = root.resolve("local/evidence").resolve(gameId).resolve(id).resolve("server-simulation/PIN");
    require(Files.isRegularFile(localPin),
        "no server-simulation variant " + id + " (" + root.relativize(committed) + " or "
            + root.relativize(localPin) + ")");
    return localPin;
  }

  /** Where a native-era variant's version-3 scripts live: {@code mod.scripts.dir} or next to the PIN. */
  Path scriptsDir(Path root) {
    String dir = properties.getProperty("mod.scripts.dir", "").trim();
    return dir.isEmpty() || dir.equals("-") ? pin.getParent() : root.resolve(dir).normalize();
  }

  /** Loader-neutral baseline variant for diffing ({@code baseline.variant} or prefix before {@code +}). */
  String baselineId() {
    String configured = properties.getProperty("baseline.variant", "").trim();
    if (!configured.isEmpty() && !configured.equals("-"))
      return configured;
    int plus = id.indexOf('+');
    return plus > 0 ? id.substring(0, plus) : null;
  }

  /** Pinned mod archives ({@code mod.N} entries) in PIN order. */
  List<Archive> mods() {
    return archives.stream().filter(archive -> archive.kind().equals("mod")).toList();
  }

  /** SHA-256 of the sorted {@code name<TAB>sha256\n} lines of the configuration files. */
  String configHash() throws IOException {
    TreeMap<String, String> lines = new TreeMap<>();
    for (Path file : configs)
      lines.put(file.getFileName().toString(), sha256(file));
    StringBuilder text = new StringBuilder();
    lines.forEach((name, hash) -> text.append(name).append('\t').append(hash).append('\n'));
    return HexDigest.hex(HexDigest.sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8)));
  }

  /**
   * Copies the loader archives into the run directory (ModLoader finds config/ and mods/ next to
   * its own archive), mods into mods/ and configuration into config/; returns the policy lines.
   */
  List<String> prepare(Path world) throws IOException {
    if (launch.equals("knot"))
      return prepareKnot(world);
    List<String> lines = new ArrayList<>(List.of("hooks " + hooks));
    Files.createDirectories(world.resolve("mods"));
    Files.createDirectories(world.resolve("config"));
    for (Archive archive : archives) {
      Path directory = archive.kind().equals("loader") ? world : world.resolve("mods");
      Path target = directory.resolve(archive.file().getFileName());
      Files.copy(archive.file(), target, StandardCopyOption.REPLACE_EXISTING);
      lines.add(archive.kind() + " " + archive.id() + " " + archive.sha256() + " " + target);
    }
    for (Path config : configs)
      Files.copy(config, world.resolve("config").resolve(config.getFileName()), StandardCopyOption.REPLACE_EXISTING);
    addModSeed(lines);
    hazards.forEach(hazard -> lines.add("allow " + hazard));
    return lines;
  }

  /**
   * Knot: Fabric mods are copied into mods/, the loader and its libraries stay in local/mods and go
   * on the classpath. The policy also names the game JAR Fabric remaps into .fabric/remappedJars
   * (by its pinned content hash), the directory where it extracts nested archives, and the twin main.
   */
  private List<String> prepareKnot(Path world) throws IOException {
    List<String> lines = new ArrayList<>(List.of("hooks " + hooks));
    Files.createDirectories(world.resolve("mods"));
    if (!configs.isEmpty()) {
      Files.createDirectories(world.resolve("config"));
      for (Path config : configs)
        Files.copy(config, world.resolve("config").resolve(config.getFileName()),
            StandardCopyOption.REPLACE_EXISTING);
    }
    for (Archive archive : archives) {
      Path target = archive.file();
      if (archive.fabricMod()) {
        target = world.resolve("mods").resolve(archive.file().getFileName());
        Files.copy(archive.file(), target, StandardCopyOption.REPLACE_EXISTING);
      }
      lines.add((archive.kind().equals("mod") ? "mod " : "loader ") + archive.id() + " " + archive.sha256() + " "
          + target);
    }
    lines.add("remapped " + value("loader.remapped.sha256") + " " + world.resolve(value("loader.remapped")));
    lines.add("nested " + world.resolve(".fabric/processedMods"));
    lines.add("main " + value("loader.main"));
    addModSeed(lines);
    hazards.forEach(hazard -> lines.add(hazard.startsWith("archive ") ? "allow-" + hazard : "allow " + hazard));
    return lines;
  }

  private void addModSeed(List<String> lines) {
    if (properties.containsKey("loader.mod-seed"))
      lines.add("mod-seed " + Long.parseLong(value("loader.mod-seed")));
    else if (fallbackModSeed != null)
      lines.add("mod-seed " + fallbackModSeed);
  }

  /** Knot: the loader, the intermediary mappings and the libraries, in PIN order. */
  List<Path> classpath() {
    return archives.stream().filter(archive -> !archive.fabricMod()).map(Archive::file).toList();
  }

  /** Knot: the archive named by {@code loader.mappings}, whose tiny file the twin is remapped with. */
  Path mappings() {
    String id = value("loader.mappings");
    return archives.stream().filter(archive -> archive.id().equals(id)).map(Archive::file).findFirst()
        .orElseThrow(() -> new IllegalStateException("loader.mappings names no pinned archive: " + id));
  }

  /** The twin a variant runs: official names for a jar-mod overlay, intermediary names under Knot. */
  String twin() {
    return launch.equals("knot") ? ServerLockstepKnot.TWIN : "official";
  }

  /** Loader overlays in classpath order, ahead of the official JAR (the jar-mod install order). */
  List<Path> overlays(Path world) {
    return archives.stream().filter(archive -> archive.kind().equals("loader") && launch.equals("jar-mod"))
        .map(archive -> world.resolve(archive.file().getFileName())).toList();
  }

  private static Archive archive(Path root, String kind, String value, Path extraDir) throws IOException {
    String[] part = value.split("@");
    require(part.length == 2 && part[1].matches("[0-9a-f]{64}"), kind + " entry is not id@sha256: " + value);
    Path descriptor = resolveDescriptor(root, kind, part[0], extraDir);
    require(descriptor != null, "no descriptor for " + part[0]);
    Properties properties = load(descriptor);
    require(part[0].equals(properties.getProperty("id")) && part[1].equals(properties.getProperty("expected.sha256")),
        descriptor + " does not pin " + value);
    Path bucket = root.resolve("local/mods").resolve(part[1]);
    List<Path> files;
    try (Stream<Path> listing = Files.isDirectory(bucket) ? Files.list(bucket) : Stream.empty()) {
      files = listing.filter(Files::isRegularFile).toList();
    }
    require(files.size() == 1 && sha256(files.get(0)).equals(part[1]),
        part[0] + " is missing from " + root.relativize(bucket) + "; fetch " + properties.getProperty("source.url"));
    String bytes = properties.getProperty("expected.bytes", "").trim();
    require(bytes.isEmpty() || Files.size(files.get(0)) == Long.parseLong(bytes),
        part[0] + " size differs from expected.bytes in " + descriptor);
    return new Archive(kind, part[0], part[1], properties.getProperty("loader", ""), files.get(0));
  }

  private static Path resolveDescriptor(Path root, String kind, String id, Path extraDir) {
    String bucket = kind.equals("mod") ? "mods" : "loaders";
    List<Path> candidates = new ArrayList<>();
    candidates.add(root.resolve("artifacts").resolve(bucket).resolve(id + ".properties"));
    if (extraDir != null)
      candidates.add(extraDir.resolve(id + ".properties"));
    String envDir = System.getenv("WORLDLINE_LOCKSTEP_DESCRIPTORS");
    if (envDir != null && !envDir.isBlank())
      candidates.add(root.resolve(envDir.trim()).resolve(id + ".properties"));
    candidates.add(root.resolve("local/artifacts").resolve(bucket).resolve(id + ".properties"));
    for (Path candidate : candidates)
      if (Files.isRegularFile(candidate))
        return candidate;
    return null;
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
