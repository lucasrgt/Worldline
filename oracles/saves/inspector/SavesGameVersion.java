import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Per-game configuration seam for the Worldline save-format oracle (Beta 1.7.3 and Minecraft
 * 1.2.5).
 */
final class SavesGameVersion {
  static final class CaseSpec {
    private final String name;
    private final String savePath;
    private final String seedFrom;

    CaseSpec(String name, String savePath, String seedFrom) {
      this.name = name;
      this.savePath = savePath;
      this.seedFrom = seedFrom;
    }

    String name() { return name; }
    String savePath() { return savePath; }
    String seedFrom() { return seedFrom; }
  }

  private static final List<CaseSpec> B173_CASES = Collections.unmodifiableList(Arrays.asList(
      new CaseSpec("fresh-world", "save-all", null),
      new CaseSpec("fresh-world-stop", "stop", null),
      new CaseSpec("scripted-world", "save-all", null),
      new CaseSpec("scripted-world-stop", "stop", null),
      new CaseSpec("roundtrip-reload", "save-all", "scripted-world"),
      new CaseSpec("roundtrip-reload-stop", "stop", "scripted-world-stop"),
      new CaseSpec("autosave-unload-reload", "autosave", null),
      new CaseSpec("level-dat-old-missing", "save-all", "autosave-unload-reload"),
      new CaseSpec("level-dat-old-corrupt", "save-all", "scripted-world-stop"),
      new CaseSpec("corrupt-region-recovery", "save-all", null),
      new CaseSpec("chunk-unload-save-reload", "unload", null),
      new CaseSpec("nether-regions", "stop", null),
      new CaseSpec("nether-regions-reload", "stop", "nether-regions"),
      new CaseSpec("multi-player-sessions", "save-all", null),
      new CaseSpec("session-lock-contention", "lock-guard", null),
      new CaseSpec("alpha-to-mcregion-convert", "convert", null),
      new CaseSpec("maps-worldsaveddata", "save-all", null),
      new CaseSpec("maps-worldsaveddata-reload", "save-all", "maps-worldsaveddata"),
      new CaseSpec("tile-entities-edge-values", "stop", null),
      new CaseSpec("tile-entities-edge-reload", "stop", "tile-entities-edge-values"),
      new CaseSpec("level-dat-atomic-swap", "save-all", null),
      new CaseSpec("region-edge-limits", "save-all", null),
      new CaseSpec("region-cache-eviction", "save-all", null),
      new CaseSpec("all-entities-roundtrip", "stop", null),
      new CaseSpec("all-entities-reload", "stop", "all-entities-roundtrip"),
      new CaseSpec("nbt-edge-and-guards", "save-all", null),
      new CaseSpec("maps-bounds-and-sync", "save-all", null),
      new CaseSpec("night-fight-at-4096", "save-all", null)));

  private static final List<CaseSpec> MC125_CASES = Collections.unmodifiableList(Arrays.asList(
      new CaseSpec("fresh-world", "save-all", null),
      new CaseSpec("fresh-world-stop", "stop", null),
      new CaseSpec("scripted-world", "save-all", null),
      new CaseSpec("scripted-world-stop", "stop", null),
      new CaseSpec("roundtrip-reload", "save-all", "scripted-world"),
      new CaseSpec("roundtrip-reload-stop", "stop", "scripted-world-stop"),
      new CaseSpec("autosave-unload-reload", "autosave", null),
      new CaseSpec("mcregion-upgrade", "convert", null),
      new CaseSpec("level-dat-old-missing", "save-all", "autosave-unload-reload"),
      new CaseSpec("level-dat-old-corrupt", "save-all", "scripted-world-stop"),
      new CaseSpec("level-dat-atomic-swap", "save-all", null),
      new CaseSpec("corrupt-region-recovery", "save-all", null),
      new CaseSpec("region-edge-limits", "save-all", null),
      new CaseSpec("chunk-unload-save-reload", "unload", null),
      new CaseSpec("nether-end-regions", "stop", null),
      new CaseSpec("nether-end-regions-reload", "stop", "nether-end-regions"),
      new CaseSpec("multi-player-sessions", "save-all", null),
      new CaseSpec("session-lock-contention", "lock-guard", null),
      new CaseSpec("maps-worldsaveddata", "save-all", null),
      new CaseSpec("maps-worldsaveddata-reload", "save-all", "maps-worldsaveddata"),
      new CaseSpec("tile-entities-edge-values", "stop", null),
      new CaseSpec("tile-entities-edge-reload", "stop", "tile-entities-edge-values"),
      new CaseSpec("mcregion-upgrade-flat", "convert", null),
      new CaseSpec("region-cache-eviction", "save-all", null),
      new CaseSpec("all-entities-roundtrip", "stop", null),
      new CaseSpec("all-entities-reload", "stop", "all-entities-roundtrip"),
      new CaseSpec("nbt-edge-and-guards", "save-all", null),
      new CaseSpec("maps-bounds-and-sync", "save-all", null),
      new CaseSpec("mcregion-upgrade-full-blocks", "convert", null),
      new CaseSpec("night-fight-at-4096", "save-all", null)));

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
  final List<CaseSpec> cases;

