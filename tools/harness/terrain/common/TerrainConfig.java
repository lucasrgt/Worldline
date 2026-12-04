import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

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
  final String worldType;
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
  final boolean biomeSummary;
  final boolean observeEntities;

  private TerrainConfig(boolean realStart, long seed, int dimension, String worldType,
      int[] region, int[] load, String jarSha256, Path tracePath, Path netherTracePath,
      Path worldDir, boolean emitM111Metrics, boolean biomeSummary, boolean observeEntities) {
    this.realStart = realStart;
    this.seed = seed;
    this.dimension = dimension;
    this.worldType = worldType;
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
    this.biomeSummary = biomeSummary;
    this.observeEntities = observeEntities;
  }

  static TerrainConfig parse(String[] args) {
    String worldType = "DEFAULT";
    boolean metrics = false;
    boolean summary = false;
    boolean entities = "1".equals(System.getenv("WORLDLINE_TERRAIN_ENTITIES"));
    List<String> pos = new ArrayList<String>();
    for (int i = 0; i < args.length; i++) {
      if ("--type".equals(args[i]) && i + 1 < args.length) {
        worldType = args[++i];
      } else if ("--m111-metrics".equals(args[i])) {
        metrics = true;
      } else if ("--biome-summary".equals(args[i])) {
        summary = true;
      } else if ("--observe-entities".equals(args[i])) {
        entities = true;
      } else {
        pos.add(args[i]);
      }
    }
    if (!pos.isEmpty() && "--real-start".equals(pos.get(0))) {
      require(pos.size() == 5 || pos.size() == 6,
          "usage: --real-start SEED JAR_SHA OW_TRACE [NETHER_TRACE] WORLD");
      long seed = Long.parseLong(pos.get(1));
      int[] zero = {0, 0, 0, 0};
      boolean hasNether = pos.size() == 6;
      Path ow = Paths.get(pos.get(3));
      Path nether = hasNether ? Paths.get(pos.get(4)) : null;
      Path world = Paths.get(pos.get(hasNether ? 5 : 4));
      return new TerrainConfig(true, seed, 0, worldType, zero, zero, pos.get(2),
          ow, nether, world, false, summary, entities);
    }
    require(pos.size() == 13,
        "usage: SEED DIM MINX MAXX MINZ MAXZ LMINX LMAXX LMINZ LMAXZ JAR_SHA TRACE WORLD");
    long seed = Long.parseLong(pos.get(0));
    int dim = Integer.parseInt(pos.get(1));
    require(dim == 0 || dim == -1 || dim == 1,
        "dimension must be 0 (overworld), -1 (nether), or 1 (end): " + dim);
    int[] region = {
        Integer.parseInt(pos.get(2)), Integer.parseInt(pos.get(3)),
        Integer.parseInt(pos.get(4)), Integer.parseInt(pos.get(5))
    };
    int[] load = {
        Integer.parseInt(pos.get(6)), Integer.parseInt(pos.get(7)),
        Integer.parseInt(pos.get(8)), Integer.parseInt(pos.get(9))
    };
    require(region[0] <= region[1] && region[2] <= region[3], "invalid target region bounds");
    require(load[0] <= region[0] && load[1] >= region[1]
        && load[2] <= region[2] && load[3] >= region[3], "load region must contain target region");
    return new TerrainConfig(false, seed, dim, worldType, region, load, pos.get(10),
        Paths.get(pos.get(11)), null, Paths.get(pos.get(12)), metrics, summary, entities);
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
