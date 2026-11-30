import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Where a class defined in a lockstep twin may come from, read from the policy file the harness
 * writes for each run ({@code lockstep-policy 1}):
 *
 * <pre>
 * own PATH                     twin classes (never rewritten)
 * game PATH                    official JAR or mapped classes
 * loader ID SHA256 PATH        loader archive (a jar-mod overlay or a loader JAR)
 * mod ID SHA256 PATH           mod archive
 * allow CLASS#METHODDESC KIND  a hazard the variant PIN lists with its reason
 * hooks NAME                   loader entry points the twin calls (read by LockstepLoaderHooks)
 * remapped SHA256 PATH         the game JAR a loader remaps at launch (Knot); SHA256 is its content
 *                              hash (HexDigest of the sorted entry names and entry hashes), checked
 *                              when its first class is defined, since the file does not exist yet
 * nested DIR                   where a loader extracts the archives nested in pinned archives
 *                              (META-INF/jars); each must hash like one of them, checked on first use
 * main CLASS                   the class whose main replaces MinecraftServer.main (Knot launches)
 * mod-seed N                   the mod Random base seed of a script without one (LockstepLoaderHooks)
 * allow-archive ID             every hazard in the classes of one archive (the PIN gives the reason)
 * tickset CLASS FIELD          World and its scheduledTickSet field: each add to it goes through
 *                              LockstepTickProbe, which reports tree bins without changing the set
 * </pre>
 *
 * Archives are hashed again here, so a file swapped after the harness checked it fails closed.
 */
final class LockstepPolicy {
  enum Kind { OWN, GAME, LOADER, MOD }

  record Source(Kind kind, String id) {
  }

  private final Map<Path, Source> sources = new HashMap<>();
  private final Set<String> gameClasses = new HashSet<>();
  private final Set<String> allowed = new HashSet<>(), allowedArchives = new HashSet<>();
  private final Map<String, Set<String>> noops = new HashMap<>();
  private final Map<String, String[]> comparables = new HashMap<>();
  private final Map<String, String> tickSets = new HashMap<>();
  private final List<String> used = new ArrayList<>();
  private final Map<String, Source> nestedHashes = new HashMap<>();
  private final List<Path> nestedDirs = new ArrayList<>();
  private Path remapped;
  private String remappedSha;
  private ZipFile remappedZip;
  String main;

  static LockstepPolicy read(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    require(!lines.isEmpty() && lines.get(0).equals("lockstep-policy 1"), "not a lockstep policy: " + file);
    LockstepPolicy policy = new LockstepPolicy();
    for (String line : lines.subList(1, lines.size())) {
      if (line.isBlank() || line.startsWith("#"))
        continue;
      String[] part = line.split(" ", 4);
      switch (part[0]) {
        case "own" -> policy.put(line.substring(4), new Source(Kind.OWN, "own"), null);
        case "game" -> policy.game(Path.of(line.substring(5)));
        case "loader", "mod" -> policy.put(part[3], new Source(part[0].equals("loader") ? Kind.LOADER : Kind.MOD,
            part[1]), part[2]);
        case "allow" -> policy.allowed.add(line.substring(6));
        case "noop" -> policy.addNoop(line.substring(5));
        case "comparable" -> policy.addComparable(part);
        case "tickset" -> {
          require(part.length == 3, "malformed tickset line");
          policy.tickSets.put(part[1], part[2]);
        }
        case "hooks", "mod-seed" -> {
        }
        case "remapped" -> {
          policy.remappedSha = part[1];
          policy.remapped = real(Path.of(line.substring(10 + part[1].length())));
        }
        case "nested" -> policy.nestedDirs.add(real(Path.of(line.substring(7))));
        case "main" -> policy.main = part[1];
        case "allow-archive" -> policy.allowedArchives.add(part[1]);
        default -> throw new IllegalStateException("unknown policy line: " + line);
      }
    }
    return policy;
  }

  private void game(Path path) throws IOException {
    put(path.toString(), new Source(Kind.GAME, "minecraft"), null);
    if (Files.isRegularFile(path))
      try (ZipFile zip = new ZipFile(path.toFile())) {
        zip.stream().map(ZipEntry::getName).filter(name -> name.endsWith(".class"))
            .forEach(name -> gameClasses.add(name.substring(0, name.length() - 6)));
      }
  }

