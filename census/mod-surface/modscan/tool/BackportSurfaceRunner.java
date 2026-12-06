import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * CLI runner for {@code ModScan backport-surface}, classifying every 1.2.5 vanilla member called
 * by 1.2.5 mods against Beta 1.7.3 correspondence and semantic shifts.
 */
final class BackportSurfaceRunner {
  private BackportSurfaceRunner() {
  }

  static void run(String[] args, Path root) throws Exception {
    Path outFile = null;
    Path localReportDir = null;
    Path correspondencePath = root.resolve("local/era-delta/correspondence-1.2.5-b1.7.3.txt");
    Path localLedger = root.resolve("tools/harness/subsystems/mod-surface-1.2.5.tsv");
    Path commLedger = root.resolve("tools/harness/subsystems/mod-surface-1.2.5-community.tsv");
    Path unionLedger = root.resolve("tools/harness/subsystems/mod-surface-1.2.5-union.tsv");
    Path localPerMod = root.resolve(
        "local/reports-baseline/mod-surface-community/1.2.5-local/per-mod-surfaces.tsv");
    Path commPerMod = root.resolve(
        "local/reports-baseline/mod-surface-community/1.2.5-community/per-mod-surfaces.tsv");
    Path unionPerMod = root.resolve(
        "local/reports-baseline/mod-surface-community/1.2.5-union/per-mod-surfaces.tsv");

    for (int i = 1; i < args.length; i++) {
      String opt = args[i];
      if ("--out".equals(opt)) outFile = Path.of(requireArg(args, ++i, opt));
      else if ("--local-report-dir".equals(opt)) {
        localReportDir = Path.of(requireArg(args, ++i, opt));
      } else if ("--correspondence".equals(opt)) {
        correspondencePath = Path.of(requireArg(args, ++i, opt));
      } else if ("--local-ledger".equals(opt)) {
        localLedger = Path.of(requireArg(args, ++i, opt));
      } else if ("--community-ledger".equals(opt)) {
        commLedger = Path.of(requireArg(args, ++i, opt));
      } else if ("--union-ledger".equals(opt)) {
        unionLedger = Path.of(requireArg(args, ++i, opt));
      } else if ("--local-per-mod".equals(opt)) {
        localPerMod = Path.of(requireArg(args, ++i, opt));
      } else if ("--community-per-mod".equals(opt)) {
        commPerMod = Path.of(requireArg(args, ++i, opt));
      } else if ("--union-per-mod".equals(opt)) {
        unionPerMod = Path.of(requireArg(args, ++i, opt));
      } else {
        throw new IllegalArgumentException("Unknown option for backport-surface: " + opt);
      }
    }

    Path mc125Client = requireArtifact(root, "games/1.2.5/artifacts/minecraft-1.2.5-client.properties");
    Path mc125Server = requireArtifact(root, "games/1.2.5/artifacts/minecraft-1.2.5-server.properties");
    Path b173Client = requireArtifact(root, "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties");
    Path b173Server = requireArtifact(root, "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties");

    TinyMappings map125 = TinyMappings.loadRetroMcp(
        root.resolve("local/workspaces/1.2.5/conf/mappings.tiny"));
    TinyMappings mapB173 = TinyMappings.loadRetroMcp(
        root.resolve("local/workspaces/b1.7.3/conf/mappings.tiny"));
    mapB173.attachB173AltMappings(root.resolve("local/mappings"));

    EraJarIndex jar125 = EraJarIndex.load(mc125Client, mc125Server, map125);
    EraJarIndex jarB173 = EraJarIndex.load(b173Client, b173Server, mapB173);
    BackportSurfaceClassifier classifier =
        new BackportSurfaceClassifier(jar125, jarB173, correspondencePath);

    List<BackportSurfaceModels.MemberCallInput> inputs = loadInputs(
        localLedger, commLedger, unionLedger, localPerMod, commPerMod, unionPerMod);
    List<BackportSurfaceModels.ClassifiedMember> classified = new ArrayList<>(inputs.size());
    for (BackportSurfaceModels.MemberCallInput input : inputs) {
      classified.add(classifier.classify(input));
    }

    TsvWriter.emit(outFile, BackportSurfaceWriter.formatPublicTsv(classified));
    if (localReportDir != null) {
      BackportSurfaceWriter.writeLocalReports(localReportDir, classified);
    }
    printSummary(classified);
  }

