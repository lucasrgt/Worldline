import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Loader and mod definition of one client-simulation variant, read from its schema-3 PIN
 * ({@code evidence/<game>/VARIANT/client-simulation/PIN}) and checked against descriptors under
 * {@code artifacts/{loaders,mods}/} and archives under {@code local/mods/SHA256/}.
 */
final class ClientstepVariant {
  static final class Archive {
    final String kind;
    final String id;
    final String sha256;
    final String family;
    final Path file;

    Archive(String kind, String id, String sha256, String family, Path file) {
      this.kind = kind;
      this.id = id;
      this.sha256 = sha256;
      this.family = family;
      this.file = file;
    }

    boolean fabricMod() {
      return kind.equals("mod") || family.equals("stationapi");
    }
  }

  final String game;
  final String id;
  final String claim;
  final String launch;
  final String hooks;
  final Path pin;
  final Path scriptsDir;
  final Properties properties;
  final List<Archive> archives = new ArrayList<Archive>();
  final List<String> hazards = new ArrayList<String>();
  final List<String> noops = new ArrayList<String>();
  final List<String> jvmArgs = new ArrayList<String>();
  private final TreeMap<String, byte[]> configs = new TreeMap<String, byte[]>();

  private ClientstepVariant(Path root, String game, String id) throws IOException {
    this.game = game;
    this.id = id;
    require(id.matches("[a-z0-9.-]+(?:\\+[a-z0-9.-]+)*") && !id.equals("vanilla"),
        "invalid client-simulation variant id: " + id);
    pin = root.resolve("evidence/" + game + "/" + id + "/client-simulation/PIN");
    require(Files.isRegularFile(pin), "missing variant PIN: " + pin);
    properties = load(pin);
    require("3".equals(properties.getProperty("schema"))
        && game.equals(properties.getProperty("game"))
        && "client-simulation".equals(properties.getProperty("domain"))
        && id.equals(properties.getProperty("variant")),
        pin + " is not a schema-3 client-simulation PIN for " + id);
    claim = value("claim");
    require(claim.equals("loader-neutral") || claim.equals("native-era"),
        "claim is loader-neutral or native-era: " + claim);
    launch = value("loader.launch");
    require(launch.equals("jar-mod") || launch.equals("knot"),
        "loader.launch is jar-mod or knot: " + launch);
    hooks = value("loader.hooks");
    String[] kinds = new String[] {"loader", "library", "mod"};
    for (int k = 0; k < kinds.length; k++) {
      String kind = kinds[k];
      for (int index = 1; properties.containsKey(kind + "." + index); index++)
        archives.add(archive(root, kind, properties.getProperty(kind + "." + index)));
    }
    boolean hasLoader = false;
    for (int i = 0; i < archives.size(); i++)
      if (archives.get(i).kind.equals("loader"))
        hasLoader = true;
    require(hasLoader, pin + " names no loader");
    for (int index = 1; properties.containsKey("hazard." + index); index++) {
      require(!properties.getProperty("hazard." + index + ".reason", "").trim().isEmpty(),
          "hazard." + index + " has no reason");
      hazards.add(properties.getProperty("hazard." + index));
    }
    for (int index = 1; properties.containsKey("hazard.archive." + index); index++) {
      require(!properties.getProperty("hazard.archive." + index + ".reason", "").trim().isEmpty(),
          "hazard.archive." + index + " has no reason");
      hazards.add("archive " + properties.getProperty("hazard.archive." + index));
    }
    for (int index = 1; properties.containsKey("noop." + index); index++) {
      require(!properties.getProperty("noop." + index + ".reason", "").trim().isEmpty(),
          "noop." + index + " has no reason");
      noops.add(properties.getProperty("noop." + index));
    }
    for (int index = 1; properties.containsKey("loader.jvm." + index); index++) {
      String arg = properties.getProperty("loader.jvm." + index, "").trim();
      require(arg.startsWith("-D") && arg.length() > 2 && !arg.contains(" "),
          "loader.jvm." + index + " must be a -D property: " + arg);
      jvmArgs.add(arg);
    }
    String directory = value("mod.config.dir");
    if (!directory.equals("-")) {
      Path configBase = root.resolve(directory);
      List<Path> files = new ArrayList<Path>();
      collectFiles(configBase, files);
      for (int i = 0; i < files.size(); i++) {
        Path file = files.get(i);
        configs.put(configBase.relativize(file).toString().replace('\\', '/'),
            Files.readAllBytes(file));
      }
    }
    require(configHash().equals(value("mod.config.sha256")),
        "mod.config.sha256 does not match " + directory + ": " + configHash());
    scriptsDir = pin.getParent();
  }

