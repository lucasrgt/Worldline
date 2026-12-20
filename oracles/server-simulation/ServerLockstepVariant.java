import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
  /**
   * One pinned archive: {@code loader}, {@code mod} or {@code library} (a runtime library of a knot
   * launch), its descriptor id, hash, the descriptor's {@code loader} family, whether a jar-mod
   * launch also overlays it ahead of the official JAR, and the local file.
   */
  record Archive(String kind, String id, String sha256, String family, boolean overlay, Path file) {
    /** A Fabric mod (StationAPI, or any mod of a knot launch) goes into mods/, not the classpath. */
    boolean fabricMod() {
      return kind.equals("mod") || family.equals("stationapi");
    }
  }

  final String id, game, claim, launch, hooks;
  final Path pin, scriptsDir;
  private final Path root;
  final boolean local;
  /** The baseline variant's mod seed, for a baseline run of a variant that names none. */
  Long fallbackModSeed;
  final Properties properties;
  /** The Lazuli loader's StationAPI bridge, or null (see ServerLockstepBridge). */
  final ServerLockstepBridge bridge;
  final List<Archive> archives = new ArrayList<>();
  final List<String> hazards = new ArrayList<>();
  final List<String> jvmArgs = new ArrayList<>();
  private final String configRoot;
  /** Configuration files by relative path, from mod.config.dir or mod.config.pins. */
  private final TreeMap<String, byte[]> configs = new TreeMap<>();

  private ServerLockstepVariant(Path root, ServerLockstepGame game, String id) throws IOException {
    this.root = root;
    this.id = id;
    this.game = game.id;
    require(id.matches("[a-z0-9.-]+(?:\\+[a-z0-9.-]+)*") && !id.equals("vanilla"),
        "invalid server-simulation variant id: " + id);
    pin = ServerLockstepLocalFiles.pin(root, game.id, id);
    local = ServerLockstepLocalFiles.local(root, pin);
    properties = load(pin);
    require("3".equals(properties.getProperty("schema"))
        && game.id.equals(properties.getProperty("game"))
        && id.equals(properties.getProperty("variant")),
        pin + " is not a schema-3 PIN of " + game.id + " variant " + id);
    EvidencePin.modSetKeys(pin, properties); // the one schema-3 key rule, also checked by the PIN verify
    claim = value("claim");
    launch = value("loader.launch");
    hooks = value("loader.hooks");
    for (String kind : List.of("loader", "library", "mod"))
      for (int index = 1; properties.containsKey(kind + "." + index); index++)
        archives.add(archive(root, kind, properties.getProperty(kind + "." + index),
            properties.getProperty("mod.descriptors.dir")));
    require(archives.stream().anyMatch(archive -> archive.kind().equals("loader")), pin + " names no loader");
    bridge = ServerLockstepBridge.load(properties);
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
    require(properties.stringPropertyNames().stream().noneMatch(key -> key.startsWith("noop.")),
        pin + " names noop.N keys, which no run reads");
    for (int index = 1; properties.containsKey("loader.jvm." + index); index++) {
      String arg = properties.getProperty("loader.jvm." + index, "").trim();
      require(arg.startsWith("-D") && arg.length() > 2 && !arg.contains(" "),
          "loader.jvm." + index + " must be a -D property: " + arg);
      jvmArgs.add(arg);
    }
    configRoot = properties.getProperty("mod.config.root", "config").trim();
    require(configRoot.equals("config") || configRoot.equals("world"),
        pin + " mod.config.root must be config or world: " + configRoot);
    String pins = properties.getProperty("mod.config.pins", "").trim();
    String directory = pins.isEmpty() ? value("mod.config.dir") : pins;
    require(pins.isEmpty() || !properties.containsKey("mod.config.dir"),
        pin + " names both mod.config.dir and mod.config.pins");
    if (!pins.isEmpty()) {
      configs.putAll(ServerLockstepModConfig.generate(root.resolve(pins)));
    } else if (!directory.equals("-")) {
      Path configBase = root.resolve(directory);
      List<Path> files = new ArrayList<>();
      collectFiles(configBase, files);
      for (Path file : files)
        configs.put(configBase.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
    }
    require(configHash().equals(value("mod.config.sha256")), "mod.config.sha256 does not match " + directory
        + ": " + configHash());
    String scriptsProp = properties.getProperty("mod.scripts.dir", "").trim();
    scriptsDir = scriptsProp.isEmpty() ? pin.getParent() : root.resolve(scriptsProp);
  }

  static ServerLockstepVariant load(Path root, ServerLockstepGame game, String id) throws IOException {
    return new ServerLockstepVariant(root, game, id);
  }

  /** SHA-256 of the sorted {@code relPath<TAB>sha256\n} lines of the configuration files. */
  String configHash() {
    StringBuilder text = new StringBuilder();
    configs.forEach((name, bytes) -> text.append(name).append('\t')
        .append(HexDigest.hex(HexDigest.sha256().digest(bytes))).append('\n'));
    return HexDigest.hex(HexDigest.sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8)));
  }

  /**
   * Copies the loader archives into the run directory, mods into mods/ and configuration into
   * config/; returns the agent policy lines.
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
    writeConfigs(world);
    addRunFiles(world, lines);
    addModSeed(lines);
    hazards.forEach(hazard -> lines.add("allow " + hazard));
    return lines;
  }

  /**
   * {@code loader.file.N=DEST|SOURCE|SHA256}: a local input a loader reads from the run directory
   * (a cross-era bridge's official JAR of the other era, its correspondence table), copied in after
   * its hash is checked. {@code loader.derived=DIR}: where a pinned loader writes the archives it
   * derives at run time; the agent accepts their classes as mod classes and logs each archive's hash.
   * Unlike {@code loader.derived.N}, which pins one archive by content hash, it names a directory.
   */
  private void addRunFiles(Path world, List<String> lines) throws IOException {
    for (int index = 1; properties.containsKey("loader.file." + index); index++) {
      String[] part = properties.getProperty("loader.file." + index).trim().split("\\|");
      require(part.length == 3 && part[2].matches("[0-9a-f]{64}") && !part[0].startsWith("/")
          && !part[0].contains(".."), "loader.file." + index + " is not DEST|SOURCE|SHA256");
      Path source = root.resolve(part[1]);
      require(Files.isRegularFile(source) && sha256(source).equals(part[2]),
          "loader.file." + index + " " + part[1] + " is missing or does not hash to " + part[2]);
      Path target = world.resolve(part[0]);
      Files.createDirectories(target.getParent());
      Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
    }
    String derived = properties.getProperty("loader.derived", "").trim();
    if (!derived.isEmpty()) {
      require(!derived.startsWith("/") && !derived.contains(".."), "loader.derived must be run-relative");
      lines.add("derived-dir " + world.resolve(derived).toAbsolutePath().normalize());
    }
  }

  /**
   * Knot: Fabric mods are copied into mods/, the loader and its libraries stay in local/mods and go
   * on the classpath. Under the lazuli-loader an overlay mod (a jar-mod) goes into jarmods/ instead,
   * listed in jarmods.list in PIN order, the order the loader's jar-mod adapter installs it in. The
   * policy also names the game JAR Fabric remaps into .fabric/remappedJars (by its pinned content
   * hash), the directory where it extracts nested archives, and the twin main.
   */
  private List<String> prepareKnot(Path world) throws IOException {
    List<String> lines = new ArrayList<>(List.of("hooks " + hooks));
    Files.createDirectories(world.resolve("mods"));
    writeConfigs(world);
    List<String> jarMods = new ArrayList<>();
    for (Archive archive : archives) {
      Path target = archive.file();
      if (archive.fabricMod()) {
        boolean jarMod = archive.overlay() && (hooks.equals("lazuli-loader") || hooks.equals("lazuli"));
        target = world.resolve(jarMod ? "jarmods" : "mods").resolve(archive.file().getFileName());
        Files.createDirectories(target.getParent());
        Files.copy(archive.file(), target, StandardCopyOption.REPLACE_EXISTING);
        if (jarMod)
          jarMods.add("jarmods/" + archive.file().getFileName());
      }
      lines.add((archive.kind().equals("mod") ? "mod " : "loader ") + archive.id() + " " + archive.sha256() + " "
          + target);
    }
    if (bridge != null)
      lines.addAll(bridge.policy(world, archives.stream().collect(java.util.stream.Collectors.toMap(Archive::id,
          Archive::file))));
    if (!jarMods.isEmpty())
      Files.writeString(world.resolve("jarmods.list"), String.join("\n", jarMods) + "\n", StandardCharsets.UTF_8);
    lines.add("remapped " + value("loader.remapped.sha256") + " " + world.resolve(value("loader.remapped")));
    lines.add("nested " + world.resolve(".fabric/processedMods"));
    for (int index = 1; properties.containsKey("loader.derived." + index); index++) {
      String[] part = value("loader.derived." + index).split(" ");
      require(part.length == 3 && part[1].matches("[0-9a-f]{64}") && !part[2].startsWith("/"),
          "loader.derived." + index + " is not ID CONTENT-SHA256 RELATIVE-PATH");
      lines.add("derived " + part[0] + " " + part[1] + " " + world.resolve(part[2]));
    }
    lines.add("main " + value("loader.main"));
    addRunFiles(world, lines);
    addModSeed(lines);
    hazards.forEach(hazard -> lines.add(hazard.startsWith("archive ") ? "allow-" + hazard : "allow " + hazard));
    return lines;
  }

  private void writeConfigs(Path world) throws IOException {
    Path base = configRoot.equals("world") ? world : world.resolve("config");
    for (Map.Entry<String, byte[]> config : configs.entrySet()) {
      Path target = base.resolve(config.getKey());
      Files.createDirectories(target.getParent());
      Files.write(target, config.getValue());
    }
  }

  private void addModSeed(List<String> lines) {
    if (properties.containsKey("loader.mod-seed"))
      lines.add("mod-seed " + Long.parseLong(value("loader.mod-seed")));
    else if (fallbackModSeed != null)
      lines.add("mod-seed " + fallbackModSeed);
  }

  /** Loader-neutral baseline variant to diff against: {@code baseline.variant}, or the prefix before +. */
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

  /** Knot: the loader, the intermediary mappings and the libraries, in PIN order; never the bridge's mappings. */
  List<Path> classpath() {
    return archives.stream().filter(archive -> !archive.fabricMod())
        .filter(archive -> bridge == null || !archive.id().equals(bridge.mappings)).map(Archive::file).toList();
  }

  /** The archive a PIN key names by id. */
  Path archive(String id) {
    return archives.stream().filter(archive -> archive.id().equals(id)).map(Archive::file).findFirst()
        .orElseThrow(() -> new IllegalStateException(pin + " pins no archive " + id));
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

  /** Loader and jar-mod overlays in classpath order, ahead of the official JAR. */
  List<Path> overlays(Path world) {
    if (!launch.equals("jar-mod"))
      return List.of();
    List<Path> result = new ArrayList<>();
    for (Archive archive : archives)
      if (archive.kind().equals("loader"))
        result.add(world.resolve(archive.file().getFileName()));
      else if (archive.kind().equals("mod") && archive.overlay())
        result.add(world.resolve("mods").resolve(archive.file().getFileName()));
    return result;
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

  private static Archive archive(Path root, String kind, String value, String extraDir) throws IOException {
    String[] part = value.split("@");
    require(part.length == 2 && part[1].matches("[0-9a-f]{64}"), kind + " entry is not id@sha256: " + value);
    Path descriptor = ServerLockstepLocalFiles.descriptor(root, kind, part[0], extraDir);
    require(descriptor != null, "no descriptor for " + part[0]);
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
    String bytes = properties.getProperty("expected.bytes", "").trim();
    require(bytes.isEmpty() || Files.size(files.get(0)) == Long.parseLong(bytes),
        part[0] + " size differs from expected.bytes in " + descriptor);
    boolean overlay = "true".equals(properties.getProperty("overlay", "").trim());
    return new Archive(kind, part[0], part[1], properties.getProperty("loader", ""), overlay, files.get(0));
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
