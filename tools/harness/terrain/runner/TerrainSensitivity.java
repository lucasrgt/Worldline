import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Runs the two diagnostic mapped processes with the published seed, dimension and observation window. */
final class TerrainSensitivity {
  static void run(Path root, TerrainGameVersion game, TerrainTwinExec exec, String selector) throws Exception {
    String slug = SensitivityRun.caseName(selector);
    if (game.is125() || !(slug.endsWith("-o") || slug.endsWith("-n")))
      throw new IllegalArgumentException("expected a frozen Beta terrain case with dimension -o or -n");
    int dim = slug.endsWith("-n") ? -1 : 0;
    String key = slug.substring(0, slug.length() - 2);
    Path evidence = game.evidenceDir(root);
    boolean real = key.startsWith("real-start-") || key.startsWith("nether-real-start-");
    if (real && (dim == -1) != key.startsWith("nether-real-start-"))
      throw new IllegalArgumentException("real-start dimension does not match " + key);
    String seeds = real ? "real-start-seeds.txt"
        : key.startsWith("origin-halo-") ? "origin-halo-seeds.txt" : "seeds.txt";
    String name = real ? key.substring(key.indexOf("real-start-") + "real-start-".length()) : key;
    TerrainSeeds.SeedPlan plan = TerrainSeeds.readSeeds(evidence.resolve(seeds));
    for (TerrainSeeds.SeedEntry entry : plan.seeds) {
      if (entry.name.equals(name)) {
        pair(root, game, exec, entry.seed, dim, "DEFAULT", plan.region, plan.load, real,
            key.equals("m111") && dim == 0);
        return;
      }
    }
    for (TerrainSeeds.TargetedCase entry : TerrainSeeds.readTargetedCases(evidence.resolve("targeted-cases.txt"))) {
      for (int dimension : entry.dims) {
        if (entry.name.equals(key) && dimension == dim) {
          pair(root, game, exec, entry.seed, dim, entry.worldType, entry.region, entry.load, false, false);
          return;
        }
      }
    }
    throw new IllegalArgumentException("unknown terrain case " + slug);
  }

  private static void pair(Path root, TerrainGameVersion game, TerrainTwinExec exec, long seed, int dim,
      String type, int[] region, int[] load, boolean real, boolean metrics) throws Exception {
    SensitivityRun.pair(game.mappedBin(root), (dir, args) -> {
      Path trace = dir.resolve("observation");
      Path world = Files.createDirectory(dir.resolve("world"));
      Process child;
      if (real) {
        Path other = dir.resolve("other-dimension.trace");
        child = exec.launchRealStart("mapped", seed, dim == 0 ? trace : other, dim == -1 ? trace : other,
            world, dir.resolve("terrain.log"), args);
      } else {
        child = exec.launchRegion("mapped", seed, type, dim, region, load, trace, world, args, metrics, false);
      }
      exec.waitPair(List.of(child), List.of(trace));
    });
  }

  private TerrainSensitivity() {}
}
