import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * CLI runner for {@code ModScan mod-surface-b1.7.3}: builds the privacy-clean Beta 1.7.3
 * mod-surface census TSV (counts only, zero mod names) and local-only per-mod reports.
 */
final class ModSurfaceB173Runner {
  private ModSurfaceB173Runner() {
  }

  static void run(String[] args, Path root) throws Exception {
    ModSurfaceB173ProbesTest.run(root);
    Path outFile = null;
    Path localDir = null;
    List<Path> renderJacocoXmls = new ArrayList<Path>();
    List<Path> clientJacocoXmls = new ArrayList<Path>();
    boolean autoJacoco = true;
    List<Path> modpackDirs = new ArrayList<Path>();
    List<Path> stationApiDirs = new ArrayList<Path>();
    List<Path> localModDirs = new ArrayList<Path>();
    List<Path> extraClient = new ArrayList<Path>();
    List<Path> extraServer = new ArrayList<Path>();
    List<Path> communityDirs = new ArrayList<Path>();
    List<Path> packDirs = new ArrayList<Path>();
    List<Path> mcarchiveDirs = new ArrayList<Path>();
    Set<String> corpora = ModSurfaceCommunity.parseCorpora(ModSurfaceCommunity.LOCAL);
    for (int i = 1; i < args.length; i++) {
      String arg = args[i];
      if ("--out".equals(arg) && i + 1 < args.length) {
        outFile = Paths.get(args[++i]);
      } else if ("--local-dir".equals(arg) && i + 1 < args.length) {
        localDir = Paths.get(args[++i]);
      } else if ("--render-jacoco-xml".equals(arg) && i + 1 < args.length) {
        renderJacocoXmls.add(Paths.get(args[++i]));
      } else if ("--client-jacoco-xml".equals(arg) && i + 1 < args.length) {
        clientJacocoXmls.add(Paths.get(args[++i]));
      } else if ("--no-auto-jacoco".equals(arg)) {
        autoJacoco = false;
      } else if ("--modpack-dir".equals(arg) && i + 1 < args.length) {
        modpackDirs.add(Paths.get(args[++i]));
      } else if ("--stationapi-dir".equals(arg) && i + 1 < args.length) {
        stationApiDirs.add(Paths.get(args[++i]));
      } else if ("--local-mods-dir".equals(arg) && i + 1 < args.length) {
        localModDirs.add(Paths.get(args[++i]));
      } else if ("--client-mods".equals(arg) && i + 1 < args.length) {
        extraClient.add(Paths.get(args[++i]));
      } else if ("--server-mods".equals(arg) && i + 1 < args.length) {
        extraServer.add(Paths.get(args[++i]));
      } else if ("--community-dir".equals(arg) && i + 1 < args.length) {
        communityDirs.add(Paths.get(args[++i]));
      } else if ("--launcherpacks-dir".equals(arg) && i + 1 < args.length) {
        packDirs.add(Paths.get(args[++i]));
      } else if ("--mcarchive-dir".equals(arg) && i + 1 < args.length) {
        mcarchiveDirs.add(Paths.get(args[++i]));
      } else if ("--corpus".equals(arg) && i + 1 < args.length) {
        corpora = ModSurfaceCommunity.parseCorpora(args[++i]);
      } else {
        throw new IllegalArgumentException("unknown mod-surface-b1.7.3 option: " + arg);
      }
    }
    if (outFile == null) {
      throw new IllegalArgumentException("mod-surface-b1.7.3 requires --out FILE");
    }
    if (modpackDirs.isEmpty() && stationApiDirs.isEmpty() && localModDirs.isEmpty()
        && extraClient.isEmpty() && extraServer.isEmpty() && communityDirs.isEmpty()
        && packDirs.isEmpty() && mcarchiveDirs.isEmpty()) {
      throw new IllegalArgumentException("provide at least one mod input directory");
    }
    if (corpora.contains(ModSurfaceCommunity.COMMUNITY) && communityDirs.isEmpty()) {
      throw new IllegalArgumentException("--corpus community needs --community-dir");
    }
    if (corpora.contains(ModSurfaceCommunity.LAUNCHERPACKS) && packDirs.isEmpty()) {
      throw new IllegalArgumentException("--corpus launcherpacks needs --launcherpacks-dir");
    }
    if (corpora.contains(ModSurfaceCommunity.MCARCHIVE) && mcarchiveDirs.isEmpty()) {
      throw new IllegalArgumentException("--corpus mcarchive needs --mcarchive-dir");
    }
    if (autoJacoco) {
      Path defaultDir = root.resolve("local/reports/mod-surface-b1.7.3");
      if (renderJacocoXmls.isEmpty()) {
        Path candidate = defaultDir.resolve("render-jacoco.xml");
        if (Files.isRegularFile(candidate)) {
          renderJacocoXmls.add(candidate);
        }
      }
      if (clientJacocoXmls.isEmpty()) {
        Path candidate = defaultDir.resolve("client-jacoco.xml");
        if (Files.isRegularFile(candidate)) {
          clientJacocoXmls.add(candidate);
        }
      }
    }

    Path clientJar = requireFile(ModScanMain.discoverArtifact(
        root, "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties"), "b1.7.3 client JAR");
    Path serverJar = requireFile(ModScanMain.discoverArtifact(
        root, "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties"), "b1.7.3 server JAR");
    Path retroTiny = requireFile(
        root.resolve("local/workspaces/b1.7.3/conf/mappings.tiny"), "b1.7.3 mappings.tiny");
    Path babricInter = requireFile(discoverIntermediary(root, "babric-intermediary-b1.7.3",
        "intermediary-upstream-b1.7.3-v2.jar"), "babric intermediary JAR");
    Path calamusInter = requireFile(discoverIntermediary(root, "calamus-intermediary-gen2-b1.7.3",
        "calamus-intermediary-gen2-b1.7.3-v2.jar"), "calamus intermediary JAR");

    ModSurfaceB173Corpus.LoadedCorpus corpus = ModSurfaceB173Corpus.load(
        root, modpackDirs, stationApiDirs, localModDirs, extraClient, extraServer,
        communityDirs, packDirs, mcarchiveDirs, corpora);
    ModSurfaceB173Index index = new ModSurfaceB173Index(
        clientJar, serverJar, retroTiny, List.of(babricInter, calamusInter));
    index.addHierarchyBridge(corpus);
    ModSurfaceB173Scanner scanner = new ModSurfaceB173Scanner(index);
    ModSurfaceB173Evidence evidence = new ModSurfaceB173Evidence(
        root, index, renderJacocoXmls, clientJacocoXmls);

    Map<String, Set<String>> surfaceToMods = new TreeMap<String, Set<String>>();
    Map<String, Set<String>> surfaceToDisplay = new TreeMap<String, Set<String>>();
    List<ModSurfaceB173Telemetry> telemetry = new ArrayList<ModSurfaceB173Telemetry>();
    for (ModSurfaceB173Corpus.ArchiveEntry mod : corpus.mods) {
      telemetry.add(scanner.scanArchive(mod, surfaceToMods, surfaceToDisplay));
    }

    writeUtf8(outFile, ModSurfaceB173Reports.formatPublicTsv(surfaceToMods, evidence));
    if (localDir != null) {
      writeUtf8(localDir.resolve("per-mod-surfaces.tsv"),
          ModSurfaceB173Reports.formatPerModTsv(surfaceToMods, surfaceToDisplay, evidence));
      writeUtf8(localDir.resolve("class-summary.tsv"),
          ModSurfaceB173Reports.formatClassSummary(surfaceToMods, evidence));
      writeUtf8(localDir.resolve("mod-side-classification.tsv"),
          ModSurfaceB173Reports.formatModSideClassification(telemetry, evidence));
      writeUtf8(localDir.resolve("top-uncovered.tsv"),
          ModSurfaceB173Reports.formatTopUncovered(surfaceToMods, surfaceToDisplay, evidence));
      writeUtf8(localDir.resolve("excluded-archives.tsv"),
          ModSurfaceB173Reports.formatExcluded(corpus.excluded));
    }
    printSummary(corpus, telemetry, surfaceToMods, evidence);
  }