  static ClientstepVariant load(Path root, String game, String id) throws IOException {
    return new ClientstepVariant(root, game, id);
  }

  String configHash() {
    StringBuilder text = new StringBuilder();
    for (Map.Entry<String, byte[]> entry : configs.entrySet()) {
      text.append(entry.getKey()).append('\t')
          .append(sha256(entry.getValue())).append('\n');
    }
    return sha256(text.toString().getBytes(StandardCharsets.UTF_8));
  }

  List<String> prepare(Path runDir) throws IOException {
    if (launch.equals("knot"))
      return prepareKnot(runDir);
    List<String> lines = new ArrayList<String>();
    lines.add("hooks " + hooks);
    Path mcDir = runDir.resolve(".minecraft");
    Path modsDir = mcDir.resolve("mods");
    Path configDir = mcDir.resolve("config");
    Files.createDirectories(modsDir);
    Files.createDirectories(configDir);
    for (int i = 0; i < archives.size(); i++) {
      Archive archive = archives.get(i);
      Path dir = archive.kind.equals("loader") ? runDir : modsDir;
      Path target = dir.resolve(archive.file.getFileName());
      Files.copy(archive.file, target, StandardCopyOption.REPLACE_EXISTING);
      lines.add(archive.kind + " " + archive.id + " " + archive.sha256 + " " + target);
    }
    writeConfigs(configDir);
    addModSeed(lines);
    addHazardsAndNoops(lines);
    return lines;
  }

  private List<String> prepareKnot(Path runDir) throws IOException {
    List<String> lines = new ArrayList<String>();
    lines.add("hooks " + hooks);
    Path modsDir = runDir.resolve("mods");
    Path configDir = runDir.resolve("config");
    Files.createDirectories(modsDir);
    Files.createDirectories(configDir);
    writeConfigs(configDir);
    for (int i = 0; i < archives.size(); i++) {
      Archive archive = archives.get(i);
      Path target = archive.file;
      if (archive.fabricMod()) {
        target = modsDir.resolve(archive.file.getFileName());
        Files.copy(archive.file, target, StandardCopyOption.REPLACE_EXISTING);
      }
      String kind = archive.kind.equals("mod") ? "mod " : "loader ";
      lines.add(kind + archive.id + " " + archive.sha256 + " " + target);
    }
    lines.add("remapped " + value("loader.remapped.sha256") + " "
        + runDir.resolve(value("loader.remapped")));
    lines.add("nested " + runDir.resolve(".fabric/processedMods"));
    lines.add("entry " + value("loader.entry"));
    lines.add("main " + value("loader.main"));
    addModSeed(lines);
    addHazardsAndNoops(lines);
    return lines;
  }

  private void writeConfigs(Path configDir) throws IOException {
    for (Map.Entry<String, byte[]> entry : configs.entrySet()) {
      Path target = configDir.resolve(entry.getKey());
      Files.createDirectories(target.getParent());
      Files.write(target, entry.getValue());
    }
  }

  private void addModSeed(List<String> lines) {
    if (properties.containsKey("loader.mod-seed"))
      lines.add("mod-seed " + Long.parseLong(value("loader.mod-seed")));
  }

