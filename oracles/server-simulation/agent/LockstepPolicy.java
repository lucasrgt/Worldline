import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Where a class defined in a lockstep twin may come from, read from the policy file the harness
 * writes for each run ({@code lockstep-policy 1}). Archives are hashed again here, so a file
 * swapped after the harness checked it fails closed.
 */
final class LockstepPolicy {
  enum Kind { OWN, GAME, LOADER, MOD }

  static final class Source {
    private final Kind kind;
    private final String id;

    Source(Kind kind, String id) {
      this.kind = kind;
      this.id = id;
    }

    Kind kind() { return kind; }
    String id() { return id; }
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
  /** Archives a loader derives at run time (the lazuli-loader's remapped mods), by path: id and content hash. */
  private final Map<Path, String[]> derived = new HashMap<>();
  /** Directories where a pinned loader writes archives it derives at run time (rewritten mods). */
  private final List<Path> derivedDirs = new ArrayList<>();
  /** Archives a loader bridge writes at launch, by path: {id, sha256}, verified when first used. */
  private final Map<Path, String[]> bridged = new HashMap<>();
  private Path remapped;
  private String remappedSha;
  private ZipFile remappedZip;
  String main;

  static LockstepPolicy read(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    require(!lines.isEmpty() && lines.get(0).equals("lockstep-policy 1"), "not a lockstep policy: " + file);
    LockstepPolicy policy = new LockstepPolicy();
    for (String line : lines.subList(1, lines.size())) {
      if (line.trim().isEmpty() || line.startsWith("#"))
        continue;
      String[] part = line.split(" ", 4);
      switch (part[0]) {
        case "own":
          policy.put(line.substring(4), new Source(Kind.OWN, "own"), null);
          break;
        case "game":
          policy.game(Paths.get(line.substring(5)));
          break;
        case "loader":
        case "mod":
          policy.put(part[3], new Source(part[0].equals("loader") ? Kind.LOADER : Kind.MOD, part[1]), part[2]);
          break;
        case "allow":
          policy.allowed.add(line.substring(6));
          break;
        case "bridged":
          require(policy.bridged.put(real(Paths.get(part[3])), new String[] {part[1], part[2]}) == null,
              "a policy names one bridged path twice: " + part[3]);
          break;
        case "noop":
          policy.addNoop(line.substring(5));
          break;
        case "comparable":
          policy.addComparable(part);
          break;
        case "tickset":
          require(part.length == 3, "malformed tickset line");
          policy.tickSets.put(part[1], part[2]);
          break;
        case "hooks":
        case "mod-seed":
          break;
        case "remapped":
          policy.remappedSha = part[1];
          policy.remapped = real(Paths.get(line.substring(10 + part[1].length())));
          break;
        case "nested":
          policy.nestedDirs.add(real(Paths.get(line.substring(7))));
          break;
        case "derived":
          require(part.length == 4 && part[2].matches("[0-9a-f]{64}"), "malformed derived line: " + line);
          policy.derived.put(real(Paths.get(part[3])), new String[] {part[1], part[2]});
          break;
        case "main":
          policy.main = part[1];
          break;
        case "derived-dir":
          policy.derivedDirs.add(Paths.get(line.substring(12)).toAbsolutePath().normalize());
          break;
        case "allow-archive":
          policy.allowedArchives.add(part[1]);
          break;
        default:
          throw new IllegalStateException("unknown policy line: " + line);
      }
    }
    return policy;
  }

  private void game(Path path) throws IOException {
    put(path.toString(), new Source(Kind.GAME, "minecraft"), null);
    if (Files.isRegularFile(path))
      try (ZipFile zip = new ZipFile(path.toFile())) {
        for (ZipEntry entry : Collections.list(zip.entries())) {
          String name = entry.getName();
          if (name.endsWith(".class"))
            gameClasses.add(name.substring(0, name.length() - 6));
        }
      }
  }

