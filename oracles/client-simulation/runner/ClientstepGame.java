import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Per-game configuration seam for ClientLockstep ({@code b1.7.3} default, {@code 1.2.5}).
 * Keeps Beta 1.7.3 paths, drivers, and evidence untouched while enabling 1.2.5 twin runs.
 */
final class ClientstepGame {
  final String id;
  final String workspaceDir;
  final String evidenceDir;
  final String driverDir;
  final String outSubdir;
  final String officialDescriptor;
  final String officialSourceMarker;

  private ClientstepGame(String id, String workspaceDir, String evidenceDir, String driverDir,
      String outSubdir, String officialDescriptor, String officialSourceMarker) {
    this.id = id;
    this.workspaceDir = workspaceDir;
    this.evidenceDir = evidenceDir;
    this.driverDir = driverDir;
    this.outSubdir = outSubdir;
    this.officialDescriptor = officialDescriptor;
    this.officialSourceMarker = officialSourceMarker;
  }

  static ClientstepGame of(String id) {
    if ("b1.7.3".equals(id)) {
      return new ClientstepGame("b1.7.3", "local/workspaces/b1.7.3",
          "evidence/b1.7.3/vanilla/client-simulation", "oracles/client-simulation/driver", "",
          null, "/jars/minecraft.jar!/net/minecraft/client/Minecraft.class");
    }
    if ("1.2.5".equals(id)) {
      return new ClientstepGame("1.2.5", "local/workspaces/1.2.5",
          "evidence/1.2.5/vanilla/client-simulation", "oracles/client-simulation/driver125",
          "1.2.5", "games/1.2.5/artifacts/minecraft-1.2.5-client.properties",
          "/minecraft-1.2.5-client.jar!/net/minecraft/client/Minecraft.class");
    }
    throw new IllegalArgumentException("unsupported client lockstep game: " + id);
  }

  boolean is125() {
    return "1.2.5".equals(id);
  }

  /**
   * JVM options of every twin process. 1.2.5 World.scheduledTickSet bins turn into trees whose
   * equal hashes are ordered by System.identityHashCode, so the 1.2.5 twins run with
   * -XX:hashCode=2 (every identity hash 1), as the 1.2.5 server, saves and wire twins do.
   */
  java.util.List<String> jvmOptions() {
    return is125() ? java.util.List.of("-XX:+UnlockExperimentalVMOptions", "-XX:hashCode=2")
        : java.util.List.of();
  }

  /**
   * Extra agent policy lines for 1.2.5: ChunkCoordIntPair gets a synthetic Comparable over
   * (x, z) so treeified HashMap bins match ClientstepRewriter.
   */
  java.util.List<String> policyLines() {
    return is125() ? java.util.List.of("comparable sj a b") : java.util.List.of();
  }

  Path out(Path root) {
    Path base = root.resolve(".worldline/clientstep");
    return outSubdir.isEmpty() ? base : base.resolve(outSubdir);
  }

  Path workspace(Path root) {
    return root.resolve(workspaceDir);
  }

  Path evidence(Path root) {
    return root.resolve(evidenceDir);
  }

  Path driver(Path root) {
    return root.resolve(driverDir);
  }

  Path officialJar(Path root) throws Exception {
    if (!is125()) {
      return workspace(root).resolve("jars/minecraft.jar");
    }
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve(officialDescriptor))) {
      props.load(in);
    }
    Path jar = root.resolve(props.getProperty("local.path"));
    ClientstepWorkspace.require(Files.isRegularFile(jar),
        "missing official 1.2.5 client JAR: " + jar);
    String expected = props.getProperty("expected.sha256");
    String actual = HexDigest.sha256Hex(Files.readAllBytes(jar));
    ClientstepWorkspace.require(actual.equals(expected),
        "official 1.2.5 client JAR hash mismatch: " + actual);
    return jar;
  }
}
