import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Turns one launcher download into stored mod units for {@code ModScan launcherpacks-fetch}.
 * An archive with classes is a unit. An archive without classes (a Technic mod wrapper, a pack
 * zip) is opened and each nested archive is examined the same way. Entries byte-identical to the
 * official client or server JAR of the era, and Mojang's signature files, are dropped, so a
 * bundled game JAR keeps only the classes a jar-mod changed or added; an archive left without
 * classes is not kept. Units already present in another local corpus are referenced there by
 * SHA-256 instead of stored again.
 */
final class ModSurfacePackStore {
  private static final Pattern LIBRARY = Pattern.compile("(?i)^(lwjgl|jinput|jutils"
      + "|codec(jorbis|wav|ibxm)|library(lwjgl|javasound)|soundsystem|guava|asm-|scala-|argo-"
      + "|bcprov|commons-|trove4j|jopt|log4j|netty|gson|joda-|snakeyaml|slick|natives).*");
  /** An optional top folder that cannot be a Java package (such as a pack or instance name). */
  private static final String TOP = "(?:(?:[^/]*[^a-z0-9_/][^/]*|minecraft)/)?";
  private static final Pattern LAYOUT =
      Pattern.compile("^" + TOP + "(?i:mods|coremods|bin|instMods|jarmods)/");
  private static final Pattern FOLDER_MOD =
      Pattern.compile("^(" + TOP + "(?i:mods|coremods)/[^/]+/).+");
  private static final Pattern OBFUSCATED = Pattern.compile("[a-z]{1,3}\\.class");
  private static final byte[] CLIENT_MAIN = bytes("net/minecraft/client/Minecraft");
  private static final byte[] SERVER_MAIN = bytes("net/minecraft/server/MinecraftServer");

  record Unit(String file, String sha256, String path, String entry, String side, String note,
      long bytes) {
  }

  /** The units of one download, or the reason the pack build cannot count for this era. */
  record Result(List<Unit> units, List<String> notes, String eraMismatch) {
  }

  private final String era;
  private final Path out;
  private final Path localRoot;
  private final Map<String, String> vanilla = new TreeMap<>();
  private final Map<String, String> others = new TreeMap<>();
  private boolean serverPack;

  ModSurfacePackStore(String era, Path out, Path localRoot, List<Path> vanillaJars,
      List<String> otherCorpora) throws Exception {
    this.era = era;
    this.out = out;
    this.localRoot = localRoot;
    for (Path jar : vanillaJars) {
      try (ZipFile zip = new ZipFile(jar.toFile())) {
        for (ZipEntry e : Collections.list(zip.entries())) {
          if (!e.isDirectory()) {
            vanilla.put(e.getName() + "\t" + sha(zip, e), "");
          }
        }
      }
    }
    for (String corpus : otherCorpora) {
      Path dir = localRoot.resolve(corpus);
      if (!Files.isDirectory(dir)) {
        continue;
      }
      List<Path> files = new ArrayList<>();
      listArchives(dir, 3, files);
      for (Path f : files) {
        others.putIfAbsent(HexDigest.sha256Hex(Files.readAllBytes(f)),
            localRoot.relativize(f).toString());
      }
    }
  }

  /** Mod archives in {@code dir} and its subdirectories down to {@code depth} levels, sorted. */
  private static void listArchives(Path dir, int depth, List<Path> out) throws IOException {
    List<Path> entries;
    try (Stream<Path> list = Files.list(dir)) {
      entries = list.sorted().toList();
    }
    for (Path p : entries) {
      String n = p.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
      if (Files.isDirectory(p) && depth > 0) {
        listArchives(p, depth - 1, out);
      } else if (Files.isRegularFile(p)
          && (n.endsWith(".jar") || n.endsWith(".zip") || n.endsWith(".litemod"))) {
        out.add(p);
      }
    }
  }

  /** Corpus directory of a SHA-256 already present in another local corpus, else null. */
  String otherCorpus(String sha256) {
    String path = others.get(sha256);
    return path == null ? null : path.substring(0, path.indexOf('/'));
  }

  /** Units of one download; {@code side} "server" marks a server pack's archives as server. */
  Result units(Path download, String name, String side) throws Exception {
    serverPack = "server".equals(side);
    List<Unit> units = new ArrayList<>();
    List<String> notes = new ArrayList<>();
    String mismatch = explore(download, "", name, units, notes);
    return new Result(units, notes, mismatch);
  }

