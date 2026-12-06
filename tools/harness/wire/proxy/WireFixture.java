import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Prepare an untouched or pre-rewritten game and generate the selected wire fixture. */
final class WireFixture {
  static Path[] prepareJars(Path root, Path outDir, Path classesDir, Path serverJar,
      Path clientJar, String game, TwinJava twin) throws Exception {
    if (twin.isModular()) {
      return new Path[] {serverJar, clientJar};
    }
    boolean is125 = "1.2.5".equals(game);
    Path preDir = outDir.resolve("prerewritten").resolve(game);
    Path preSrv = TwinJava.runPreRewrite(root, classesDir.resolve("launcher"),
        is125 ? List.of("-Dwire.compat=1.2.5-server") : List.of(),
        "WireRewriter", "all", serverJar, preDir.resolve("server.jar"));
    Path preCli = TwinJava.runPreRewrite(root, classesDir.resolve("launcher"),
        is125 ? List.of("-Dwire.compat=1.2.5-client") : List.of(),
        is125 ? "WireRewriter" : "WireBetaClientRewriter", "client", clientJar, preDir.resolve("client.jar"));
    return new Path[] {preSrv, preCli};
  }

  /** Generates the fixture world once per game and session under {@code outDir}. */
  static Path ensureFixtureWorld(Path outDir, Path classesDir, Path serverJar, String game,
      String session, TwinJava twin) throws Exception {
    return ensureFixtureWorld(outDir, classesDir, serverJar, game, session, false, twin);
  }

  static Path ensureFixtureWorld(Path outDir, Path classesDir, Path serverJar, String game,
      String session, boolean furnace, TwinJava twin) throws Exception {
    String base = furnace ? "fixture-furnace" : "b1.7.3".equals(game) && "base".equals(session) ? "fixture"
        : "fixture-" + game + ("base".equals(session) ? "" : "-" + session);
    String name = twin.isCustom() ? base + "-jdk" + twin.major() : base;
    Path fixtureDir = outDir.resolve(name);
    Path world = fixtureDir.resolve("world");
    if (Files.isRegularFile(world.resolve("level.dat"))) {
      return world;
    }
    WireEvidence.deleteTree(fixtureDir);
    Files.createDirectories(fixtureDir);
    boolean is125 = "1.2.5".equals(game);
    boolean rare = WireSessions.isRare(session);
    String serverClasses = is125 ? "server125" : "server";
    String fixtureMain = rare
        ? (is125 ? "OfficialWire125RareFixture" : "OfficialWireRareFixture")
        : (is125 ? "OfficialWire125Fixture" : "OfficialWireFixture");
    String cp = classesDir.resolve(serverClasses) + java.io.File.pathSeparator
        + classesDir.resolve("sync") + java.io.File.pathSeparator + serverJar;
    List<String> cmd = WireServerHandle.launchCmd(
        twin, classesDir, cp, fixtureMain, is125, "1.2.5-server", WireSessions.seedOptions(session, game));
    cmd.add(fixtureDir.toString());
    if (furnace) cmd.add("--furnace");
    if (WireSessions.isMulti(session)) {
      cmd.add(WireSessions.isCrowd(session) ? "--crowd" : "--multi");
    }
    ProcessBuilder pb = new ProcessBuilder(JvmThroughput.command(cmd)).directory(fixtureDir.toFile()).inheritIO();
    TwinJava.stripDisplay(pb);
    Process p = GameSlots.start(pb, "wire fixture");
    if (!p.waitFor(120, TimeUnit.SECONDS) || p.exitValue() != 0) {
      throw new IllegalStateException("fixture world generation failed for " + name);
    }
    return world;
  }

  private WireFixture() {}
}
