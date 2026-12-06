import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * CLI coordinator for {@code scan}, {@code inventory}, {@code conflicts}, {@code all},
 * {@code era-delta}, {@code mod-surface-1.2.5}, {@code mod-surface-b1.7.3},
 * {@code mod-surface-gaps}, {@code community-fetch}, {@code launcherpacks-fetch},
 * {@code mcarchive-fetch}, {@code pack-facts}, and {@code backport-surface}.
 */
public final class ModScanMain {
  private ModScanMain() {
  }

  public static void main(String[] arguments) {
    try {
      execute(arguments);
    } catch (Exception error) {
      System.err.println("modscan error: " + error.getMessage());
      System.exit(1);
    }
  }

  private static void execute(String[] args) throws Exception {
    boolean singleArg = "self-test".equals(args[0]) || "backport-surface".equals(args[0]);
    if (args.length == 0 || (!singleArg && args.length < 2)) {
      throw new IllegalArgumentException(
          "usage: <scan|inventory|conflicts|all|era-delta|mod-surface-1.2.5|mod-surface-b1.7.3"
              + "|mod-surface-gaps|community-fetch|launcherpacks-fetch|mcarchive-fetch|pack-facts"
              + "|backport-surface|self-test>"
              + " [options] <path...>");
    }
    String command = args[0];
    Path root = Paths.get("").toAbsolutePath().normalize();
    if ("self-test".equals(command)) {
      ModSurface125Test.run();
      return;
    }
    if ("era-delta".equals(command)) {
      EraDeltaRunner.run(args, root);
      return;
    }
    if ("mod-surface-1.2.5".equals(command)) {
      ModSurface125Runner.run(args, root);
      return;
    }
    if ("pack-facts".equals(command)) {
      PackFacts.run(args, root);
      return;
    }
    if ("mod-surface-b1.7.3".equals(command)) {
      ModSurfaceB173Runner.run(args, root);
      return;
    }
    if ("community-fetch".equals(command)) {
      ModSurfaceFetch.run(args);
      return;
    }
    if ("launcherpacks-fetch".equals(command)) {
      ModSurfacePackFetch.run(args, root);
      return;
    }
    if ("mcarchive-fetch".equals(command)) {
      ModSurfaceMcArchiveFetch.run(args);
      return;
    }
    if ("mod-surface-gaps".equals(command)) {
      ModSurfaceGaps.run(args);
      return;
    }
    if ("backport-surface".equals(command)) {
      BackportSurfaceRunner.run(args, root);
      return;
    }
    Path outFile = null;
    Path outDir = null;
    String prefix = "";
    Path vanillaClient = null;
    Path vanillaServer = null;
    boolean skipLibs = false;
    List<Path> inputs = new ArrayList<Path>();

    for (int i = 1; i < args.length; i++) {
      String arg = args[i];
      if ("--out".equals(arg) && i + 1 < args.length) {
        outFile = Paths.get(args[++i]);
      } else if ("--out-dir".equals(arg) && i + 1 < args.length) {
        outDir = Paths.get(args[++i]);
      } else if ("--prefix".equals(arg) && i + 1 < args.length) {
        prefix = args[++i];
      } else if ("--vanilla-client".equals(arg) && i + 1 < args.length) {
        vanillaClient = Paths.get(args[++i]);
      } else if ("--vanilla-server".equals(arg) && i + 1 < args.length) {
        vanillaServer = Paths.get(args[++i]);
      } else if ("--skip-libs".equals(arg)) {
        skipLibs = true;
      } else if (arg.startsWith("--")) {
        throw new IllegalArgumentException("unknown option: " + arg);
      } else {
        inputs.add(Paths.get(arg));
      }
    }
    if (inputs.isEmpty()) {
      throw new IllegalArgumentException("at least one archive or directory path is required");
    }

    if (vanillaClient == null) {
      vanillaClient = discoverArtifact(root, "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties");
    }
    if (vanillaServer == null) {
      vanillaServer = discoverArtifact(root, "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties");
    }

    ScanModels.WalkResult walk = ArchiveWalker.walk(inputs, skipLibs);
    if ("scan".equals(command)) {
      List<ScanModels.Finding> findings = NondeterminismScanner.scanAll(walk.archives());
      TsvWriter.emit(outFile, TsvWriter.formatScanReport(findings));
    } else if ("inventory".equals(command)) {
      VanillaBaseline baseline = VanillaBaseline.load(vanillaClient, vanillaServer);
      List<ScanModels.InventoryRecord> inv = InventoryAnalyzer.analyze(walk, baseline);
      TsvWriter.emit(outFile, TsvWriter.formatInventoryReport(inv));
    } else if ("conflicts".equals(command)) {
      VanillaBaseline baseline = VanillaBaseline.load(vanillaClient, vanillaServer);
      List<ScanModels.InventoryRecord> inv = InventoryAnalyzer.analyze(walk, baseline);
      List<ScanModels.ConflictRecord> conflicts = ConflictAnalyzer.analyze(inv);
      TsvWriter.emit(outFile, TsvWriter.formatConflictsReport(conflicts));
    } else if ("all".equals(command)) {
      if (outDir == null) {
        throw new IllegalArgumentException("'all' requires --out-dir DIR");
      }
      String pfx = prefix.isEmpty() ? "" : (prefix.endsWith("-") ? prefix : prefix + "-");
      VanillaBaseline baseline = VanillaBaseline.load(vanillaClient, vanillaServer);
      List<ScanModels.Finding> findings = NondeterminismScanner.scanAll(walk.archives());
      List<ScanModels.InventoryRecord> inv = InventoryAnalyzer.analyze(walk, baseline);
      List<ScanModels.ConflictRecord> conflicts = ConflictAnalyzer.analyze(inv);
      TsvWriter.emit(outDir.resolve(pfx + "scan.tsv"), TsvWriter.formatScanReport(findings));
      TsvWriter.emit(outDir.resolve(pfx + "inventory.tsv"),
          TsvWriter.formatInventoryReport(inv));
      TsvWriter.emit(outDir.resolve(pfx + "conflicts.tsv"),
          TsvWriter.formatConflictsReport(conflicts));
    } else {
      throw new IllegalArgumentException("unknown command: " + command);
    }
  }

  static Path discoverArtifact(Path root, String propRelative) {
    Path propFile = root.resolve(propRelative);
    if (!Files.isRegularFile(propFile)) {
      return null;
    }
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(propFile)) {
      props.load(in);
    } catch (IOException ignored) {
      return null;
    }
    String localPath = props.getProperty("local.path");
    if (localPath == null || localPath.trim().isEmpty()) {
      return null;
    }
    Path candidate = root.resolve(localPath);
    return Files.isRegularFile(candidate) ? candidate : null;
  }
}