  private static List<BackportSurfaceModels.MemberCallInput> loadInputs(
      Path localLedger,
      Path commLedger,
      Path unionLedger,
      Path localPerMod,
      Path commPerMod,
      Path unionPerMod) throws IOException {
    Map<String, MemberAccum> map = new TreeMap<>();
    Path unionSource = Files.isRegularFile(unionPerMod) ? unionPerMod : unionLedger;
    readCorpusFile(unionSource, "union", map, true);

    Path commSource = Files.isRegularFile(commPerMod) ? commPerMod : commLedger;
    if (Files.isRegularFile(commSource)) {
      readCorpusFile(commSource, "community", map, false);
    }
    Path localSource = Files.isRegularFile(localPerMod) ? localPerMod : localLedger;
    if (Files.isRegularFile(localSource)) {
      readCorpusFile(localSource, "local", map, false);
    }

    List<BackportSurfaceModels.MemberCallInput> result = new ArrayList<>(map.size());
    for (MemberAccum acc : map.values()) {
      result.add(acc.toInput());
    }
    return result;
  }

  private static void readCorpusFile(
      Path path, String corpus, Map<String, MemberAccum> map, boolean createMissing)
      throws IOException {
    List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
    for (String line : lines) {
      if (line.isEmpty() || line.startsWith("surface\t")) {
        continue;
      }
      String[] parts = line.split("\t", -1);
      if (parts.length < 4) {
        throw new IllegalArgumentException("Malformed mod-surface row in " + path + ": " + line);
      }
      String surface = parts[0];
      String kind = parts[1];
      if ("class".equals(kind) || EraJarIndex.isBundledLibrary(surface)) {
        continue;
      }
      int calls = Integer.parseInt(parts[2]);
      String evidence = parts[3];
      MemberAccum acc = createMissing
          ? map.computeIfAbsent(surface, k -> new MemberAccum(surface))
          : map.get(surface);
      if (acc == null) {
        throw new IllegalStateException(
            "Member in " + corpus + " ledger missing from union: " + surface);
      }
      acc.add(corpus, kind, evidence, calls, parts);
    }
  }

  private static void printSummary(List<BackportSurfaceModels.ClassifiedMember> rows) {
    Map<String, Integer> byClass = new LinkedHashMap<>();
    for (BackportSurfaceModels.ClassifiedMember r : rows) {
      byClass.merge(r.classification(), 1, Integer::sum);
    }
    System.err.println("backport-surface: " + rows.size() + " vanilla members " + byClass);
  }

  private static Path requireArtifact(Path root, String propRelative) {
    Path found = ModScanMain.discoverArtifact(root, propRelative);
    if (found == null || !Files.isRegularFile(found)) {
      throw new IllegalStateException("Required official artifact not found via " + propRelative);
    }
    return found;
  }

  private static String requireArg(String[] args, int index, String opt) {
    if (index >= args.length) {
      throw new IllegalArgumentException("Missing value for " + opt);
    }
    return args[index];
  }

  private static final class MemberAccum {
    private final String surface;
    private final Set<String> kinds = new TreeSet<>();
    private final Set<String> localGroups = new TreeSet<>();
    private final Set<String> commGroups = new TreeSet<>();
    private final Set<String> unionGroups = new TreeSet<>();
    private final Set<String> archives = new TreeSet<>();
    private String evidence;
    private int localMax;
    private int commMax;
    private int unionMax;

    MemberAccum(String surface) {
      this.surface = surface;
    }

    void add(String corpus, String kind, String status, int count, String[] cols) {
      if ("union".equals(corpus)) {
        if (evidence == null) {
          evidence = status;
        } else if (!evidence.equals(status)) {
          throw new IllegalStateException(
              "Conflicting evidence_status for " + surface + ": " + evidence + " vs " + status);
        }
        kinds.add(kind);
        unionMax = Math.max(unionMax, count);
        if (cols.length >= 6) {
          splitSemi(cols[4], unionGroups);
          splitSemi(cols[5], archives);
        }
      } else if ("community".equals(corpus)) {
        commMax = Math.max(commMax, count);
        if (cols.length >= 5) {
          splitSemi(cols[4], commGroups);
        }
      } else if ("local".equals(corpus)) {
        localMax = Math.max(localMax, count);
        if (cols.length >= 5) {
          splitSemi(cols[4], localGroups);
        }
      }
    }

    BackportSurfaceModels.MemberCallInput toInput() {
      int local = localGroups.isEmpty() ? localMax : localGroups.size();
      int comm = commGroups.isEmpty() ? commMax : commGroups.size();
      int union = unionGroups.isEmpty() ? unionMax : unionGroups.size();
      return new BackportSurfaceModels.MemberCallInput(
          surface, kinds, evidence, local, comm, union,
          localGroups, commGroups, unionGroups, archives);
    }

    private static void splitSemi(String cell, Set<String> dest) {
      if (cell == null || cell.isEmpty() || "-".equals(cell)) {
        return;
      }
      for (String part : cell.split(";")) {
        if (!part.isEmpty()) {
          dest.add(part);
        }
      }
    }
  }
}
