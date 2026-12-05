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
import java.util.Enumeration;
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
 * Class-source and hazard policy read from {@code clientstep.policy} ({@code clientstep-policy 1}).
 * Re-hashes every loader and mod archive on startup and validates nested archives on first load.
 */
final class ClientstepPolicy {
  enum Kind { OWN, GAME, LOADER, MOD }

  static final class Source {
    final Kind kind;
    final String id;

    Source(Kind kind, String id) {
      this.kind = kind;
      this.id = id;
    }
  }

  private final Map<Path, Source> sources = new HashMap<Path, Source>();
  private final Set<String> gameClasses = new HashSet<String>();
  private final Set<String> allowed = new HashSet<String>();
  private final Set<String> allowedArchives = new HashSet<String>();
  private final Map<String, Set<String>> noops = new HashMap<String, Set<String>>();
  private final Map<String, String[]> comparables = new HashMap<String, String[]>();
  private final List<String> used = new ArrayList<String>();
  private final Map<String, Source> nestedHashes = new HashMap<String, Source>();
  private final List<Path> nestedDirs = new ArrayList<Path>();
  private final Map<Path, String[]> bridged = new HashMap<Path, String[]>(); // path -> {id, sha256}
  private Path remapped;
  private String remappedSha;
  private ZipFile remappedZip;
  String entry;
  String main;

  static ClientstepPolicy read(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    require(!lines.isEmpty() && lines.get(0).equals("clientstep-policy 1"),
        "not a clientstep policy: " + file);
    ClientstepPolicy policy = new ClientstepPolicy();
    for (int i = 1; i < lines.size(); i++) {
      String line = lines.get(i);
      if (line.trim().isEmpty() || line.startsWith("#"))
        continue;
      String[] part = line.split(" ", 4);
      String verb = part[0];
      if (verb.equals("own")) {
        policy.put(line.substring(4), new Source(Kind.OWN, "own"), null);
      } else if (verb.equals("game")) {
        policy.game(Paths.get(line.substring(5)));
      } else if (verb.equals("loader") || verb.equals("mod")) {
        Kind kind = verb.equals("loader") ? Kind.LOADER : Kind.MOD;
        policy.put(part[3], new Source(kind, part[1]), part[2]);
      } else if (verb.equals("allow")) {
        policy.allowed.add(line.substring(6));
      } else if (verb.equals("allow-archive")) {
        policy.allowedArchives.add(part[1]);
      } else if (verb.equals("noop")) {
        policy.addNoop(line.substring(5));
      } else if (verb.equals("comparable")) {
        policy.addComparable(part);
      } else if (verb.equals("hooks") || verb.equals("mod-seed")) {
        // Consumed by ClientstepLoaderHooks inside the twin.
      } else if (verb.equals("remapped")) {
        policy.remappedSha = part[1];
        policy.remapped = real(Paths.get(line.substring(10 + part[1].length())));
      } else if (verb.equals("bridged")) { // an archive a loader bridge writes at launch: verified when used
        policy.bridged.put(real(Paths.get(part[3])), new String[] {part[1], part[2]});
      } else if (verb.equals("nested")) {
        policy.nestedDirs.add(real(Paths.get(line.substring(7))));
      } else if (verb.equals("entry")) {
        policy.entry = part[1];
      } else if (verb.equals("main")) {
        policy.main = part[1];
      } else {
        throw new IllegalStateException("unknown policy line: " + line);
      }
    }
    return policy;
  }

