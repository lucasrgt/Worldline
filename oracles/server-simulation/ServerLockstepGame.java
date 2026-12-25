import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Per-game configuration seam for ServerLockstep (Beta 1.7.3 and Minecraft 1.2.5). Every driver,
 * launcher, agent and runner decision stays shared; only paths, artifact descriptors, twin source
 * directories and game-specific agent policies vary by version.
 */
final class ServerLockstepGame {
  final String id;
  final String evidenceDir;
  final String mappedClasses;
  final String officialDescriptor;
  final String mappingsTiny;
  final String mappedSources;
  final String officialSources;
  final String outSubdir;

  private ServerLockstepGame(String id, String evidenceDir, String mappedClasses,
      String officialDescriptor, String mappingsTiny, String mappedSources,
      String officialSources, String outSubdir) {
    this.id = id;
    this.evidenceDir = evidenceDir;
    this.mappedClasses = mappedClasses;
    this.officialDescriptor = officialDescriptor;
    this.mappingsTiny = mappingsTiny;
    this.mappedSources = mappedSources;
    this.officialSources = officialSources;
    this.outSubdir = outSubdir;
  }

  static ServerLockstepGame of(String id) {
    return switch (id) {
      case "b1.7.3" -> new ServerLockstepGame("b1.7.3", "evidence/b1.7.3/vanilla/server-simulation",
          "local/workspaces/b1.7.3/minecraft_server/bin",
          "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties",
          "local/workspaces/b1.7.3/conf/mappings.tiny", "mapped", "official", "");
      case "1.2.5" -> new ServerLockstepGame("1.2.5", "evidence/1.2.5/vanilla/server-simulation",
          "local/workspaces/1.2.5/minecraft_server/bin",
          "games/1.2.5/artifacts/minecraft-1.2.5-server.properties",
          "local/workspaces/1.2.5/conf/mappings.tiny", "mapped125", "official125", "1.2.5");
      default -> throw new IllegalArgumentException("unsupported lockstep game: " + id);
    };
  }

  boolean is125() {
    return id.equals("1.2.5");
  }

  Path out(Path root) {
    Path base = root.resolve(".worldline/lockstep");
    return outSubdir.isEmpty() ? base : base.resolve(outSubdir);
  }

  Path evidence(Path root) {
    return root.resolve(evidenceDir);
  }

  Path mappedBin(Path root) {
    return root.resolve(mappedClasses);
  }

  /** Every file ServerLockstep's build reads for this game: the stamp that lets a run reuse it. */
  List<Path> buildInputs(Path root) throws IOException {
    Path lockstep = root.resolve("oracles/server-simulation");
    List<Path> inputs = new ArrayList<>(List.of(lockstep.resolve("ServerLockstep.java"),
        lockstep.resolve("ServerLockstepBuild.java"),
        lockstep.resolve("ServerLockstepAgent.java"), root.resolve("oracles/harness/HexDigest.java"),
        root.resolve("oracles/wire/sync/NetworkWriterSchedule.java"), root.resolve("oracles/harness/direct"),
        mappings(root), mappedBin(root), officialJar(root)));
    for (String part : List.of("common", "launcher", "agent", "generator", mappedSources, officialSources))
      inputs.add(lockstep.resolve(part));
    return inputs;
  }

  Path mappings(Path root) {
    return root.resolve(mappingsTiny);
  }

  Path officialJar(Path root) throws IOException {
    Properties descriptor = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve(officialDescriptor))) {
      descriptor.load(in);
    }
    Path jar = root.resolve(descriptor.getProperty("local.path"));
    if (!Files.isRegularFile(jar))
      throw new IllegalStateException("official server JAR is missing: " + jar);
    String sha = HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(jar)));
    if (!sha.equals(descriptor.getProperty("expected.sha256")))
      throw new IllegalStateException("official server JAR does not match its descriptor sha256");
    return jar;
  }

  /**
   * JVM options of every twin process of this game. Beta 1.7.3 adds none. In 1.2.5 the bins of
   * World.scheduledTickSet (a HashSet of NextTickListEntry) turn into trees, as LockstepTickProbe
   * reports; NextTickListEntry has no Comparable&lt;Self&gt; signature, so entries with equal hashes
   * are ordered by System.identityHashCode and that order differs per process. -XX:hashCode=2,
   * a HotSpot mode the real server could run with, makes every identity hash 1, so the tie-break
   * is the same in every process while the set stays the game's own HashSet.
   */
  List<String> jvmOptions() {
    return is125() ? List.of("-XX:+UnlockExperimentalVMOptions", "-XX:hashCode=2") : List.of();
  }

  /**
   * Extra agent policy lines for this game and twin. Beta 1.7.3 adds none; 1.2.5 suppresses
   * PlayerUsageSnooper's outbound HTTP reporter thread on login, gives ChunkCoordIntPair a
   * deterministic Comparable&lt;Self&gt; tie-breaker for Java 8+ HashMap treeification, and routes
   * adds to World.scheduledTickSet through the tree-bin probe (LockstepTickProbe).
   */
  List<String> policyLines(String twin) {
    if (!is125())
      return List.of();
    return twin.equals("mapped")
        ? List.of("noop net/minecraft/src/PlayerUsageSnooper#func_52012_a()V",
            "comparable net/minecraft/src/ChunkCoordIntPair chunkXPos chunkZPos",
            "tickset net/minecraft/src/World scheduledTickSet")
        : List.of("noop abn#a()V", "comparable abl a b", "tickset ge I");
  }
}
