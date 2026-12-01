import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Deterministic seed generator and parser for frozen worldgen evidence files.
 */
final class TerrainSeeds {
  /** Master seed (ASCII "WORLDLIN") used by {@code generate-N}. */
  static final long MASTER_SEED = 0x574F524C444C494EL;
  static final int[] DEFAULT_REGION = {-4, 4, -4, 4};
  static final int[] DEFAULT_LOAD = {-6, 6, -6, 6};

  private TerrainSeeds() {
  }

  static List<SeedEntry> generate(int count) {
    TerrainProcess.require(count >= 1 && count <= 1000, "generate-N requires 1 <= N <= 1000");
    Random random = new Random(MASTER_SEED);
    List<SeedEntry> entries = new ArrayList<SeedEntry>(count);
    for (int index = 1; index <= count; index++)
      entries.add(new SeedEntry("gen-" + index, random.nextLong()));
    return entries;
  }

  static SeedPlan readSeeds(Path path) throws IOException {
    TerrainProcess.require(Files.isRegularFile(path), "seeds file missing: " + path);
    int[] region = DEFAULT_REGION.clone();
    int[] load = DEFAULT_LOAD.clone();
    List<SeedEntry> entries = new ArrayList<SeedEntry>();
    for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
      String line = raw.trim();
      if (line.isEmpty() || line.startsWith("#"))
        continue;
      String[] parts = line.split("\\s+");
      if ("region".equals(parts[0])) {
        TerrainProcess.require(parts.length == 10 && "load".equals(parts[5]),
            "invalid region line in " + path + ": " + line);
        for (int i = 0; i < 4; i++) {
          region[i] = Integer.parseInt(parts[1 + i]);
          load[i] = Integer.parseInt(parts[6 + i]);
        }
      } else {
        TerrainProcess.require(parts.length == 2, "invalid seed line in " + path + ": " + line);
        entries.add(new SeedEntry(parts[0], Long.parseLong(parts[1])));
      }
    }
    TerrainProcess.require(!entries.isEmpty(), "no seeds declared in " + path);
    return new SeedPlan(region, load, entries);
  }

  static List<TargetedCase> readTargetedCases(Path path) throws IOException {
    List<TargetedCase> cases = new ArrayList<TargetedCase>();
    if (!Files.isRegularFile(path))
      return cases;
    for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
      String line = raw.trim();
      if (line.isEmpty() || line.startsWith("#"))
        continue;
      String[] p = line.split("\\s+");
      TerrainProcess.require(p.length == 11 || p.length == 12,
          "invalid targeted case line: " + line);
      String worldType = p.length == 12 ? p[2] : "DEFAULT";
      int off = p.length == 12 ? 3 : 2;
      int[] dims = parseDims(p[off]);
      int[] region = {
          Integer.parseInt(p[off + 1]), Integer.parseInt(p[off + 2]),
          Integer.parseInt(p[off + 3]), Integer.parseInt(p[off + 4])
      };
      int[] load = {
          Integer.parseInt(p[off + 5]), Integer.parseInt(p[off + 6]),
          Integer.parseInt(p[off + 7]), Integer.parseInt(p[off + 8])
      };
      cases.add(new TargetedCase(p[0], Long.parseLong(p[1]), worldType, dims, region, load));
    }
    return cases;
  }

  private static int[] parseDims(String token) {
    if ("both".equals(token))
      return new int[] {0, -1};
    if ("all".equals(token))
      return new int[] {0, -1, 1};
    return new int[] {Integer.parseInt(token)};
  }

  static Map<String, String> readDigests(Path path) throws IOException {
    TerrainProcess.require(Files.isRegularFile(path), "frozen digests missing: " + path);
    Map<String, String> digests = new LinkedHashMap<String, String>();
    for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
      String line = raw.trim();
      if (line.isEmpty() || line.startsWith("#"))
        continue;
      String[] parts = line.split("\\s+");
      TerrainProcess.require(parts.length == 3, "invalid digest line: " + line);
      digests.put(parts[0] + ":" + parts[1], parts[2]);
    }
    return digests;
  }

  static void writeDigests(Path path, String header, Map<String, String> digests)
      throws IOException {
    StringBuilder out = new StringBuilder();
    out.append(header).append('\n');
    for (Map.Entry<String, String> entry : digests.entrySet()) {
      String[] key = entry.getKey().split(":");
      out.append(key[0]).append(' ').append(key[1]).append(' ')
          .append(entry.getValue()).append('\n');
    }
    Files.createDirectories(path.getParent());
    Files.write(path, out.toString().getBytes(StandardCharsets.UTF_8));
  }

  static final class SeedEntry {
    final String name;
    final long seed;

    SeedEntry(String name, long seed) {
      this.name = name;
      this.seed = seed;
    }
  }

  static final class SeedPlan {
    final int[] region;
    final int[] load;
    final List<SeedEntry> seeds;

    SeedPlan(int[] region, int[] load, List<SeedEntry> seeds) {
      this.region = region;
      this.load = load;
      this.seeds = seeds;
    }
  }

  static final class TargetedCase {
    final String name;
    final long seed;
    final String worldType;
    final int[] dims;
    final int[] region;
    final int[] load;

    TargetedCase(String name, long seed, String worldType, int[] dims, int[] region, int[] load) {
      this.name = name;
      this.seed = seed;
      this.worldType = worldType;
      this.dims = dims;
      this.region = region;
      this.load = load;
    }
  }
}