  private static void printSummary(
      ModSurfaceB173Corpus.LoadedCorpus corpus,
      List<ModSurfaceB173Telemetry> telemetry,
      Map<String, Set<String>> surfaceToMods,
      ModSurfaceB173Evidence evidence) {
    Map<String, Integer> byKind = new TreeMap<String, Integer>();
    Map<String, Integer> byStatus = new TreeMap<String, Integer>();
    Map<String, Integer> bySide = new TreeMap<String, Integer>();
    Map<String, Integer> byCat = new TreeMap<String, Integer>();
    for (Map.Entry<String, Set<String>> e : surfaceToMods.entrySet()) {
      String[] p = e.getKey().split("\t", -1);
      inc(byKind, p[1]);
      inc(byStatus, evidence.classify(p[0], p[1]));
    }
    for (ModSurfaceB173Telemetry t : telemetry) {
      inc(bySide, t.sideClass());
      inc(byCat, t.entry.category);
    }
    Set<String> counted = new java.util.TreeSet<String>();
    for (ModSurfaceB173Corpus.ArchiveEntry mod : corpus.mods) {
      counted.add(mod.modId);
    }
    System.out.println("mod-surface-b1.7.3: archives=" + corpus.mods.size()
        + " mods=" + counted.size()
        + " excluded=" + corpus.excluded.size() + " surfaces=" + surfaceToMods.size());
    System.out.println("  jacoco: render(classes=" + evidence.renderJacoco.xmlClassesExecuted
        + " methods=" + evidence.renderJacoco.xmlMethodsExecuted
        + ") client(classes=" + evidence.clientJacoco.xmlClassesExecuted
        + " methods=" + evidence.clientJacoco.xmlMethodsExecuted + ")");
    System.out.println("  byCategory=" + byCat + " bySide=" + bySide);
    System.out.println("  byKind=" + byKind);
    System.out.println("  byStatus=" + byStatus);
  }

  static Path discoverIntermediary(Path root, String id, String jarName)
      throws IOException {
    Path prop = root.resolve("loaders/artifacts/" + id + ".properties");
    if (!Files.isRegularFile(prop)) {
      return null;
    }
    for (String line : Files.readAllLines(prop, StandardCharsets.UTF_8)) {
      if (line.startsWith("expected.sha256=")) {
        String sha = line.substring("expected.sha256=".length()).trim();
        Path jar = root.resolve("local/mods").resolve(sha)
            .resolve(jarName);
        if (Files.isRegularFile(jar)) {
          return jar;
        }
      }
    }
    return null;
  }

  private static void writeUtf8(Path outPath, String text) throws IOException {
    Path parent = outPath.toAbsolutePath().normalize().getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }
    Files.write(outPath, text.getBytes(StandardCharsets.UTF_8));
  }

  private static void inc(Map<String, Integer> map, String key) {
    Integer prev = map.get(key);
    map.put(key, Integer.valueOf(prev == null ? 1 : prev.intValue() + 1));
  }

  private static Path requireFile(Path path, String label) {
    if (path == null || !Files.isRegularFile(path)) {
      throw new IllegalStateException("missing " + label + ": " + path);
    }
    return path;
  }
}
