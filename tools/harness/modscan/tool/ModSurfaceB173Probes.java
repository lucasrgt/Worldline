import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * First-party probe identities read from the {@code loaders/probes/} source tree. The census excludes
 * every archive that carries a probe mod id, holds only probe classes, or keeps a probe file name,
 * whether or not an {@code loaders/mods/} descriptor names it.
 */
final class ModSurfaceB173Probes {
  static final String TREE = "loaders/probes";
  private static final String FILE_PREFIX = "worldline-probe-";

  final Set<String> packages = new TreeSet<String>();
  final Set<String> defaultClasses = new TreeSet<String>();
  final Set<String> modIds = new TreeSet<String>();

  private ModSurfaceB173Probes() {
  }

  /** Reads the probe tree under {@code root}; a missing or empty tree fails closed. */
  static ModSurfaceB173Probes load(Path root) throws IOException {
    Path tree = root.resolve(TREE);
    if (!Files.isDirectory(tree)) {
      throw new IllegalStateException("first-party probe tree is missing: " + tree);
    }
    ModSurfaceB173Probes probes = new ModSurfaceB173Probes();
    Deque<Path> queue = new ArrayDeque<Path>();
    queue.add(tree);
    while (!queue.isEmpty()) {
      List<Path> children;
      try (Stream<Path> stream = Files.list(queue.poll())) {
        children = stream.sorted().toList();
      }
      for (Path child : children) {
        String name = child.getFileName().toString();
        if (Files.isDirectory(child)) {
          queue.add(child);
        } else if (name.endsWith(".java")) {
          probes.addSource(name.substring(0, name.length() - ".java".length()),
              Files.readAllLines(child, StandardCharsets.UTF_8));
        } else if (name.equals("fabric.mod.json")) {
          Map<?, ?> json = JsonLite.asObject(JsonLite.parse(
              new String(Files.readAllBytes(child), StandardCharsets.UTF_8)));
          String id = json == null ? null : JsonLite.asString(json.get("id"));
          if (id != null && !id.isEmpty()) {
            probes.modIds.add(id);
          }
        }
      }
    }
    if (probes.packages.isEmpty() && probes.defaultClasses.isEmpty()) {
      throw new IllegalStateException("first-party probe tree holds no probe sources: " + tree);
    }
    return probes;
  }

  private void addSource(String stem, List<String> lines) {
    for (String line : lines) {
      String trimmed = line.trim();
      if (trimmed.startsWith("package ") && trimmed.endsWith(";")) {
        String name = trimmed.substring("package ".length(), trimmed.length() - 1).trim();
        if (!name.startsWith("worldline.")) {
          throw new IllegalStateException("probe source outside the worldline namespace: " + stem);
        }
        packages.add(name.replace('.', '/') + "/");
        return;
      }
    }
    defaultClasses.add(stem);
  }

  /** Returns the exclusion reason when the archive is a first-party probe, otherwise null. */
  String reason(String fileName, ZipReader.ZipContents contents) {
    String fabric = contents.textEntries().get("fabric.mod.json");
    if (fabric != null) {
      Map<?, ?> json = JsonLite.asObject(JsonLite.parse(fabric));
      String id = json == null ? null : JsonLite.asString(json.get("id"));
      for (String probeId : modIds) {
        if (id != null && (id.equals(probeId) || id.startsWith(probeId + "-"))) {
          return "first-party-probe:mod-id:" + id;
        }
      }
    }
    if (!contents.classes().isEmpty() && onlyProbeClasses(contents.classes().keySet())) {
      return "first-party-probe:probe-classes";
    }
    if (fileName.toLowerCase(Locale.ROOT).startsWith(FILE_PREFIX)) {
      return "first-party-probe:file-name";
    }
    return null;
  }

  private boolean onlyProbeClasses(Set<String> entries) {
    for (String entry : entries) {
      String name = entry.substring(0, entry.length() - ".class".length());
      int dollar = name.indexOf('$', name.lastIndexOf('/') + 1);
      String outer = dollar < 0 ? name : name.substring(0, dollar);
      int slash = outer.lastIndexOf('/');
      if (slash < 0 ? !defaultClasses.contains(outer) : !inProbePackage(outer.substring(0, slash + 1))) {
        return false;
      }
    }
    return true;
  }

  private boolean inProbePackage(String packagePath) {
    for (String prefix : packages) {
      if (packagePath.startsWith(prefix)) {
        return true;
      }
    }
    return false;
  }
}
