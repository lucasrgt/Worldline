import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Shared probe matrices, armor sets, and aggregation helpers used by both twins. */
public final class CensusConstants {
  public static final int[] MINING_BLOCKS = {
      1, 2, 3, 4, 5, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 24, 30, 33, 35, 37,
      41, 42, 43, 44, 46, 47, 48, 49, 54, 55, 56, 57, 60, 73, 78, 79, 80, 81, 82, 86,
      87, 88, 89, 92
  };

  public static final int[] MINING_ITEMS = {
      0,
      268, 269, 270, 271, 290,
      272, 273, 274, 275, 291,
      267, 256, 257, 258, 292,
      276, 277, 278, 279, 293,
      283, 284, 285, 286, 294,
      359, 280
  };

  private CensusConstants() {
  }

  public static int[] armorSet(String tier) {
    switch (tier) {
      case "none":
        return new int[0];
      case "leather":
        return new int[] {301, 300, 299, 298};
      case "chain":
        return new int[] {305, 304, 303, 302};
      case "iron":
        return new int[] {309, 308, 307, 306};
      case "diamond":
        return new int[] {313, 312, 311, 310};
      case "gold":
        return new int[] {317, 316, 315, 314};
      default:
        throw new IllegalArgumentException("unknown armor tier: " + tier);
    }
  }

  public static SpawnConditionSpec spawnCondition(String name) {
    switch (name) {
      case "grass_daylight_y65":
        return new SpawnConditionSpec(2, "daylight", 2, 65, false, false);
      case "grass_dark_y65":
        return new SpawnConditionSpec(2, "dark", 2, 65, false, false);
      case "stone_dark_y65":
        return new SpawnConditionSpec(1, "dark", 2, 65, false, false);
      case "stone_dim_y65":
        return new SpawnConditionSpec(1, "dim", 2, 65, false, false);
      case "stone_bright_y65":
        return new SpawnConditionSpec(1, "bright", 2, 65, false, false);
      case "sand_daylight_y65":
        return new SpawnConditionSpec(12, "daylight", 2, 65, false, false);
      case "netherrack_dark_y65":
        return new SpawnConditionSpec(87, "dark", 2, 65, false, false);
      case "water_daylight_y65":
        return new SpawnConditionSpec(9, "daylight", 2, 65, false, true);
      case "stone_dark_y10_slimechunk":
        return new SpawnConditionSpec(1, "dark", 2, 10, true, false);
      case "stone_dark_y10_nonslime":
        return new SpawnConditionSpec(1, "dark", 2, 10, false, false);
      case "stone_dark_y65_peaceful":
        return new SpawnConditionSpec(1, "dark", 0, 65, false, false);
      default:
        throw new IllegalArgumentException("unknown spawn condition: " + name);
    }
  }

  public static List<CensusModels.DropRow> summarizeDrops(int trials,
      List<Map<String, Integer>> perTrial, Map<String, String> itemNames) {
    Map<String, int[]> countsByKey = new TreeMap<>();
    for (int t = 0; t < trials; t++) {
      for (Map.Entry<String, Integer> entry : perTrial.get(t).entrySet()) {
        countsByKey.computeIfAbsent(entry.getKey(), ignored -> new int[trials])[t] =
            entry.getValue();
      }
    }
    if (countsByKey.isEmpty()) {
      return Collections.singletonList(
          new CensusModels.DropRow(-1, -1, "none", 0, 0, 0, 0, "0:" + trials));
    }
    List<CensusModels.DropRow> result = new ArrayList<>();
    for (Map.Entry<String, int[]> entry : countsByKey.entrySet()) {
      String key = entry.getKey();
      int[] arr = entry.getValue();
      String[] parts = key.split(":");
      int itemId = Integer.parseInt(parts[0]);
      int itemMeta = Integer.parseInt(parts[1]);
      int withDrop = 0;
      int min = Integer.MAX_VALUE;
      int max = 0;
      int total = 0;
      Map<Integer, Integer> hist = new TreeMap<>();
      for (int count : arr) {
        if (count > 0) {
          withDrop++;
        }
        min = Math.min(min, count);
        max = Math.max(max, count);
        total += count;
        hist.merge(count, 1, Integer::sum);
      }
      StringBuilder histStr = new StringBuilder();
      for (Map.Entry<Integer, Integer> h : hist.entrySet()) {
        if (histStr.length() > 0) {
          histStr.append(',');
        }
        histStr.append(h.getKey()).append(':').append(h.getValue());
      }
      result.add(new CensusModels.DropRow(itemId, itemMeta,
          itemNames.getOrDefault(key, "item." + itemId),
          withDrop, min, max, total, histStr.toString()));
    }
    return result;
  }

  public static String dropKey(int itemId, int itemMeta) {
    return String.format(java.util.Locale.ROOT, "%04d:%04d", itemId, Math.max(0, itemMeta));
  }

  public static final class SpawnConditionSpec {
    private final int floorBlock, difficulty, y;
    private final String lightMode;
    private final boolean slimeChunk, fillWater;

    public SpawnConditionSpec(int floorBlock, String lightMode, int difficulty, int y,
        boolean slimeChunk, boolean fillWater) {
      this.floorBlock = floorBlock; this.lightMode = lightMode; this.difficulty = difficulty;
      this.y = y; this.slimeChunk = slimeChunk; this.fillWater = fillWater;
    }

    public int floorBlock() { return floorBlock; }
    public String lightMode() { return lightMode; }
    public int difficulty() { return difficulty; }
    public int y() { return y; }
    public boolean slimeChunk() { return slimeChunk; }
    public boolean fillWater() { return fillWater; }
  }
}