  private void put(String location, Source source, String sha256) throws IOException {
    Path path = real(Paths.get(location));
    if (sha256 != null) {
      require(Files.isRegularFile(path), source.id() + " archive is missing: " + path);
      String actual = HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(path)));
      require(actual.equals(sha256), source.id() + " archive does not match its pinned sha256: " + path);
    }
    require(sources.put(path, source) == null, "a policy names one path twice: " + path);
    if (sha256 != null && Files.isRegularFile(path))
      try (InputStream in = Files.newInputStream(path)) {
        nested(new ZipInputStream(in), source);
      }
  }

  /** Hashes every archive nested in a pinned archive (META-INF/jars, recursively). */
  private void nested(ZipInputStream zip, Source parent) throws IOException {
    for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
      if (entry.getName().startsWith("META-INF/jars/") && entry.getName().endsWith(".jar")) {
        byte[] bytes = readAll(zip);
        Source source = new Source(parent.kind(), parent.id() + "!" + entry.getName().substring(14));
        nestedHashes.putIfAbsent(HexDigest.hex(HexDigest.sha256().digest(bytes)), source);
        nested(new ZipInputStream(new ByteArrayInputStream(bytes)), source);
      }
  }

  /** The absolute path without symbolic links (local/ may be a link), as a class loader may report it. */
  static Path real(Path path) throws IOException {
    Path absolute = path.toAbsolutePath().normalize();
    return Files.exists(absolute) ? absolute.toRealPath() : absolute;
  }

  /**
   * A class from the remapped game JAR, a loader-derived archive or an extracted nested archive,
   * verified on first use.
   */
  private synchronized Source lazy(Path path) throws IOException {
    Source known = sources.get(path);
    if (known != null)
      return known;
    for (Path archive : new ArrayList<>(bridged.keySet())) // written by a loader bridge after this policy was read
      if (archive.equals(path) || nestedDirs.contains(path.getParent())) {
        String[] pinned = bridged.remove(archive);
        put(archive.toString(), new Source(Kind.MOD, pinned[0]), pinned[1]);
      }
    if (sources.containsKey(path))
      return sources.get(path);
    if (path.equals(remapped)) {
      require(contentHash(path).equals(remappedSha), "remapped game JAR does not match its pinned content hash: "
          + path + " " + contentHash(path));
      remappedZip = new ZipFile(path.toFile());
      sources.put(path, new Source(Kind.GAME, "minecraft"));
    } else if (derived.containsKey(path)) {
      String[] pinned = derived.get(path);
      require(contentHash(path).equals(pinned[1]), "derived archive does not match its pinned content hash: "
          + path + " " + contentHash(path));
      sources.put(path, new Source(Kind.MOD, pinned[0]));
    } else if (derivedDir(path) != null && Files.isRegularFile(path)) {
      String id = "derived:" + derivedDir(path).relativize(path).toString().replace('\\', '/');
      Source source = new Source(Kind.MOD, id);
      System.out.println("LOCKSTEP_AGENT_DERIVED " + source.id() + " "
          + HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(path))));
      sources.put(path, source);
    } else if (nestedDirs.contains(path.getParent()) && Files.isRegularFile(path)) {
      Source source = nestedHashes.get(HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(path))));
      require(source != null, "extracted archive matches no archive nested in a pinned one: " + path);
      sources.put(path, source);
    }
    return sources.get(path);
  }

  private Path derivedDir(Path path) throws IOException {
    for (Path dir : derivedDirs) {
      Path real = Files.exists(dir) ? dir.toRealPath() : dir;
      if (path.startsWith(real))
        return real;
    }
    return null;
  }

  /** HexDigest SHA-256 over {@code name<TAB>sha256\n} of every entry in name order. */
  static String contentHash(Path jar) throws IOException {
    TreeMap<String, String> entries = new TreeMap<>();
    try (ZipFile zip = new ZipFile(jar.toFile())) {
      for (ZipEntry entry : Collections.list(zip.entries()))
        if (!entry.isDirectory())
          try (InputStream in = zip.getInputStream(entry)) {
            entries.put(entry.getName(), HexDigest.hex(HexDigest.sha256().digest(readAll(in))));
          }
    }
    StringBuilder text = new StringBuilder();
    entries.forEach((name, hash) -> text.append(name).append('\t').append(hash).append('\n'));
    return HexDigest.hex(HexDigest.sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8)));
  }

  /** The bytes a loader read from the remapped game JAR before any transformation, or null. */
  synchronized byte[] original(String name) throws IOException {
    ZipEntry entry = remappedZip == null ? null : remappedZip.getEntry(name + ".class");
    if (entry == null)
      return null;
    try (InputStream in = remappedZip.getInputStream(entry)) {
      return readAll(in);
    }
  }

  boolean remapped() { return remapped != null; }

  /** The source of a class being defined; null when its code source is none of the policy's. */
  Source source(String name, ProtectionDomain domain) {
    URL location = domain == null || domain.getCodeSource() == null ? null : domain.getCodeSource().getLocation();
    if (location == null && remapped() && mixinSynthetic(name)) // Mixin builds these from pinned mod mixins
      return new Source(Kind.MOD, "mixin-synthetic");
    if (location == null)
      return name.startsWith("jdk/proxy") || name.startsWith("com/sun/proxy") ? new Source(Kind.OWN, "jdk") : null;
    try {
      return lazy(real(Paths.get(location.toURI())));
    } catch (URISyntaxException | IllegalArgumentException | IOException error) {
      return null;
    }
  }

  /**
   * Classes Mixin defines without a code source on a Knot launch: synthetic argument holders and
   * the copies of a mixin's anonymous inner classes. Their bytes come from the pinned Mixin library
   * and pinned mod mixins; they are scanned like mod classes, so every hazard must still be listed.
   */
  static boolean mixinSynthetic(String name) {
    return name.startsWith("org/spongepowered/asm/synthetic/") || name.contains("$Anonymous$");
  }

  boolean overridesGame(String name) { return gameClasses.contains(name); }

  synchronized boolean allows(String hazard) {
    if (!allowed.contains(hazard))
      return false;
    used.add(hazard);
    return true;
  }

  synchronized boolean allowsArchive(String id, String hazard) {
    String archive = id.contains("!") ? id.substring(id.lastIndexOf('!') + 1) : id;
    if (!allowedArchives.contains(id) && !allowedArchives.contains(archive))
      return false;
    used.add(archive + " " + hazard);
    return true;
  }

  synchronized List<String> used() { return Collections.unmodifiableList(new ArrayList<>(used)); }

  private void addNoop(String spec) {
    int hash = spec.indexOf('#');
    require(hash > 0 && hash + 1 < spec.length(), "malformed noop line: " + spec);
    noops.computeIfAbsent(spec.substring(0, hash), key -> new HashSet<>()).add(spec.substring(hash + 1));
  }

  Set<String> noops(String name) { return noops.getOrDefault(name, Collections.emptySet()); }

  private void addComparable(String[] part) {
    require(part.length == 4, "malformed comparable line");
    comparables.put(part[1], new String[] {part[2], part[3]});
  }

  String[] comparable(String name) { return comparables.get(name); }
  String tickSet(String name) { return tickSets.get(name); }

  private static byte[] readAll(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buf = new byte[8192];
    int n;
    while ((n = in.read(buf)) >= 0)
      out.write(buf, 0, n);
    return out.toByteArray();
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