  private String explore(Path archive, String entry, String name, List<Unit> units,
      List<String> notes) throws Exception {
    List<String> nested = new ArrayList<>();
    Map<String, List<ZipEntry>> folders = new TreeMap<>();
    int classes = 0;
    int rootClasses = 0;
    int otherClasses = 0;
    boolean layout = false;
    try (ZipFile zip = new ZipFile(archive.toFile())) {
      for (ZipEntry e : Collections.list(zip.entries())) {
        String n = e.getName();
        if (n.contains("__MACOSX/") || n.substring(n.lastIndexOf('/') + 1).startsWith("._")) {
          continue;
        }
        Matcher folder = FOLDER_MOD.matcher(n);
        if (folder.matches()) {
          folders.computeIfAbsent(folder.group(1), k -> new ArrayList<>()).add(e);
        }
        if (n.endsWith(".class")) {
          classes++;
          rootClasses += n.indexOf('/') < 0 ? 1 : 0;
          otherClasses += folder.matches() ? 0 : 1;
        } else if (!e.isDirectory() && ZipReader.isArchiveName(n)) {
          nested.add(n);
          layout |= LAYOUT.matcher(n).find();
        }
      }
      // A pack zip or launcher wrapper holds mods; any other archive with classes is one mod.
      if (classes > 0 && (rootClasses > 0 || !layout && otherClasses > 0)) {
        return unit(zip, archive, entry, name, units, notes);
      }
      for (Map.Entry<String, List<ZipEntry>> f : folders.entrySet()) {
        folderMod(zip, f.getKey(), f.getValue(), entry, units, notes);
      }
      for (String n : nested) {
        String base = n.substring(n.lastIndexOf('/') + 1);
        String at = entry.isEmpty() ? n : entry + "!/" + n;
        if (LIBRARY.matcher(base).matches()) {
          notes.add("library " + at);
          continue;
        }
        Path tmp = Files.createTempFile(out, ".nested-", ".zip");
        try {
          try (InputStream in = zip.getInputStream(zip.getEntry(n))) {
            Files.copy(in, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
          }
          String mismatch = explore(tmp, at, base, units, notes);
          if (mismatch != null) {
            return mismatch;
          }
        } catch (java.util.zip.ZipException bad) {
          notes.add("unreadable " + at);
        } finally {
          Files.deleteIfExists(tmp);
        }
      }
    }
    return null;
  }

  /** An unpacked mod folder under {@code mods/} or {@code coremods/}, zipped from its entries. */
  private void folderMod(ZipFile zip, String prefix, List<ZipEntry> entries, String entry,
      List<Unit> units, List<String> notes) throws Exception {
    if (entries.stream().noneMatch(e -> e.getName().endsWith(".class"))) {
      return;
    }
    Path tmp = Files.createTempFile(out, ".folder-", ".zip");
    try {
      try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(tmp))) {
        for (ZipEntry e : entries) {
          if (!e.isDirectory()) {
            ZipEntry copy = new ZipEntry(e.getName().substring(prefix.length()));
            copy.setTime(e.getTime());
            zos.putNextEntry(copy);
            try (InputStream in = zip.getInputStream(e)) {
              in.transferTo(zos);
            }
            zos.closeEntry();
          }
        }
      }
      String base = prefix.substring(0, prefix.length() - 1);
      String at = entry.isEmpty() ? prefix : entry + "!/" + prefix;
      try (ZipFile folder = new ZipFile(tmp.toFile())) {
        unit(folder, tmp, at, base.substring(base.lastIndexOf('/') + 1) + ".zip", units, notes);
      }
      notes.add("folder-mod " + at);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  private String unit(ZipFile zip, Path archive, String entry, String name, List<Unit> units,
      List<String> notes) throws Exception {
    String at0 = entry.isEmpty() ? "(download)" : entry;
    if (zip.getEntry("plugin.yml") != null) {
      notes.add("bukkit-plugin " + at0);
      return null;
    }
    long serverImpl = Collections.list(zip.entries()).stream().map(ZipEntry::getName)
        .filter(n -> n.startsWith("org/bukkit/craftbukkit/")
            || n.startsWith("net/minecraft/server/") && n.endsWith(".class")
            && !n.startsWith("net/minecraft/server/MinecraftServer"))
        .count();
    if (serverImpl >= 50) {
      notes.add("server-jar-dropped " + at0);
      return null;
    }
    List<ZipEntry> keep = new ArrayList<>();
    int dropped = 0;
    int obfuscated = 0;
    int obfuscatedVanilla = 0;
    int keptClasses = 0;
    boolean client = false;
    boolean server = false;
    for (ZipEntry e : Collections.list(zip.entries())) {
      String n = e.getName();
      boolean obf = OBFUSCATED.matcher(n).matches();
      obfuscated += obf ? 1 : 0;
      boolean same = !e.isDirectory() && vanilla.containsKey(n + "\t" + sha(zip, e));
      obfuscatedVanilla += obf && same ? 1 : 0;
      if (same || n.startsWith("META-INF/MOJANG_C.")) {
        dropped++;
        continue;
      }
      keep.add(e);
      if (n.endsWith(".class")) {
        keptClasses++;
        byte[] data = zip.getInputStream(e).readAllBytes();
        client |= contains(data, CLIENT_MAIN);
        server |= contains(data, SERVER_MAIN);
      }
    }
    String at = entry.isEmpty() ? "(download)" : entry;
    boolean gameJar = obfuscated >= ModSurfaceCommunity.GAME_BUILD_CLASSES;
    if (gameJar && obfuscatedVanilla * 2 < obfuscated) {
      return "game JAR " + at + " is not " + era + " (" + obfuscatedVanilla + "/" + obfuscated
          + " vanilla classes match)";
    }
    if (keptClasses == 0) {
      notes.add("vanilla-only " + at);
      return null;
    }
    byte[] data = dropped == 0 ? Files.readAllBytes(archive) : rebuild(zip, keep);
    String sha256 = HexDigest.sha256Hex(data);
    String file = safeName(name);
    String note = dropped == 0 ? "" : "stripped-vanilla:" + dropped;
    String path = others.get(sha256);
    if (path == null) {
      Path target = out.resolve(era).resolve(sha256).resolve(file);
      if (!Files.isRegularFile(target)) {
        Files.createDirectories(target.getParent());
        Files.write(target, data);
      }
      path = localRoot.relativize(target).toString();
    } else {
      note = (note.isEmpty() ? "" : note + ",") + "dup:" + path.substring(0, path.indexOf('/'));
    }
    String side = client && server ? "universal"
        : client ? "client" : server || serverPack ? "server" : "unknown";
    units.add(new Unit(file, sha256, path, entry, side, note, data.length));
    return null;
  }

  private static byte[] rebuild(ZipFile zip, List<ZipEntry> keep) throws IOException {
    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    try (ZipOutputStream zos = new ZipOutputStream(buffer)) {
      for (ZipEntry e : keep) {
        ZipEntry copy = new ZipEntry(e.getName());
        copy.setTime(e.getTime());
        zos.putNextEntry(copy);
        if (!e.isDirectory()) {
          try (InputStream in = zip.getInputStream(e)) {
            in.transferTo(zos);
          }
        }
        zos.closeEntry();
      }
    }
    return buffer.toByteArray();
  }

  static String safeName(String name) {
    String n = name.replaceAll("[^A-Za-z0-9._+() -]", "_");
    return n.isEmpty() || n.startsWith(".") ? "_" + n : n;
  }

  private static String sha(ZipFile zip, ZipEntry e) throws Exception {
    try (InputStream in = zip.getInputStream(e)) {
      return HexDigest.sha256Hex(in.readAllBytes());
    }
  }

  private static boolean contains(byte[] data, byte[] needle) {
    outer:
    for (int i = 0; i + needle.length <= data.length; i++) {
      for (int j = 0; j < needle.length; j++) {
        if (data[i + j] != needle[j]) {
          continue outer;
        }
      }
      // A longer name with this prefix (MinecraftApplet, MinecraftServerGui) is not the main class.
      int end = i + needle.length;
      if (end == data.length || data[end] == ';' || data[end] < 0x30) {
        return true;
      }
    }
    return false;
  }

  private static byte[] bytes(String s) {
    return s.getBytes(StandardCharsets.UTF_8);
  }
}
