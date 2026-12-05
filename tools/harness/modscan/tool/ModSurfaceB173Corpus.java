import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * SHA-256 deduplicator and role/namespace classifier for the Beta 1.7.3 mod-surface census.
 * Excludes loaders, libraries, mappings, asset patches, non-b1.7.3 mods, and first-party probes
 * (by descriptor id or by {@link ModSurfaceB173Probes}) while retaining loaders for hierarchy-only
 * supertype resolution.
 */
final class ModSurfaceB173Corpus {
  static final String NS_CLIENT = "client";
  static final String NS_SERVER = "server";
  static final String NS_INTERMEDIARY = "intermediary";

  static final class ArchiveEntry {
    final String sha256;
    final String modId;
    final String displayName;
    final String category;
    final String namespace;
    final Path primaryPath;
    final Set<String> sourcePaths = new TreeSet<String>();
    final Map<String, byte[]> classes;
    final Map<String, String> textEntries;
    String project;
    String key;

    ArchiveEntry(
        String sha256, String modId, String displayName, String category, String namespace,
        Path primaryPath, Map<String, byte[]> classes, Map<String, String> textEntries) {
      this.sha256 = sha256;
      this.modId = modId;
      this.displayName = displayName;
      this.category = category;
      this.namespace = namespace;
      this.primaryPath = primaryPath;
      this.classes = classes;
      this.textEntries = textEntries;
    }
  }

  static final class ExcludedEntry {
    final String displayName;
    final String reason;
    final String sha256;
    final int classCount;
    final Set<String> sourcePaths = new TreeSet<String>();

    ExcludedEntry(String displayName, String reason, String sha256, int classCount) {
      this.displayName = displayName;
      this.reason = reason;
      this.sha256 = sha256;
      this.classCount = classCount;
    }
  }

  static final class LoadedCorpus {
    final List<ArchiveEntry> mods = new ArrayList<ArchiveEntry>();
    final List<ArchiveEntry> loaders = new ArrayList<ArchiveEntry>();
    final List<ExcludedEntry> excluded = new ArrayList<ExcludedEntry>();
  }

  private static final class CandidateGroup {
    final String sha256;
    final Path primaryPath;
    final Set<String> sources = new TreeSet<String>();
    String displayName;
    boolean fromJarMod;
    boolean fromPackMod;
    boolean forcedServer;
    final Set<String> corpora = new TreeSet<String>();
    String project;

    CandidateGroup(String sha256, Path primaryPath, String tag) {
      this.sha256 = sha256;
      this.primaryPath = primaryPath;
      this.fromJarMod = "jarmod".equals(tag);
      this.fromPackMod = "pack-mod".equals(tag);
      this.forcedServer = "server-extra".equals(tag);
    }
  }

  private ModSurfaceB173Corpus() {
  }

  static LoadedCorpus load(
      Path root, List<Path> modpackDirs, List<Path> stationApiDirs,
      List<Path> localModDirs, List<Path> extraClient, List<Path> extraServer,
      List<Path> communityDirs, List<Path> packDirs, Set<String> corpora) throws Exception {
    Map<String, ModSurfaceB173ArchiveWalk.ArtifactMeta> artifacts =
        ModSurfaceB173ArchiveWalk.loadArtifactMetadata(root);
    Map<String, String> mmcNames = new HashMap<String, String>();
    List<ModSurfaceB173ArchiveWalk.Candidate> candidates =
        new ArrayList<ModSurfaceB173ArchiveWalk.Candidate>();
    for (Path dir : modpackDirs) {
      ModSurfaceB173ArchiveWalk.collectModpackDir(dir, mmcNames, candidates);
    }
    collectAll(stationApiDirs, "stationapi-dir", candidates);
    collectAll(localModDirs, "local-mods", candidates);
    collectAll(extraClient, "client-extra", candidates);
    collectAll(extraServer, "server-extra", candidates);
    Map<Path, String> community = ModSurfaceCommunity.newestPerProject(communityDirs);
    for (Path file : community.keySet()) {
      candidates.add(new ModSurfaceB173ArchiveWalk.Candidate(file, "community"));
    }
    Map<Path, ModSurfacePackCorpus.Archive> packs = ModSurfacePackCorpus.candidates(packDirs,
        candidates);
    candidates.sort(Comparator.comparing(c -> c.path.toString()));

    Map<String, CandidateGroup> bySha = deduplicate(candidates, mmcNames, community, packs);
    List<CandidateGroup> ordered = new ArrayList<CandidateGroup>(bySha.values());
    Collections.sort(ordered, new Comparator<CandidateGroup>() {
      @Override
      public int compare(CandidateGroup a, CandidateGroup b) {
        int cmp = a.displayName.toLowerCase(Locale.ROOT)
            .compareTo(b.displayName.toLowerCase(Locale.ROOT));
        return cmp != 0 ? cmp : a.sha256.compareTo(b.sha256);
      }
    });
    ModSurfaceB173Probes probes = ModSurfaceB173Probes.load(root);
    LoadedCorpus corpus = new LoadedCorpus();
    for (CandidateGroup g : ordered) {
      classifyGroup(g, ZipReader.readFile(g.primaryPath, false), artifacts, probes, corpus,
          corpora);
    }
    assignModIds(corpus, corpora);
    return corpus;
  }

