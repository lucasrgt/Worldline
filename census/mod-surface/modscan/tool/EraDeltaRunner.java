import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** CLI coordinator for {@code ModScan era-delta} (1.2.5 vs Beta 1.7.3 era-delta census). */
final class EraDeltaRunner {
  private EraDeltaRunner() {
  }

  static void run(String[] args, Path root) throws Exception {
    Path outDir = null;
    Path vanillaOut = null;
    Path mc125Client = null;
    Path mc125Server = null;
    Path b173Client = null;
    Path b173Server = null;
    Path mc125Mappings = null;
    Path b173Mappings = null;
    Path b173ExtraMappings = null;
    Path correspondenceOut = null;
    Path findingsOut = null;
    boolean skipLibs = false;
    List<Path> inputs = new ArrayList<>();

    for (int i = 1; i < args.length; i++) {
      String arg = args[i];
      if ("--out-dir".equals(arg) && i + 1 < args.length) {
        outDir = Path.of(args[++i]);
      } else if ("--vanilla-out".equals(arg) && i + 1 < args.length) {
        vanillaOut = Path.of(args[++i]);
      } else if ("--mc125-client".equals(arg) && i + 1 < args.length) {
        mc125Client = Path.of(args[++i]);
      } else if ("--mc125-server".equals(arg) && i + 1 < args.length) {
        mc125Server = Path.of(args[++i]);
      } else if ("--b173-client".equals(arg) && i + 1 < args.length) {
        b173Client = Path.of(args[++i]);
      } else if ("--b173-server".equals(arg) && i + 1 < args.length) {
        b173Server = Path.of(args[++i]);
      } else if ("--mc125-mappings".equals(arg) && i + 1 < args.length) {
        mc125Mappings = Path.of(args[++i]);
      } else if ("--b173-mappings".equals(arg) && i + 1 < args.length) {
        b173Mappings = Path.of(args[++i]);
      } else if ("--b173-extra-mappings".equals(arg) && i + 1 < args.length) {
        b173ExtraMappings = Path.of(args[++i]);
      } else if ("--correspondence-out".equals(arg) && i + 1 < args.length) {
        correspondenceOut = Path.of(args[++i]);
      } else if ("--findings-out".equals(arg) && i + 1 < args.length) {
        findingsOut = Path.of(args[++i]);
      } else if ("--skip-libs".equals(arg)) {
        skipLibs = true;
      } else if (arg.startsWith("--")) {
        throw new IllegalArgumentException("unknown era-delta option: " + arg);
      } else {
        inputs.add(Path.of(arg));
      }
    }
    if (outDir == null && vanillaOut == null) {
      throw new IllegalArgumentException(
          "era-delta requires --out-dir DIR and/or --vanilla-out FILE");
    }
    if (outDir != null && inputs.isEmpty()) {
      throw new IllegalArgumentException(
          "era-delta --out-dir requires at least one mod archive or directory");
    }

    mc125Client = resolveArtifact(root, mc125Client, "games/1.2.5/artifacts/minecraft-1.2.5-client.properties");
    mc125Server = resolveArtifact(root, mc125Server, "games/1.2.5/artifacts/minecraft-1.2.5-server.properties");
    b173Client = resolveArtifact(root, b173Client, "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties");
    b173Server = resolveArtifact(root, b173Server, "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties");
    mc125Mappings = resolvePath(root, mc125Mappings, "local/workspaces/1.2.5/conf/mappings.tiny");
    b173Mappings = resolvePath(root, b173Mappings, "local/workspaces/b1.7.3/conf/mappings.tiny");
    b173ExtraMappings = resolveOptionalDir(root, b173ExtraMappings, "local/mappings");

    requireFile(mc125Client, "official 1.2.5 client JAR");
    requireFile(mc125Server, "official 1.2.5 server JAR");
    requireFile(b173Client, "official b1.7.3 client JAR");
    requireFile(b173Server, "official b1.7.3 server JAR");
    requireFile(mc125Mappings, "1.2.5 RetroMCP mappings.tiny");
    requireFile(b173Mappings, "b1.7.3 RetroMCP mappings.tiny");

    TinyMappings map125 = TinyMappings.loadRetroMcp(mc125Mappings);
    TinyMappings mapB173 = TinyMappings.loadRetroMcp(b173Mappings);
    mapB173.attachB173AltMappings(b173ExtraMappings);

    EraJarIndex jar125 = EraJarIndex.load(mc125Client, mc125Server, map125);
    EraJarIndex jarB173 = EraJarIndex.load(b173Client, b173Server, mapB173);
    EraDeltaClassifier classifier = new EraDeltaClassifier(jar125, jarB173);

    if (vanillaOut != null || correspondenceOut != null || findingsOut != null) {
      EraCorrespondence correspondence = correspondence(root, mc125Client, mc125Server,
          b173Client, b173Server, map125, mapB173, classifier);
      System.out.print(correspondence.summary());
      if (correspondenceOut != null) TsvWriter.emit(correspondenceOut, correspondence.format());
      if (findingsOut != null) TsvWriter.emit(findingsOut, correspondence.findings());
      if (vanillaOut != null) {
        List<EraDeltaModels.VanillaClassDelta> delta = classifier.computeVanillaDeltaTable();
        TsvWriter.emit(vanillaOut,
            EraDeltaWriter.formatVanillaDelta(delta, correspondence.classChecks));
      }
    }
    if (outDir != null) {
      ScanModels.WalkResult walk = ArchiveWalker.walk(inputs, skipLibs);
      Map<String, List<EraDeltaModels.ModApiRef>> perMod = new TreeMap<>();
      for (ScanModels.ArchiveUnit unit : walk.archives()) {
        if (unit.classes().isEmpty()) continue;
        List<EraDeltaModels.ModApiRef> refs =
            EraDeltaAnalyzer.analyzeArchive(unit, jar125, classifier);
        perMod.put(unit.archiveId(), refs);
        String stem = stripArchiveExtension(unit.archiveId());
        TsvWriter.emit(outDir.resolve(stem + ".tsv"), EraDeltaWriter.formatModReport(refs));
      }
      List<EraDeltaModels.AggregateApiRef> agg = EraDeltaAnalyzer.aggregate(perMod);
      TsvWriter.emit(outDir.resolve("aggregate.tsv"), EraDeltaWriter.formatAggregateReport(agg));
    }
  }