  private void addHazardsAndNoops(List<String> lines) {
    for (int i = 0; i < hazards.size(); i++) {
      String hazard = hazards.get(i);
      lines.add(hazard.startsWith("archive ") ? "allow-" + hazard : "allow " + hazard);
    }
    for (int i = 0; i < noops.size(); i++)
      lines.add("noop " + noops.get(i));
  }

  /** Jar-mod overlays in reverse PIN order so later overlays shadow earlier ones and minecraft.jar. */
  List<Path> overlays(Path runDir) {
    List<Path> result = new ArrayList<Path>();
    if (!launch.equals("jar-mod"))
      return result;
    for (int i = archives.size() - 1; i >= 0; i--) {
      Archive archive = archives.get(i);
      if (archive.kind.equals("loader"))
        result.add(runDir.resolve(archive.file.getFileName()));
    }
    return result;
  }

  List<Path> classpath() {
    List<Path> result = new ArrayList<Path>();
    for (int i = 0; i < archives.size(); i++) {
      Archive archive = archives.get(i);
      if (!archive.fabricMod())
        result.add(archive.file);
    }
    return result;
  }

  Path mappings() {
    String mappingId = value("loader.mappings");
    for (int i = 0; i < archives.size(); i++)
      if (archives.get(i).id.equals(mappingId))
        return archives.get(i).file;
    throw new IllegalStateException("loader.mappings names no pinned archive: " + mappingId);
  }

  String twin() {
    return launch.equals("knot") ? ClientstepKnot.TWIN : "official";
  }

  String value(String key) {
    String val = properties.getProperty(key, "").trim();
    require(!val.isEmpty(), pin + " lacks " + key);
    return val;
  }

  private static Archive archive(Path root, String kind, String value) throws IOException {
    String[] part = value.split("@");
    require(part.length == 2 && part[1].matches("[0-9a-f]{64}"),
        kind + " entry is not id@sha256: " + value);
    String dir = kind.equals("mod") ? "artifacts/mods" : "artifacts/loaders";
    Path descriptor = root.resolve(dir).resolve(part[0] + ".properties");
    require(Files.isRegularFile(descriptor), "no descriptor for " + part[0] + ": " + descriptor);
    Properties props = load(descriptor);
    require(part[0].equals(props.getProperty("id"))
        && part[1].equals(props.getProperty("expected.sha256")),
        descriptor + " does not pin " + value);
    Path bucket = root.resolve("local/mods").resolve(part[1]);
    List<Path> files = new ArrayList<Path>();
    if (Files.isDirectory(bucket)) {
      Stream<Path> listing = Files.list(bucket);
      try {
        for (Object item : listing.toArray()) {
          Path p = (Path) item;
          if (Files.isRegularFile(p))
            files.add(p);
        }
      } finally {
        listing.close();
      }
    }
    require(files.size() == 1 && sha256(Files.readAllBytes(files.get(0))).equals(part[1]),
        part[0] + " is missing from " + root.relativize(bucket));
    String bytes = props.getProperty("expected.bytes", "").trim();
    require(bytes.isEmpty() || Files.size(files.get(0)) == Long.parseLong(bytes),
        part[0] + " size differs from expected.bytes in " + descriptor);
    return new Archive(kind, part[0], part[1], props.getProperty("loader", ""), files.get(0));
  }

  private static void collectFiles(Path dir, List<Path> out) throws IOException {
    List<Path> children = new ArrayList<Path>();
    Stream<Path> stream = Files.list(dir);
    try {
      for (Object item : stream.toArray())
        children.add((Path) item);
    } finally {
      stream.close();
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

  private static Properties load(Path file) throws IOException {
    Properties props = new Properties();
    InputStream in = Files.newInputStream(file);
    try {
      props.load(in);
    } finally {
      in.close();
    }
    return props;
  }

  private static String sha256(byte[] bytes) {
    return HexDigest.hex(HexDigest.sha256().digest(bytes));
  }

  private static void require(boolean condition, String message) {
    ClientstepWorkspace.require(condition, message);
  }
}
