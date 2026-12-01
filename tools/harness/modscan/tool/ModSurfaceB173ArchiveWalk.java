import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.function.IntFunction;
import java.util.stream.Stream;

/**
 * Directory traversal, MultiMC display-name metadata parsing, and {@code artifacts/} descriptor
 * loading for {@link ModSurfaceB173Corpus}. Uses iterative {@code Files.list} traversal.
 */
final class ModSurfaceB173ArchiveWalk {
  static final class Candidate {
    final Path path;
    final String sourceTag;

    Candidate(Path path, String sourceTag) {
      this.path = path;
      this.sourceTag = sourceTag;
    }
  }

  static final class ArtifactMeta {
    final String id;
    final String era;
    final String side;
    final boolean isLoader;

    ArtifactMeta(String id, String era, String side, boolean isLoader) {
      this.id = id;
      this.era = era;
      this.side = side;
      this.isLoader = isLoader;
    }
  }

  private ModSurfaceB173ArchiveWalk() {
  }

  static void collectModpackDir(
      Path dir, Map<String, String> mmcNames, List<Candidate> out) throws IOException {
    if (!Files.isDirectory(dir)) {
      throw new IllegalArgumentException("not a directory: " + dir);
    }
    for (Path p : listSorted(dir)) {
      String fn = p.getFileName().toString().toLowerCase(Locale.ROOT);
      if (Files.isRegularFile(p) && fn.endsWith(".zip")) {
        extractMmcDisplayNames(p, mmcNames);
      }
    }
    collectIfDir(dir.resolve("cache_e2e/jarmods"), "jarmod", out);
    collectIfDir(dir.resolve("cache_e2e/mods"), "pack-mod", out);
    collectIfDir(dir.resolve("unpacked/mods"), "pack-mod", out);
  }

  private static void collectIfDir(Path dir, String tag, List<Candidate> out) throws IOException {
    if (Files.isDirectory(dir)) {
      collectFiles(dir, tag, out);
    }
  }

  static void collectFiles(Path rootInput, String tag, List<Candidate> out) throws IOException {
    if (Files.isRegularFile(rootInput)) {
      if (ZipReader.isArchiveName(rootInput.getFileName().toString())) {
        out.add(new Candidate(rootInput.toAbsolutePath().normalize(), tag));
      }
      return;
    }
    if (!Files.isDirectory(rootInput)) {
      throw new IllegalArgumentException("missing path: " + rootInput);
    }
    Deque<Path> queue = new ArrayDeque<Path>();
    queue.add(rootInput.toAbsolutePath().normalize());
    while (!queue.isEmpty()) {
      for (Path child : listSorted(queue.poll())) {
        if (Files.isDirectory(child)) {
          queue.add(child);
        } else if (Files.isRegularFile(child)
            && ZipReader.isArchiveName(child.getFileName().toString())) {
          out.add(new Candidate(child, tag));
        }
      }
    }
  }

  static Map<String, ArtifactMeta> loadArtifactMetadata(Path root) throws IOException {
    Map<String, ArtifactMeta> map = new TreeMap<String, ArtifactMeta>();
    loadPropDir(root.resolve("artifacts/loaders"), true, map);
    loadPropDir(root.resolve("artifacts/mods"), false, map);
    return map;
  }

  private static void extractMmcDisplayNames(Path zipPath, Map<String, String> out)
      throws IOException {
    ZipReader.ZipContents contents = ZipReader.readFile(zipPath, false);
    for (Map.Entry<String, String> entry : contents.textEntries().entrySet()) {
      String key = entry.getKey();
      if (!key.contains("patches/") || !key.endsWith(".json")) {
        continue;
      }
      Map<?, ?> patch = JsonLite.asObject(JsonLite.parse(entry.getValue()));
      List<?> jarMods = patch == null ? null : JsonLite.asArray(patch.get("jarMods"));
      if (jarMods == null || jarMods.isEmpty()) {
        continue;
      }
      Map<?, ?> first = JsonLite.asObject(jarMods.get(0));
      if (first == null) {
        continue;
      }
      String fn = JsonLite.asString(first.get("MMC-filename"));
      String disp = JsonLite.asString(first.get("MMC-displayname"));
      if (disp == null) {
        disp = JsonLite.asString(patch.get("name"));
      }
      if (fn != null && disp != null) {
        out.put(fn, disp);
      }
    }
  }

  private static void loadPropDir(
      Path dir, boolean isLoader, Map<String, ArtifactMeta> out) throws IOException {
    if (!Files.isDirectory(dir)) {
      return;
    }
    for (Path file : listSorted(dir)) {
      if (!Files.isRegularFile(file) || !file.getFileName().toString().endsWith(".properties")) {
        continue;
      }
      Properties props = new Properties();
      try (InputStream in = Files.newInputStream(file)) {
        props.load(in);
      }
      String sha = props.getProperty("expected.sha256");
      if (sha != null && !sha.trim().isEmpty()) {
        out.put(sha.trim().toLowerCase(Locale.ROOT), new ArtifactMeta(
            props.getProperty("id", file.getFileName().toString()),
            props.getProperty("era", ""), props.getProperty("side", ""), isLoader));
      }
    }
  }

  private static List<Path> listSorted(Path dir) throws IOException {
    List<Path> list = new ArrayList<Path>();
    try (Stream<Path> stream = Files.list(dir)) {
      Path[] arr = stream.toArray(new IntFunction<Path[]>() {
        @Override
        public Path[] apply(int n) {
          return new Path[n];
        }
      });
      Collections.addAll(list, arr);
    }
    Collections.sort(list);
    return list;
  }
}