  private void game(Path path) throws IOException {
    put(path.toString(), new Source(Kind.GAME, "minecraft"), null);
    if (Files.isRegularFile(path)) {
      ZipFile zip = new ZipFile(path.toFile());
      try {
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
          String name = entries.nextElement().getName();
          if (name.endsWith(".class"))
            gameClasses.add(name.substring(0, name.length() - 6));
        }
      } finally {
        zip.close();
      }
    }
  }

  private void put(String location, Source source, String sha256) throws IOException {
    Path path = real(Paths.get(location));
    if (sha256 != null) {
      require(Files.isRegularFile(path), source.id + " archive is missing: " + path);
      String actual = sha256(Files.readAllBytes(path));
      require(actual.equals(sha256), source.id + " archive does not match pinned sha256: " + path);
    }
    require(sources.put(path, source) == null, "a policy names one path twice: " + path);
    if (sha256 != null && Files.isRegularFile(path)) {
      InputStream in = Files.newInputStream(path);
      try {
        nested(new ZipInputStream(in), source);
      } finally {
        in.close();
      }
    }
  }

  private void nested(ZipInputStream zip, Source parent) throws IOException {
    for (ZipEntry ze = zip.getNextEntry(); ze != null; ze = zip.getNextEntry()) {
      if (ze.getName().startsWith("META-INF/jars/") && ze.getName().endsWith(".jar")) {
        byte[] bytes = readFully(zip);
        Source source = new Source(parent.kind, parent.id + "!" + ze.getName().substring(14));
        String hash = sha256(bytes);
        if (!nestedHashes.containsKey(hash))
          nestedHashes.put(hash, source);
        nested(new ZipInputStream(new ByteArrayInputStream(bytes)), source);
      }
    }
  }

  static Path real(Path path) throws IOException {
    Path absolute = path.toAbsolutePath().normalize();
    return Files.exists(absolute) ? absolute.toRealPath() : absolute;
  }

  private synchronized Source lazy(Path path) throws IOException {
    Source known = sources.get(path);
    if (known != null)
      return known;
    for (Path archive : new ArrayList<Path>(bridged.keySet()))
      if (archive.equals(path) || nestedDirs.contains(path.getParent())) {
        String[] pinned = bridged.remove(archive);
        put(archive.toString(), new Source(Kind.MOD, pinned[0]), pinned[1]);
      }
    if (sources.containsKey(path))
      return sources.get(path);
    if (path.equals(remapped)) {
      String actual = contentHash(path);
      require(actual.equals(remappedSha),
          "remapped game JAR does not match its pinned content hash: " + path + " " + actual);
      remappedZip = new ZipFile(path.toFile());
      sources.put(path, new Source(Kind.GAME, "minecraft"));
    } else if (nestedDirs.contains(path.getParent()) && Files.isRegularFile(path)) {
      Source source = nestedHashes.get(sha256(Files.readAllBytes(path)));
      require(source != null, "extracted archive matches no archive nested in a pinned one: " + path);
      sources.put(path, source);
    }
    return sources.get(path);
  }

  static String contentHash(Path jar) throws IOException {
    TreeMap<String, String> entries = new TreeMap<String, String>();
    ZipFile zip = new ZipFile(jar.toFile());
    try {
      Enumeration<? extends ZipEntry> all = zip.entries();
      while (all.hasMoreElements()) {
        ZipEntry ze = all.nextElement();
        if (!ze.isDirectory()) {
          InputStream in = zip.getInputStream(ze);
          try {
            entries.put(ze.getName(), sha256(readFully(in)));
          } finally {
            in.close();
          }
        }
      }
    } finally {
      zip.close();
    }
    StringBuilder text = new StringBuilder();
    for (Map.Entry<String, String> e : entries.entrySet())
      text.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
    return sha256(text.toString().getBytes(StandardCharsets.UTF_8));
  }

  synchronized byte[] original(String name) throws IOException {
    ZipEntry ze = remappedZip == null ? null : remappedZip.getEntry(name + ".class");
    if (ze == null)
      return null;
    InputStream in = remappedZip.getInputStream(ze);
    try {
      return readFully(in);
    } finally {
      in.close();
    }
  }

  boolean remapped() {
    return remapped != null;
  }

  String driverPrefix() {
    if (!remapped())
      return "";
    int slash = main == null ? -1 : main.lastIndexOf('/');
    return slash >= 0 ? main.substring(0, slash + 1) : "";
  }

  Source source(String name, ProtectionDomain domain) {
    URL location = domain == null || domain.getCodeSource() == null
        ? null : domain.getCodeSource().getLocation();
    if (location == null) {
      if (name.startsWith("jdk/proxy") || name.startsWith("com/sun/proxy"))
        return new Source(Kind.OWN, "jdk");
      return null;
    }
    try {
      return lazy(real(Paths.get(location.toURI())));
    } catch (URISyntaxException error) {
      return null;
    } catch (IllegalArgumentException error) {
      return null;
    } catch (IOException error) {
      return null;
    }
  }

  boolean overridesGame(String name) {
    return gameClasses.contains(name);
  }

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

  synchronized List<String> used() {
    return new ArrayList<String>(used);
  }

  private void addNoop(String spec) {
    int hash = spec.indexOf('#');
    require(hash > 0 && hash + 1 < spec.length(), "malformed noop line: " + spec);
    String owner = spec.substring(0, hash);
    Set<String> set = noops.get(owner);
    if (set == null) {
      set = new HashSet<String>();
      noops.put(owner, set);
    }
    set.add(spec.substring(hash + 1));
  }

  Set<String> noops(String name) {
    Set<String> set = noops.get(name);
    return set == null ? Collections.<String>emptySet() : set;
  }

  private void addComparable(String[] part) {
    require(part.length == 4, "malformed comparable line");
    comparables.put(part[1], new String[] {part[2], part[3]});
  }

  String[] comparable(String name) {
    return comparables.get(name);
  }

  private static byte[] readFully(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int count;
    while ((count = in.read(buffer)) >= 0)
      out.write(buffer, 0, count);
    return out.toByteArray();
  }

  private static String sha256(byte[] bytes) {
    return HexDigest.hex(HexDigest.sha256().digest(bytes));
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