  /** Calamus gen2 identity matching; the pinned Ornithe data comes from toolchains/mappings/AcquireMappings. */
  private static EraCorrespondence correspondence(Path root, Path mc125Client, Path mc125Server,
      Path b173Client, Path b173Server, TinyMappings map125, TinyMappings mapB173,
      EraDeltaClassifier classifier) throws java.io.IOException {
    Path dir = root.resolve("local/mappings");
    Path cal125 = dir.resolve("calamus-intermediary-gen2-1.2.5-v2.jar");
    Path calB173 = dir.resolve("calamus-intermediary-gen2-b1.7.3-v2.jar");
    Path fea125 = dir.resolve("feather-gen2-1.2.5-build.2-v2.jar");
    Path feaB173 = dir.resolve("feather-gen2-b1.7.3-build.2-v2.jar");
    for (Path jar : List.of(cal125, calB173, fea125, feaB173)) {
      requireFile(jar, "pinned Ornithe mapping (java toolchains/mappings/AcquireMappings.java "
          + "games/1.2.5/mappings/*.properties games/b1.7.3/mappings/*.properties)");
    }
    EraCalamusIndex idx125 = EraCalamusIndex.load(mc125Client, mc125Server, cal125, fea125,
        map125);
    EraCalamusIndex idxB173 = EraCalamusIndex.load(b173Client, b173Server, calB173, feaB173,
        mapB173);
    return new EraCorrespondence(idx125, idxB173, classifier).build();
  }

  private static String stripArchiveExtension(String archiveId) {
    String safe = archiveId.replace('!', '_').replace('/', '_').replace('\\', '_');
    if (safe.endsWith(".zip") || safe.endsWith(".jar")) {
      return safe.substring(0, safe.length() - 4);
    }
    return safe;
  }

  private static Path resolveArtifact(Path root, Path explicit, String propRelative) {
    return explicit != null ? explicit : ModScanMain.discoverArtifact(root, propRelative);
  }

  private static Path resolvePath(Path root, Path explicit, String fallbackRelative) {
    return explicit != null ? explicit : root.resolve(fallbackRelative);
  }

  private static Path resolveOptionalDir(Path root, Path explicit, String fallbackRelative) {
    Path candidate = explicit != null ? explicit : root.resolve(fallbackRelative);
    return Files.isDirectory(candidate) ? candidate : null;
  }

  private static void requireFile(Path path, String label) {
    if (path == null || !Files.isRegularFile(path)) {
      throw new IllegalStateException("missing " + label + ": " + path);
    }
  }
}
