import java.nio.file.Path;

/** Parsed configuration for a single terrain oracle twin process. */
final class TerrainConfig {
  static final long RAND_SEED = 1L;
  static final long DIST_SEED = 2L;
  static final long MATH_SEED = 3L;
  static final long ENTITY_SEED = 4L;
  static final long CONTAINER_SEED = 5L;

  final boolean realStart;
  final long seed;
  final int dimension;
  final int minCx;
  final int maxCx;
  final int minCz;
  final int maxCz;
  final int loadMinCx;
  final int loadMaxCx;
  final int loadMinCz;
  final int loadMaxCz;
  final String jarSha256;
  final Path tracePath;
  final Path netherTracePath;
  final Path worldDir;
  final boolean emitM111Metrics;

  private TerrainConfig(boolean realStart, long seed, int dimension, int[] region, int[] load,
      String jarSha256, Path tracePath, Path netherTracePath, Path worldDir,
      boolean emitM111Metrics) {
    this.realStart = realStart;
    this.seed = seed;
    this.dimension = dimension;
    this.minCx = region[0];
    this.maxCx = region[1];
    this.minCz = region[2];
    this.maxCz = region[3];
    this.loadMinCx = load[0];
    this.loadMaxCx = load[1];
    this.loadMinCz = load[2];
    this.loadMaxCz = load[3];
    this.jarSha256 = jarSha256;
    this.tracePath = tracePath;
    this.netherTracePath = netherTracePath;
    this.worldDir = worldDir;
    this.emitM111Metrics = emitM111Metrics;
  }

  static TerrainConfig parse(String[] args) {
    if (args.length == 6 && "--real-start".equals(args[0])) {
      long seed = Long.parseLong(args[1]);
      int[] zero = {0, 0, 0, 0};
      return new TerrainConfig(true, seed, 0, zero, zero, args[2],
          Path.of(args[3]), Path.of(args[4]), Path.of(args[5]), false);
    }
    require(args.length == 13 || args.length == 14,
        "usage: SEED DIM MINX MAXX MINZ MAXZ LMINX LMAXX LMINZ LMAXZ JAR_SHA TRACE WORLD");
    long seed = Long.parseLong(args[0]);
    int dim = Integer.parseInt(args[1]);
    require(dim == 0 || dim == -1, "dimension must be 0 (overworld) or -1 (nether): " + dim);
    int[] region = {
        Integer.parseInt(args[2]), Integer.parseInt(args[3]),
        Integer.parseInt(args[4]), Integer.parseInt(args[5])
    };
    int[] load = {
        Integer.parseInt(args[6]), Integer.parseInt(args[7]),
        Integer.parseInt(args[8]), Integer.parseInt(args[9])
    };
    require(region[0] <= region[1] && region[2] <= region[3], "invalid target region bounds");
    require(load[0] <= region[0] && load[1] >= region[1]
        && load[2] <= region[2] && load[3] >= region[3], "load region must contain target region");
    boolean metrics = args.length == 14 && "--m111-metrics".equals(args[13]);
    return new TerrainConfig(false, seed, dim, region, load, args[10],
        Path.of(args[11]), null, Path.of(args[12]), metrics);
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
