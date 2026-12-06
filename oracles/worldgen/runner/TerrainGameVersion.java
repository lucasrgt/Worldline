import java.nio.file.Path;

/**
 * Per-game configuration seam for the Worldline worldgen oracle (Beta 1.7.3 and Minecraft 1.2.5).
 */
final class TerrainGameVersion {
  final String id;
  final String evidenceRel;
  final String mappedBinRel;
  final String mappedSrcRel;
  final String officialPropRel;
  final String mappedSrcDir;
  final String officialSrcDir;
  final String mappedMain;
  final String officialMain;
  final String outSubdir;
  final int[] dimensions;
  final int[] realStartDimensions;

  private TerrainGameVersion(String id, String evidenceRel, String mappedBinRel,
      String mappedSrcRel, String officialPropRel, String mappedSrcDir, String officialSrcDir,
      String mappedMain, String officialMain, String outSubdir, int[] dimensions,
      int[] realStartDimensions) {
    this.id = id;
    this.evidenceRel = evidenceRel;
    this.mappedBinRel = mappedBinRel;
    this.mappedSrcRel = mappedSrcRel;
    this.officialPropRel = officialPropRel;
    this.mappedSrcDir = mappedSrcDir;
    this.officialSrcDir = officialSrcDir;
    this.mappedMain = mappedMain;
    this.officialMain = officialMain;
    this.outSubdir = outSubdir;
    this.dimensions = dimensions;
    this.realStartDimensions = realStartDimensions;
  }

  static TerrainGameVersion of(String id) {
    if ("b1.7.3".equals(id)) {
      return new TerrainGameVersion("b1.7.3", "evidence/b1.7.3/vanilla/worldgen",
          "local/workspaces/b1.7.3/minecraft_server/bin",
          "local/workspaces/b1.7.3/minecraft_server/src",
          "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties",
          "mapped", "official", "MappedTerrainMain", "OfficialTerrainMain", "",
          new int[] {0, -1}, new int[] {0, -1});
    }
    if ("1.2.5".equals(id)) {
      return new TerrainGameVersion("1.2.5", "evidence/1.2.5/vanilla/worldgen",
          "local/workspaces/1.2.5/minecraft_server/bin",
          "local/workspaces/1.2.5/minecraft_server/src",
          "games/1.2.5/artifacts/minecraft-1.2.5-server.properties",
          "mapped125", "official125", "MappedTerrain125Main", "OfficialTerrain125Main", "1.2.5",
          new int[] {0, -1, 1}, new int[] {0});
    }
    throw new IllegalArgumentException("unsupported terrain game: " + id);
  }

  boolean is125() {
    return "1.2.5".equals(id);
  }

  Path outDir(Path root) {
    Path base = root.resolve(".worldline/terrain");
    return outSubdir.isEmpty() ? base : base.resolve(outSubdir);
  }

  Path evidenceDir(Path root) {
    return root.resolve(evidenceRel);
  }

  Path mappedBin(Path root) {
    return root.resolve(mappedBinRel);
  }

  Path mappedSrc(Path root) {
    return root.resolve(mappedSrcRel);
  }

  String mainClass(String twin) {
    return "mapped".equals(twin) ? mappedMain : officialMain;
  }

  String comparableSpec(String twin) {
    if (!is125())
      return null;
    return "mapped".equals(twin)
        ? "net/minecraft/src/ChunkCoordIntPair:chunkXPos:chunkZPos"
        : "abl:a:b";
  }

  String noopSpec(String twin) {
    if (!is125())
      return null;
    return "mapped".equals(twin)
        ? "net/minecraft/src/PlayerUsageSnooper#func_52012_a()V"
        : "abn#a()V";
  }
}
