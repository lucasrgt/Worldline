import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/** Name-independent game-side driver executed inside each census twin JVM. */
public final class CensusDriver {
  private CensusDriver() {
  }

  public static void run(CensusGame game, String[] args) throws Exception {
    CensusConfig.require(args.length == 3,
        "usage: CensusDriver WORK_DIR OUTPUT_DIR OFFICIAL_JAR_SHA256");
    File workDir = Paths.get(args[0]).toFile();
    Path outputRoot = Paths.get(args[1]);
    String jarSha256 = args[2];
    CensusReflect.seedMathRandom(CensusConfig.MATH_SEED);
    CensusRandom.configure(game);
    game.createWorld(CensusConfig.WORLD_SEED, workDir);
    List<CensusTsv.TableSummary> entitySummaries = CensusEntityProbe.run(game, outputRoot);
    CensusTsv.writeManifest(outputRoot, "entities/manifest.tsv",
        "census-b1.7.3-entities-manifest", jarSha256, entitySummaries);
    List<CensusTsv.TableSummary> itemSummaries = CensusItemProbe.run(game, outputRoot);
    CensusTsv.writeManifest(outputRoot, "items/manifest.tsv",
        "census-b1.7.3-items-manifest", jarSha256, itemSummaries);
  }
}
