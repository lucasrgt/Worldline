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
  private final Set<String> allowed = new HashSet<>();
  private final Map<String, Set<String>> noops = new HashMap<>();
  private final Map<String, String[]> comparables = new HashMap<>();
  private final List<String> used = new ArrayList<>();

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
        case "hooks" -> {
        }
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
    Path path = Path.of(location).toAbsolutePath().normalize();
    if (sha256 != null) {
      require(Files.isRegularFile(path), source.id() + " archive is missing: " + path);
      String actual = HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(path)));
      require(actual.equals(sha256), source.id() + " archive does not match its pinned sha256: " + path);
    }
    require(sources.put(path, source) == null, "a policy names one path twice: " + path);
  }

  /** The source of a class being defined; null when its code source is none of the policy's. */
  Source source(String name, ProtectionDomain domain) {
    URL location = domain == null || domain.getCodeSource() == null ? null : domain.getCodeSource().getLocation();
    if (location == null)
      return name.startsWith("jdk/proxy") || name.startsWith("com/sun/proxy") ? new Source(Kind.OWN, "jdk") : null;
    try {
      return sources.get(Path.of(location.toURI()).toAbsolutePath().normalize());
    } catch (URISyntaxException | IllegalArgumentException error) {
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

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