  private static void collectAll(
      List<Path> dirs, String tag, List<ModSurfaceB173ArchiveWalk.Candidate> out)
      throws Exception {
    for (Path dir : dirs) {
      ModSurfaceB173ArchiveWalk.collectFiles(dir, tag, out);
    }
  }

  private static Map<String, CandidateGroup> deduplicate(
      List<ModSurfaceB173ArchiveWalk.Candidate> candidates, Map<String, String> mmcNames,
      Map<Path, String> community, Map<Path, ModSurfacePackCorpus.Archive> packs)
      throws Exception {
    Map<String, CandidateGroup> bySha = new LinkedHashMap<String, CandidateGroup>();
    for (ModSurfaceB173ArchiveWalk.Candidate c : candidates) {
      String sha = HexDigest.sha256Hex(Files.readAllBytes(c.path));
      CandidateGroup group = bySha.get(sha);
      if (group == null) {
        group = new CandidateGroup(sha, c.path, c.sourceTag);
        bySha.put(sha, group);
      }
      String fn = c.path.getFileName().toString();
      group.sources.add(c.sourceTag + ":" + fn);
      boolean fromPack = ModSurfaceCommunity.LAUNCHERPACKS.equals(c.sourceTag);
      boolean fromCommunity = ModSurfaceCommunity.COMMUNITY.equals(c.sourceTag);
      group.corpora.add(fromPack || fromCommunity ? c.sourceTag : ModSurfaceCommunity.LOCAL);
      group.project = fromCommunity ? community.get(c.path) : group.project == null && fromPack
          ? packs.get(c.path).label() : group.project;
      group.forcedServer |= fromPack && packs.get(c.path).server();
      if ("jarmod".equals(c.sourceTag)) {
        group.fromJarMod = true;
      } else if ("pack-mod".equals(c.sourceTag)) {
        group.fromPackMod = true;
      } else if ("server-extra".equals(c.sourceTag)) {
        group.forcedServer = true;
      }
      if (mmcNames.containsKey(fn)) {
        group.displayName = mmcNames.get(fn);
      } else if (group.displayName == null) {
        group.displayName = fn;
      }
    }
    return bySha;
  }

  private static void assignModIds(LoadedCorpus corpus, Set<String> corpora) {
    corpus.mods.sort(Comparator.comparing(
        (ArchiveEntry e) -> e.displayName.toLowerCase(Locale.ROOT)).thenComparing(e -> e.sha256));
    Map<String, String> own = new TreeMap<String, String>();
    Map<String, String> project = new TreeMap<String, String>();
    Map<String, String> key = new TreeMap<String, String>();
    for (int i = 0; i < corpus.mods.size(); i++) {
      ArchiveEntry e = corpus.mods.get(i);
      own.put(e.sha256, String.format(Locale.ROOT, "m%03d:%s",
          Integer.valueOf(i + 1), e.sha256.substring(0, 12)));
      ModSurfaceCommunity.putIfSet(project, e.sha256, e.project);
      ModSurfaceCommunity.putIfSet(key, e.sha256, e.key);
    }
    Map<String, String> labels = !corpora.equals(Set.of(ModSurfaceCommunity.LOCAL))
        ? ModSurfaceCommunity.labels(own, project, key) : own;
    for (int i = 0; i < corpus.mods.size(); i++) {
      ArchiveEntry e = corpus.mods.get(i);
      String id = labels.get(e.sha256);
      ArchiveEntry next = new ArchiveEntry(e.sha256, id, e.displayName, e.category,
          e.namespace, e.primaryPath, e.classes, e.textEntries);
      next.sourcePaths.addAll(e.sourcePaths);
      corpus.mods.set(i, next);
    }
  }