  private void put(String location, Source source, String sha256) throws IOException {
    Path path = real(Path.of(location));
    if (sha256 != null) {
      require(Files.isRegularFile(path), source.id() + " archive is missing: " + path);
      String actual = HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(path)));
      require(actual.equals(sha256), source.id() + " archive does not match its pinned sha256: " + path);
    }
    require(sources.put(path, source) == null, "a policy names one path twice: " + path);
    if (sha256 != null && Files.isRegularFile(path))
      try (java.io.InputStream in = Files.newInputStream(path)) {
        nested(new ZipInputStream(in), source);
      }
  }

  /** Hashes every archive nested in a pinned archive (META-INF/jars, recursively). */
  private void nested(ZipInputStream zip, Source parent) throws IOException {
    for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
      if (entry.getName().startsWith("META-INF/jars/") && entry.getName().endsWith(".jar")) {
        byte[] bytes = zip.readAllBytes();
        Source source = new Source(parent.kind(), parent.id() + "!" + entry.getName().substring(14));
        nestedHashes.putIfAbsent(HexDigest.hex(HexDigest.sha256().digest(bytes)), source);
        nested(new ZipInputStream(new java.io.ByteArrayInputStream(bytes)), source);
      }
  }

  /** The absolute path without symbolic links (local/ may be a link), as a class loader may report it. */
  static Path real(Path path) throws IOException {
    Path absolute = path.toAbsolutePath().normalize();
    return Files.exists(absolute) ? absolute.toRealPath() : absolute;
  }

  /** A class from the remapped game JAR or an extracted nested archive, verified on first use. */
  private synchronized Source lazy(Path path) throws IOException {
    Source known = sources.get(path);
    if (known != null)
      return known;
    if (path.equals(remapped)) {
      require(contentHash(path).equals(remappedSha), "remapped game JAR does not match its pinned content hash: "
          + path + " " + contentHash(path));
      remappedZip = new ZipFile(path.toFile());
      sources.put(path, new Source(Kind.GAME, "minecraft"));
    } else if (nestedDirs.contains(path.getParent()) && Files.isRegularFile(path)) {
      Source source = nestedHashes.get(HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(path))));
      require(source != null, "extracted archive matches no archive nested in a pinned one: " + path);
      sources.put(path, source);
    }
    return sources.get(path);
  }

  /** HexDigest SHA-256 over {@code name<TAB>sha256\n} of every entry in name order. */
  static String contentHash(Path jar) throws IOException {
    java.util.TreeMap<String, String> entries = new java.util.TreeMap<>();
    try (ZipFile zip = new ZipFile(jar.toFile())) {
      for (ZipEntry entry : java.util.Collections.list(zip.entries()))
        if (!entry.isDirectory())
          entries.put(entry.getName(), HexDigest.hex(HexDigest.sha256().digest(zip.getInputStream(entry)
              .readAllBytes())));
    }
    StringBuilder text = new StringBuilder();
    entries.forEach((name, hash) -> text.append(name).append('\t').append(hash).append('\n'));
    return HexDigest.hex(HexDigest.sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8)));
  }

  /** The bytes a loader read from the remapped game JAR before any transformation, or null. */
  synchronized byte[] original(String name) throws IOException {
    ZipEntry entry = remappedZip == null ? null : remappedZip.getEntry(name + ".class");
    return entry == null ? null : remappedZip.getInputStream(entry).readAllBytes();
  }

  boolean remapped() {
    return remapped != null;
  }

  /** The source of a class being defined; null when its code source is none of the policy's. */
  Source source(String name, ProtectionDomain domain) {
    URL location = domain == null || domain.getCodeSource() == null ? null : domain.getCodeSource().getLocation();
    if (location == null)
      return name.startsWith("jdk/proxy") || name.startsWith("com/sun/proxy") ? new Source(Kind.OWN, "jdk") : null;
    try {
      return lazy(real(Path.of(location.toURI())));
    } catch (URISyntaxException | IllegalArgumentException | IOException error) {
      return null;
    }
  }

  /** True when the official game also defines a class of this name (a jar-mod override). */
  boolean overridesGame(String name) {
    return gameClasses.contains(name);
  }

  /** True when the PIN lists this hazard; listed hazards that a run met are kept for the log. */
  synchronized boolean allows(String hazard) {
    if (!allowed.contains(hazard))
      return false;
    used.add(hazard);
    return true;
  }

  /** True when the PIN lists every hazard of the archive (or the archive it is nested in). */
  synchronized boolean allowsArchive(String id, String hazard) {
    String archive = id.contains("!") ? id.substring(id.lastIndexOf('!') + 1) : id;
    if (!allowedArchives.contains(id) && !allowedArchives.contains(archive))
      return false;
    used.add(archive + " " + hazard);
    return true;
  }

  synchronized List<String> used() {
    return List.copyOf(used);
  }

  private void addNoop(String spec) {
    int hash = spec.indexOf('#');
    require(hash > 0 && hash + 1 < spec.length(), "malformed noop line: " + spec);
    noops.computeIfAbsent(spec.substring(0, hash), key -> new HashSet<>()).add(spec.substring(hash + 1));
  }

  Set<String> noops(String name) {
    return noops.getOrDefault(name, Set.of());
  }

  private void addComparable(String[] part) {
    require(part.length == 4, "malformed comparable line");
    comparables.put(part[1], new String[] {part[2], part[3]});
  }

  String[] comparable(String name) {
    return comparables.get(name);
  }

  /** The World field holding scheduledTickSet when {@code name} is the World class, else null. */
  String tickSet(String name) {
    return tickSets.get(name);
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
