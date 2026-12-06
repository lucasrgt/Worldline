import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * CLI runner for {@code ModScan mod-surface-1.2.5}: builds the privacy-clean 1.2.5 mod-surface
 * census TSV (counts only, zero mod names) and optional local-only per-mod reports.
 */
final class ModSurface125Runner {
  private ModSurface125Runner() {
  }

  static void run(String[] args, Path root) throws Exception {
    ModSurface125Test.run();
    Path outFile = null;
    Path localDir = null;
    Path clientJacocoXml = null;
    List<Path> clientInputs = new ArrayList<Path>();
    List<Path> serverInputs = new ArrayList<Path>();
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
      } else if ("--client-mods".equals(arg) && i + 1 < args.length) {
        clientInputs.add(Paths.get(args[++i]));
      } else if ("--server-mods".equals(arg) && i + 1 < args.length) {
        serverInputs.add(Paths.get(args[++i]));
      } else if ("--community-dir".equals(arg) && i + 1 < args.length) {
        communityDirs.add(Paths.get(args[++i]));
      } else if ("--launcherpacks-dir".equals(arg) && i + 1 < args.length) {
        packDirs.add(Paths.get(args[++i]));
      } else if ("--mcarchive-dir".equals(arg) && i + 1 < args.length) {
        mcarchiveDirs.add(Paths.get(args[++i]));
      } else if ("--corpus".equals(arg) && i + 1 < args.length) {
        corpora = ModSurfaceCommunity.parseCorpora(args[++i]);
      } else if ("--client-jacoco-xml".equals(arg) && i + 1 < args.length) {
        clientJacocoXml = Paths.get(args[++i]);
      } else {
        throw new IllegalArgumentException("unknown mod-surface-1.2.5 option: " + arg);
      }
    }
    if (outFile == null) {
      throw new IllegalArgumentException("mod-surface-1.2.5 requires --out FILE");
    }
    if (clientInputs.isEmpty() && serverInputs.isEmpty() && communityDirs.isEmpty()
        && packDirs.isEmpty() && mcarchiveDirs.isEmpty()) {
      throw new IllegalArgumentException("provide --client-mods, --server-mods, --community-dir,"
          + " --launcherpacks-dir or --mcarchive-dir");
    }
    if (corpora.contains(ModSurfaceCommunity.LAUNCHERPACKS) && packDirs.isEmpty()) {
      throw new IllegalArgumentException("--corpus launcherpacks needs --launcherpacks-dir");
    }
    if (corpora.contains(ModSurfaceCommunity.COMMUNITY) && communityDirs.isEmpty()) {
      throw new IllegalArgumentException("--corpus community needs --community-dir");
    }
    if (corpora.contains(ModSurfaceCommunity.MCARCHIVE) && mcarchiveDirs.isEmpty()) {
      throw new IllegalArgumentException("--corpus mcarchive needs --mcarchive-dir");
    }
    Path mc125Client = requireFile(ModScanMain.discoverArtifact(
        root, "games/1.2.5/artifacts/minecraft-1.2.5-client.properties"), "1.2.5 client JAR");
    Path mc125Server = requireFile(ModScanMain.discoverArtifact(
        root, "games/1.2.5/artifacts/minecraft-1.2.5-server.properties"), "1.2.5 server JAR");
    Path mc125Tiny = requireFile(root.resolve("local/workspaces/1.2.5/conf/mappings.tiny"),
        "1.2.5 mappings.tiny");
    Path calamusInter = requireFile(ModSurfaceB173Runner.discoverIntermediary(
        root, "calamus-intermediary-gen2-1.2.5", "calamus-intermediary-gen2-1.2.5-v2.jar"),
        "1.2.5 calamus intermediary JAR");
    Path serverCov = root.resolve("evidence/1.2.5/vanilla/server-simulation/coverage.tsv");
    Path protocolSuite = root.resolve("evidence/1.2.5/vanilla/protocol/suite.tsv");
    Path unreachableTsv = root.resolve("tools/harness/subsystems/unreachable.tsv");

    TinyMappings mappings = TinyMappings.loadRetroMcp(mc125Tiny);
    ModSurface125Index index = new ModSurface125Index(
        mc125Client, mc125Server, mappings, List.of(calamusInter));
    ModSurface125Scanner scanner = new ModSurface125Scanner(index);
    ModSurface125Evidence evidence = new ModSurface125Evidence(
        serverCov, protocolSuite, clientJacocoXml, unreachableTsv, mappings,
        index.clientJar, index.serverJar, index.serverNamedMembers, index.inter);

    Map<String, Set<String>> surfaceToMods = new TreeMap<String, Set<String>>();
    Map<String, Set<String>> surfaceToArchives = new TreeMap<String, Set<String>>();
    Corpus corpus = new Corpus();
    if (corpora.contains(ModSurfaceCommunity.LOCAL)) {
      scanSide(scanner, clientInputs, true, null, corpus, surfaceToMods, surfaceToArchives);
      scanSide(scanner, serverInputs, false, null, corpus, surfaceToMods, surfaceToArchives);
    }
    if (corpora.contains(ModSurfaceCommunity.COMMUNITY)) {
      for (Map.Entry<Path, String> e
          : ModSurfaceCommunity.newestPerProject(communityDirs).entrySet()) {
        scanSide(scanner, List.of(e.getKey()), true, e.getValue(), corpus,
            surfaceToMods, surfaceToArchives);
      }
    }
    if (corpora.contains(ModSurfaceCommunity.LAUNCHERPACKS)) {
      for (Map.Entry<Path, ModSurfacePackCorpus.Archive> e
          : ModSurfacePackCorpus.archives(packDirs).entrySet()) {
        scanSide(scanner, List.of(e.getKey()), !e.getValue().server(), e.getValue().label(),
            corpus, surfaceToMods, surfaceToArchives);
      }
    }
    if (corpora.contains(ModSurfaceCommunity.MCARCHIVE)) {
      for (Map.Entry<Path, ModSurfaceCommunity.McArchiveFile> e
          : ModSurfaceCommunity.mcarchiveFiles(mcarchiveDirs).entrySet()) {
        scanSide(scanner, List.of(e.getKey()), !e.getValue().server(), e.getValue().label(),
            corpus, surfaceToMods, surfaceToArchives);
      }
    }
    System.out.println("mod-surface-1.2.5: corpora=" + corpora + " mods=" + corpus.groups.size()
        + " intermediary-scanned=" + corpus.intermediary
        + " skipped-intermediary=0 skipped-game-builds=" + corpus.gameBuilds);

    TsvWriter.emit(outFile, formatPublicTsv(surfaceToMods, evidence));
    if (localDir != null) {
      TsvWriter.emit(localDir.resolve("per-mod-surfaces.tsv"),
          formatLocalPerModTsv(surfaceToMods, surfaceToArchives, evidence));
      TsvWriter.emit(localDir.resolve("class-summary.tsv"),
          formatLocalClassSummary(surfaceToMods, evidence));
    }
    printSummary(surfaceToMods, evidence);
  }

  /** Mod groups seen so far: SHA-256s, identity keys and skipped community archives. */
  private static final class Corpus {
    final Set<String> shas = new java.util.TreeSet<String>();
    final Map<String, String> groupOfKey = new TreeMap<String, String>();
    final Set<String> groups = new java.util.TreeSet<String>();
    int intermediary;
    int gameBuilds;
  }

  /**
   * Scans one side's archives. Local archives group by canonical file name; a community project
   * or MCArchive mod ({@code project} set) counts as the local group or earlier project with its
   * identity key.
   * Archives carrying {@code fabric.mod.json} route through Calamus gen2 1.2.5 + Mixin
   * resolution; whole game builds are skipped and counted.
   */
  private static void scanSide(
      ModSurface125Scanner scanner,
      List<Path> inputs,
      boolean clientSide,
      String project,
      Corpus corpus,
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToArchives) throws Exception {
    if (inputs.isEmpty()) {
      return;
    }
    ScanModels.WalkResult walk = ArchiveWalker.walk(inputs, true);
    for (ScanModels.ArchiveUnit unit : walk.archives()) {
      if (unit.classes().isEmpty()) {
        continue;
      }
      if (project != null && ModSurfaceCommunity.isGameBuild(unit.classes().keySet())) {
        corpus.gameBuilds++;
        continue;
      }
      if (!corpus.shas.add(unit.sha256()) && project != null) {
        continue;
      }
      boolean isInter = unit.textEntries().containsKey("fabric.mod.json");
      String key = ModSurfaceCommunity.identityKey(unit.classes(), unit.textEntries());
      String group = project == null ? ModSurface125Index.canonicalModGroup(unit.archiveId())
          : key != null && corpus.groupOfKey.containsKey(key) ? corpus.groupOfKey.get(key) : project;
      if (key != null && !corpus.groupOfKey.containsKey(key)) {
        corpus.groupOfKey.put(key, group);
      }
      corpus.groups.add(group);
      if (isInter) {
        corpus.intermediary++;
        scanner.scanIntermediaryArchive(unit, group, surfaceToMods, surfaceToArchives);
      } else {
        scanner.scanArchive(unit, clientSide, group, surfaceToMods, surfaceToArchives);
      }
    }
  }

  private static String formatPublicTsv(
      Map<String, Set<String>> surfaceToMods, ModSurface125Evidence evidence) {
    StringBuilder sb = new StringBuilder();
    sb.append("surface\tkind\tcalling_mods\tevidence_status\n");
    for (Map.Entry<String, Set<String>> entry : surfaceToMods.entrySet()) {
      String[] parts = entry.getKey().split("\t", -1);
      String surface = parts[0];
      String kind = parts[1];
      String status = evidence.classify(surface, kind);
      sb.append(surface).append('\t')
          .append(kind).append('\t')
          .append(entry.getValue().size()).append('\t')
          .append(status).append('\n');
    }
    return sb.toString();
  }

  private static String formatLocalPerModTsv(
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToArchives,
      ModSurface125Evidence evidence) {
    StringBuilder sb = new StringBuilder();
    sb.append("surface\tkind\tcalling_mods\tevidence_status\tmod_groups\tarchives\n");
    for (Map.Entry<String, Set<String>> entry : surfaceToMods.entrySet()) {
      String[] parts = entry.getKey().split("\t", -1);
      String surface = parts[0];
      String kind = parts[1];
      String status = evidence.classify(surface, kind);
      sb.append(surface).append('\t')
          .append(kind).append('\t')
          .append(entry.getValue().size()).append('\t')
          .append(status).append('\t')
          .append(join(entry.getValue())).append('\t')
          .append(join(surfaceToArchives.get(entry.getKey()))).append('\n');
    }
    return sb.toString();
  }

  private static String formatLocalClassSummary(
      Map<String, Set<String>> surfaceToMods, ModSurface125Evidence evidence) {
    Map<String, int[]> counts = new TreeMap<String, int[]>();
    Map<String, Integer> modsByClass = new TreeMap<String, Integer>();
    for (Map.Entry<String, Set<String>> entry : surfaceToMods.entrySet()) {
      String[] parts = entry.getKey().split("\t", -1);
      String surface = parts[0];
      String kind = parts[1];
      int hash = surface.indexOf('#');
      String cls = hash >= 0 ? surface.substring(0, hash) : surface;
      if ("class".equals(kind)) {
        modsByClass.put(cls, Integer.valueOf(entry.getValue().size()));
        continue;
      }
      int[] c = counts.get(cls);
      if (c == null) {
        c = new int[5];
        counts.put(cls, c);
      }
      c[0]++;
      String status = evidence.classify(surface, kind);
      if (status.startsWith("covered-")) {
        c[1]++;
      } else if ("uncovered-client".equals(status)) {
        c[2]++;
      } else if ("uncovered-render-hook".equals(status)) {
        c[3]++;
      } else {
        c[4]++;
      }
    }
    StringBuilder sb = new StringBuilder();
    sb.append("class\tcalling_mods\tclass_status\tmembers_total\tcovered\tuncovered_client"
        + "\tuncovered_render\tuncovered_other\n");
    for (Map.Entry<String, Integer> entry : modsByClass.entrySet()) {
      String cls = entry.getKey();
      int[] c = counts.get(cls);
      if (c == null) {
        c = new int[5];
      }
      sb.append(cls).append('\t').append(entry.getValue()).append('\t')
          .append(evidence.classify(cls, "class")).append('\t')
          .append(c[0]).append('\t').append(c[1]).append('\t').append(c[2]).append('\t')
          .append(c[3]).append('\t').append(c[4]).append('\n');
    }
    return sb.toString();
  }

  private static void printSummary(
      Map<String, Set<String>> surfaceToMods, ModSurface125Evidence evidence) {
    Map<String, Integer> byKind = new TreeMap<String, Integer>();
    Map<String, Integer> byStatus = new TreeMap<String, Integer>();
    for (Map.Entry<String, Set<String>> entry : surfaceToMods.entrySet()) {
      String[] parts = entry.getKey().split("\t", -1);
      String kind = parts[1];
      String status = evidence.classify(parts[0], kind);
      increment(byKind, kind);
      increment(byStatus, status);
    }
    System.out.println("mod-surface-1.2.5: total=" + surfaceToMods.size()
        + " byKind=" + byKind + " byStatus=" + byStatus);
  }

  private static void increment(Map<String, Integer> map, String key) {
    Integer prev = map.get(key);
    map.put(key, Integer.valueOf(prev == null ? 1 : prev.intValue() + 1));
  }

  private static String join(Set<String> items) {
    if (items == null || items.isEmpty()) {
      return "-";
    }
    StringBuilder sb = new StringBuilder();
    for (String item : items) {
      if (sb.length() > 0) {
        sb.append(';');
      }
      sb.append(item);
    }
    return sb.toString();
  }

  private static Path requireFile(Path path, String label) {
    if (path == null || !Files.isRegularFile(path)) {
      throw new IllegalStateException("missing " + label + ": " + path);
    }
    return path;
  }
}