  private static void classifyGroup(
      CandidateGroup g, ZipReader.ZipContents contents,
      Map<String, ModSurfaceB173ArchiveWalk.ArtifactMeta> artifacts,
      ModSurfaceB173Probes probes, LoadedCorpus corpus, Set<String> corpora) {
    String lower = g.displayName.toLowerCase(Locale.ROOT);
    ModSurfaceB173ArchiveWalk.ArtifactMeta meta = artifacts.get(g.sha256);
    if (meta != null) {
      if (meta.isLoader) {
        addLoader(g, contents, "loader:" + meta.id, corpus);
        return;
      }
      if (!"b1.7.3".equals(meta.era)) {
        addExcluded(g, "non-b1.7.3-era:" + meta.era, contents.classes().size(), corpus);
        return;
      }
      if (meta.id.startsWith("worldline-probe-")) {
        addExcluded(g, "first-party-probe:" + meta.id, contents.classes().size(), corpus);
        return;
      }
    }
    String probe = probes.reason(g.primaryPath.getFileName().toString(), contents);
    if (probe != null) {
      addExcluded(g, probe, contents.classes().size(), corpus);
      return;
    }
    if (contents.textEntries().containsKey("mappings/mappings.tiny")) {
      addExcluded(g, "mappings-archive", contents.classes().size(), corpus);
    } else if (isStationApiShell(lower, contents)) {
      addLoader(g, contents, "loader:stationapi", corpus);
    } else if (contents.classes().isEmpty()) {
      addExcluded(g, "asset-only", 0, corpus);
    } else if (isLoaderArchive(lower, contents)) {
      addLoader(g, contents, "loader-or-api", corpus);
    } else if (isRuntimeLibOnly(contents.classes().keySet())) {
      addExcluded(g, "runtime-lib", contents.classes().size(), corpus);
    } else if (ModSurfaceCommunity.isGameBuild(contents.classes().keySet())) {
      addExcluded(g, "game-build", contents.classes().size(), corpus);
    } else if (!Collections.disjoint(g.corpora, corpora)) {
      boolean isFabric = contents.textEntries().containsKey("fabric.mod.json");
      boolean isServer = g.forcedServer || (meta != null && "server".equals(meta.side));
      String ns = isFabric ? NS_INTERMEDIARY : (isServer ? NS_SERVER : NS_CLIENT);
      String cat = isFabric ? "stationapi-mod"
          : (isServer ? "server-mod" : (g.fromJarMod && !g.fromPackMod ? "jar-mod" : "mod"));
      ArchiveEntry entry = new ArchiveEntry(g.sha256, g.sha256.substring(0, 12), g.displayName,
          cat, ns, g.primaryPath, contents.classes(), contents.textEntries());
      entry.sourcePaths.addAll(g.sources);
      entry.project = g.project;
      entry.key = ModSurfaceCommunity.identityKey(contents.classes(), contents.textEntries());
      corpus.mods.add(entry);
    }
  }

  private static void addLoader(
      CandidateGroup g, ZipReader.ZipContents contents, String reason, LoadedCorpus corpus) {
    ArchiveEntry loader = new ArchiveEntry(g.sha256, g.sha256.substring(0, 12), g.displayName,
        "loader", reason.contains("stationapi") ? NS_INTERMEDIARY : NS_CLIENT,
        g.primaryPath, contents.classes(), contents.textEntries());
    loader.sourcePaths.addAll(g.sources);
    corpus.loaders.add(loader);
    addExcluded(g, reason, contents.classes().size(), corpus);
  }

  private static void addExcluded(
      CandidateGroup g, String reason, int classes, LoadedCorpus corpus) {
    ExcludedEntry ex = new ExcludedEntry(g.displayName, reason, g.sha256, classes);
    ex.sourcePaths.addAll(g.sources);
    corpus.excluded.add(ex);
  }

  private static boolean isStationApiShell(String lower, ZipReader.ZipContents contents) {
    if (lower.startsWith("stationapi-")) {
      return true;
    }
    String fj = contents.textEntries().get("fabric.mod.json");
    if (fj != null) {
      Map<?, ?> root = JsonLite.asObject(JsonLite.parse(fj));
      String id = root == null ? null : JsonLite.asString(root.get("id"));
      return "stationapi".equals(id) || "fabricloader".equals(id);
    }
    return false;
  }

  private static boolean isLoaderArchive(String lower, ZipReader.ZipContents contents) {
    if (lower.startsWith("modloader") || lower.startsWith("minecraftforge")
        || lower.startsWith("audiomod") || lower.startsWith("shockahpi")
        || lower.startsWith("playerapi") || lower.startsWith("guiapi")
        || lower.contains("overrideapi") || lower.startsWith("id resolver")
        || lower.startsWith("forgesapimp_") || lower.startsWith("fabric-loader")
        || lower.startsWith("sponge-mixin") || lower.startsWith("babric-loom")
        || lower.contains("toolbase.class-sapi")) {
      return true;
    }
    String manifest = contents.textEntries().get("META-INF/MANIFEST.MF");
    return manifest != null && manifest.contains("Premain-Class:");
  }

  private static boolean isRuntimeLibOnly(Set<String> classEntries) {
    for (String entry : classEntries) {
      if (!entry.startsWith("org/objectweb/asm/") && !entry.startsWith("org/apache/logging/")
          && !entry.startsWith("org/slf4j/") && !entry.startsWith("com/google/")
          && !entry.startsWith("org/apache/commons/") && !entry.startsWith("org/spongepowered/")
          && !entry.startsWith("net/fabricmc/") && !entry.startsWith("de/matthiasmann/twl/")
          && !entry.startsWith("org/simpleyaml/") && !entry.startsWith("com/sk89q/")
          && !entry.startsWith("META-INF/")) {
        return false;
      }
    }
    return true;
  }
}
