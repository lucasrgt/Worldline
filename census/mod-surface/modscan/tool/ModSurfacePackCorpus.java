import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The {@code launcherpacks} corpus of the mod-surface censuses: every distinct mod archive that a
 * {@code ModScan launcherpacks-fetch} index lists, across all pack builds, read from
 * {@code <dir>/index.tsv}. Paths in the index are relative to the {@code local/} tree, so an
 * archive another local corpus already holds is read from there. Each archive counts under the
 * launcher's mod name (a pack zip's archives under their file name without version), and the
 * census merges names further by mod identity. Loader archives are left out.
 */
final class ModSurfacePackCorpus {
  /** One archive: its counting label and whether it is a dedicated-server build. */
  record Archive(String label, boolean server) {
  }

  private ModSurfacePackCorpus() {
  }

  /** Adds every archive as a census candidate tagged {@code launcherpacks}. */
  static Map<Path, Archive> candidates(List<Path> dirs,
      List<ModSurfaceB173ArchiveWalk.Candidate> out) throws IOException {
    Map<Path, Archive> archives = dirs.isEmpty() ? Map.of() : archives(dirs);
    for (Path file : archives.keySet()) {
      out.add(new ModSurfaceB173ArchiveWalk.Candidate(file, ModSurfaceCommunity.LAUNCHERPACKS));
    }
    return archives;
  }

  static Map<Path, Archive> archives(List<Path> dirs) throws IOException {
    Map<String, String[]> bySha = new TreeMap<>();
    Map<String, Path> dirOf = new TreeMap<>();
    for (Path dir : dirs) {
      Path index = dir.resolve("index.tsv");
      if (!Files.isRegularFile(index)) {
        throw new IllegalArgumentException("launcher-pack dir has no index.tsv: " + dir);
      }
      List<String> lines = Files.readAllLines(index, StandardCharsets.UTF_8);
      for (String line : lines.subList(1, lines.size())) {
        String[] row = line.split("\t", -1);
        if (row.length >= 12 && !bySha.containsKey(row[5])) {
          bySha.put(row[5], row);
          dirOf.put(row[5], dir);
        }
      }
    }
    Map<Path, Archive> out = new LinkedHashMap<>();
    for (Map.Entry<String, String[]> e : bySha.entrySet()) {
      String[] row = e.getValue();
      if (isLoader(row[4])) {
        continue;
      }
      Path localRoot = dirOf.get(e.getKey()).toAbsolutePath().normalize().getParent().getParent();
      Path file = localRoot.resolve(row[7]);
      if (!Files.isRegularFile(file)) {
        throw new IllegalArgumentException("indexed launcher-pack file is missing: " + file);
      }
      String name = row[11].contains("pack-zip") ? row[4] : row[2];
      out.put(file, new Archive("lp:" + label(name), "server".equals(row[9])));
    }
    return out;
  }

  /** A mod name without archive extension, side words or a trailing version. */
  static String label(String name) {
    String n = name.toLowerCase(Locale.ROOT).replaceAll("\\.(jar|zip|litemod)$", "")
        .replaceAll("[\\s_+]+", "-");
    n = n.replaceAll("-(client|server|universal|ssp|smp)(?=-|$)", "");
    String stripped = n.replaceAll("-?v?\\d[\\w.()-]*$", "");
    return stripped.isEmpty() ? n : stripped;
  }

  static boolean isLoader(String file) {
    String lower = file.toLowerCase(Locale.ROOT);
    return lower.startsWith("modloader") || lower.startsWith("minecraftforge")
        || lower.startsWith("forge-") || lower.startsWith("fml-")
        || lower.startsWith("audiomod") || lower.startsWith("guiapi")
        || lower.startsWith("playerapi") || lower.startsWith("shockahpi");
  }
}
