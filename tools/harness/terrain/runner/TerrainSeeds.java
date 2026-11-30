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
 * Deterministic seed generator and parser for frozen terrain evidence ({@code seeds.txt} and
 * {@code digests.sha256}).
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
    List<SeedEntry> entries = new ArrayList<>(count);
    for (int index = 1; index <= count; index++)
      entries.add(new SeedEntry("gen-" + index, random.nextLong()));
    return entries;
  }

  static SeedPlan readSeeds(Path path) throws IOException {
    TerrainProcess.require(Files.isRegularFile(path), "seeds file missing: " + path);
    int[] region = DEFAULT_REGION.clone();
    int[] load = DEFAULT_LOAD.clone();
    List<SeedEntry> entries = new ArrayList<>();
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

  static Map<String, String> readDigests(Path path) throws IOException {
    TerrainProcess.require(Files.isRegularFile(path), "frozen digests missing: " + path);
    Map<String, String> digests = new LinkedHashMap<>();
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

  static void writeDigests(Path path, Map<String, String> digests) throws IOException {
    StringBuilder out = new StringBuilder();
    out.append("# Frozen terrain-trace 1 SHA-256 digests (name dimension sha256)\n");
    for (Map.Entry<String, String> entry : digests.entrySet()) {
      String[] key = entry.getKey().split(":");
      out.append(key[0]).append(' ').append(key[1]).append(' ')
          .append(entry.getValue()).append('\n');
    }
    Files.createDirectories(path.getParent());
    Files.writeString(path, out.toString(), StandardCharsets.UTF_8);
  }

  record SeedEntry(String name, long seed) {
  }

  record SeedPlan(int[] region, int[] load, List<SeedEntry> seeds) {
  }
}
