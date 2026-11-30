import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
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
      case "b1.7.3" -> new ServerLockstepGame("b1.7.3", "tools/harness/lockstep/evidence",
          "local/workspaces/b1.7.3/minecraft_server/bin",
          "artifacts/minecraft-b1.7.3-server.properties",
          "local/workspaces/b1.7.3/conf/mappings.tiny", "mapped", "official", "");
      case "1.2.5" -> new ServerLockstepGame("1.2.5", "evidence/1.2.5/vanilla/server-simulation",
          "local/workspaces/1.2.5/minecraft_server/bin",
          "artifacts/minecraft-1.2.5-server.properties",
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
   * Extra agent policy lines for this game and twin. Beta 1.7.3 adds none; 1.2.5 suppresses
   * PlayerUsageSnooper's outbound HTTP reporter thread on login and gives ChunkCoordIntPair a
   * deterministic Comparable&lt;Self&gt; tie-breaker for Java 8+ HashMap treeification.
   */
  List<String> policyLines(String twin) {
    if (!is125())
      return List.of();
    return twin.equals("mapped")
        ? List.of("noop net/minecraft/src/PlayerUsageSnooper#func_52012_a()V",
            "comparable net/minecraft/src/ChunkCoordIntPair chunkXPos chunkZPos")
        : List.of("noop abn#a()V", "comparable abl a b");
  }
}
