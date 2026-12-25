import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/** Run one pack variant through ClientLockstep in a private trial directory under local/pack-doctor. */
final class PackClientTrial {
  private PackClientTrial() {}

  public static void main(String[] args) throws Exception {
    if (args.length != 5 || Runtime.version().feature() != 21) {
      throw new IllegalArgumentException("expected JDK 21 and GAME VARIANT SCRIPT DIRECTORY TRACE");
    }
    String gameId = args[0], variantId = args[1];
    Path root = Path.of("").toAbsolutePath().normalize();
    Path script = Path.of(args[2]).toRealPath();
    Path dir = Path.of(args[3]).toRealPath();
    if (!dir.startsWith(root.resolve("local/pack-doctor").toRealPath())) {
      throw new IllegalArgumentException("a private trial directory under local/pack-doctor is required");
    }
    Path trace = Path.of(args[4]).toAbsolutePath().normalize();
    if (!trace.getParent().equals(dir)) {
      throw new IllegalArgumentException("trace must be trial-local");
    }
    ClientstepGame game = ClientstepGame.of(gameId);
    ClientstepWorkspace w = new ClientstepWorkspace(game);
    w.resolveTwin();
    ClientstepVariant variant = ClientstepVariant.load(root, gameId, variantId);
    Properties files = new Properties();
    try (var input = Files.newInputStream(dir.resolve("archives.properties"))) {
      files.load(input);
    }
    int count = Integer.parseInt(files.getProperty("count"));
    for (int i = 0; i < count; i++) {
      String id = files.getProperty(i + ".id"), hash = files.getProperty(i + ".sha256");
      Path archive = Path.of(files.getProperty(i + ".path")).toRealPath();
      String actual = HexDigest.sha256Hex(Files.readAllBytes(archive));
      if (!actual.equals(hash)) {
        throw new IllegalStateException("archive changed: " + id);
      }
      boolean overlay = "true".equals(files.getProperty(i + ".overlay"));
      variant.archives.add(new ClientstepVariant.Archive("mod", id, hash, variant.hooks, overlay, archive));
    }
    Path classes, agentJar;
    try (var channel = FileChannel.open(w.out.resolve("trial.lock"), StandardOpenOption.CREATE,
        StandardOpenOption.WRITE); var lock = channel.lock()) { // two trials may start together
      classes = new ClientstepBuild(w).build();
      agentJar = new ClientstepBuild(w).buildAgent(classes);
      if ("knot".equals(variant.launch)) {
        ClientstepKnot.prepare(w, classes, variant);
      }
    }
    // The optimization lab's phase clock and JFR options, one per line; absent for every other run.
    Path extra = dir.resolve("jvm.options");
    java.util.List<String> options = Files.isRegularFile(extra)
        ? Files.readAllLines(extra).stream().filter(line -> !line.isBlank()).toList() : java.util.List.of();
    Process process = new ClientstepVariantTwins(w, classes).launchTrial(variant, agentJar, script, trace, dir,
        options);
    if (!process.waitFor(1800, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("client trial timed out: " + trace);
    }
    System.exit(process.exitValue());
  }
}
