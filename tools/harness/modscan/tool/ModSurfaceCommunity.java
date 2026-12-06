import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Corpus selection for the mod-surface censuses. The {@code local} corpus is every archive given
 * by the older input flags (the MangoPack instance for Beta 1.7.3); the {@code community} corpus
 * is each project's newest file in a {@code ModScan community-fetch} directory, read from its
 * {@code index.tsv}; the {@code launcherpacks} corpus is read by {@link ModSurfacePackCorpus}. A
 * census names its corpora with {@code --corpus local,community,launcherpacks}.
 */
final class ModSurfaceCommunity {
  static final String LOCAL = "local";
  static final String COMMUNITY = "community";
  static final String LAUNCHERPACKS = "launcherpacks";
  static final int GAME_BUILD_CLASSES = 300;

  private ModSurfaceCommunity() {
  }

  /** Parses a comma-separated corpus list such as {@code local,community}. */
  static Set<String> parseCorpora(String value) {
    Set<String> corpora = new TreeSet<String>(Arrays.asList(value.split(",")));
    for (String corpus : corpora) {
      if (!LOCAL.equals(corpus) && !COMMUNITY.equals(corpus) && !LAUNCHERPACKS.equals(corpus)) {
        throw new IllegalArgumentException(
            "unknown corpus " + corpus + " (local, community or launcherpacks)");
      }
    }
    return corpora;
  }

  /**
   * The newest indexed file of every project across {@code dirs}, as archive path to project
   * label {@code p:<project id>}. Files on disk that no index row names are ignored, so an older
   * version fetched earlier never counts twice.
   */
  static Map<Path, String> newestPerProject(List<Path> dirs) throws IOException {
    Map<String, String[]> newest = new TreeMap<String, String[]>();
    Map<String, Path> dirOf = new TreeMap<String, Path>();
    for (Path dir : dirs) {
      Path index = dir.resolve("index.tsv");
      if (!Files.isRegularFile(index)) {
        throw new IllegalArgumentException("community dir has no index.tsv: " + dir);
      }
      List<String> lines = Files.readAllLines(index, StandardCharsets.UTF_8);
      for (String line : lines.subList(1, lines.size())) {
        String[] row = line.split("\t", -1);
        String[] best = newest.get(row[1]);
        if (row.length >= 8 && (best == null || row[7].compareTo(best[7]) > 0)) {
          newest.put(row[1], row);
          dirOf.put(row[1], dir);
        }
      }
    }
    Map<Path, String> out = new LinkedHashMap<Path, String>();
    for (Map.Entry<String, String[]> e : newest.entrySet()) {
      Path file = dirOf.get(e.getKey()).resolve(e.getValue()[4]).resolve(e.getValue()[3]);
      if (!Files.isRegularFile(file)) {
        throw new IllegalArgumentException("indexed community file is missing: " + file);
      }
      out.put(file.toAbsolutePath().normalize(), "p:" + e.getKey());
    }
    return out;
  }

  /**
   * The mod identity an archive declares: its {@code fabric.mod.json} id, else its sorted
   * default-package (or MCPC {@code net/minecraft/server/}) {@code mod_*} ModLoader classes,
   * else null.
   */
  static String identityKey(Map<String, byte[]> classes, Map<String, String> textEntries) {
    String fabric = textEntries.get("fabric.mod.json");
    if (fabric != null) {
      Map<?, ?> root = JsonLite.asObject(JsonLite.parse(fabric));
      String id = root == null ? null : JsonLite.asString(root.get("id"));
      if (id != null) {
        return "fabric:" + id;
      }
    }
    Set<String> mods = new TreeSet<String>();
    for (String entry : classes.keySet()) {
      // An MCPC/Bukkit server port keeps its ModLoader classes in net/minecraft/server/.
      String name = entry.startsWith("net/minecraft/server/mod_")
          ? entry.substring("net/minecraft/server/".length()) : entry;
      if (name.startsWith("mod_") && name.indexOf('/') < 0) {
        mods.add(name);
      }
    }
    return mods.isEmpty() ? null : "modloader:" + String.join(",", mods);
  }

  /**
   * Assigns one counting label per mod: a community archive counts as its project, and archives
   * whose identity key matches a community project's key count as that project, so the same mod
   * in several versions or corpora counts once. Local archives that match no community key keep
   * {@code ownLabel}. Inputs and output are keyed by archive SHA-256.
   */
  static Map<String, String> labels(
      Map<String, String> ownLabel, Map<String, String> project, Map<String, String> key) {
    Map<String, String> projectOfKey = new TreeMap<String, String>();
    for (Map.Entry<String, String> e : new TreeMap<String, String>(project).entrySet()) {
      String k = key.get(e.getKey());
      if (k != null && !projectOfKey.containsKey(k)) {
        projectOfKey.put(k, e.getValue());
      }
    }
    Map<String, String> out = new TreeMap<String, String>();
    for (Map.Entry<String, String> e : ownLabel.entrySet()) {
      String sha = e.getKey();
      String k = key.get(sha);
      String label = k != null && projectOfKey.containsKey(k) ? projectOfKey.get(k) : null;
      out.put(sha, label != null ? label : project.containsKey(sha) ? project.get(sha) : e.getValue());
    }
    return out;
  }

  /**
   * True for a whole game build rather than a mod: an archive with at least
   * {@value #GAME_BUILD_CLASSES} default-package obfuscated class names ({@code a.class} to
   * {@code zzz.class}). The largest Beta 1.7.3 jar-mod in the local corpus overwrites 44.
   */
  static boolean isGameBuild(Set<String> classEntries) {
    int obfuscated = 0;
    for (String entry : classEntries) {
      if (entry.matches("[a-z]{1,3}\\.class")) {
        obfuscated++;
      }
    }
    return obfuscated >= GAME_BUILD_CLASSES;
  }

  static void putIfSet(Map<String, String> map, String key, String value) {
    if (value != null) {
      map.put(key, value);
    }
  }
}