  private SavesGameVersion(String id, String evidenceRel, String mappedBinRel, String mappedSrcRel,
      String officialPropRel, String mappedSrcDir, String officialSrcDir, String mappedMain,
      String officialMain, String outSubdir, List<CaseSpec> cases) {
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
    this.cases = cases;
  }

  static SavesGameVersion of(String id) {
    if ("b1.7.3".equals(id)) {
      return new SavesGameVersion("b1.7.3", "evidence/b1.7.3/vanilla/saves",
          "local/workspaces/b1.7.3/minecraft_server/bin",
          "local/workspaces/b1.7.3/minecraft_server/src",
          "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties",
          "mapped", "official", "MappedSavesMain", "OfficialSavesMain", "", B173_CASES);
    }
    if ("1.2.5".equals(id)) {
      return new SavesGameVersion("1.2.5", "evidence/1.2.5/vanilla/saves",
          "local/workspaces/1.2.5/minecraft_server/bin",
          "local/workspaces/1.2.5/minecraft_server/src",
          "games/1.2.5/artifacts/minecraft-1.2.5-server.properties",
          "mapped125", "official125", "MappedSaves125Main", "OfficialSaves125Main",
          "1.2.5", MC125_CASES);
    }
    throw new IllegalArgumentException("unsupported saves game: " + id);
  }

  boolean is125() {
    return "1.2.5".equals(id);
  }

  Path evidenceDir(Path root) { return root.resolve(evidenceRel); }
  Path mappedBin(Path root) { return root.resolve(mappedBinRel); }
  Path mappedSrc(Path root) { return root.resolve(mappedSrcRel); }

  String mainClass(String twin) {
    return "mapped".equals(twin) ? mappedMain : officialMain;
  }

  String comparableSpec(String twin) {
    if (!is125()) {
      return null;
    }
    return "mapped".equals(twin)
        ? "net/minecraft/src/ChunkCoordIntPair:chunkXPos:chunkZPos"
        : "abl:a:b";
  }

  /**
   * JVM options of every twin process. 1.2.5 World.scheduledTickSet is the game's HashSet of
   * NextTickListEntry; its bins turn into trees (LockstepTickProbe in the server lockstep), where
   * equal hashes are ordered by System.identityHashCode. -XX:hashCode=2 makes every identity hash
   * 1, so the TileTicks order a chunk save writes is the same in every process. Beta 1.7.3 adds none.
   */
  List<String> jvmOptions() {
    return is125() ? Arrays.asList("-XX:+UnlockExperimentalVMOptions", "-XX:hashCode=2")
        : Collections.<String>emptyList();
  }

  String noopSpec(String twin) {
    if (!is125()) {
      return null;
    }
    return "mapped".equals(twin)
        ? "net/minecraft/src/PlayerUsageSnooper#func_52012_a()V"
        : "abn#a()V";
  }
}
