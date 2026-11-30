import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Headless smoke check for the official Minecraft 1.2.5 dedicated server JAR.
 * Boots {@code minecraft-1.2.5-server.jar nogui} with {@code -Xmx1g} and all display variables
 * unset, waits for {@code Done (...)!}, issues {@code stop}, verifies exit 0 and Anvil files.
 */
final class Mc125ServerBootCheck {
  private static final int TIMEOUT_SECONDS = 120;

  private Mc125ServerBootCheck() {
  }

  static void run(Path root) throws Exception {
    Mc125Paths.VerifiedJar server = Mc125Paths.verifyOfficialJar(root, "server");
    Path runDir = root.resolve(".worldline/mc125/server-boot");
    Mc125Paths.recreateDir(runDir);
    int port = findFreePort();
    writeServerProperties(runDir.resolve("server.properties"), port);
    List<String> cmd = List.of(
        Mc125Paths.javaBin("java"),
        "-Xmx1g",
        "-Djava.awt.headless=true",
        "-jar", server.jar().toString(),
        "nogui");
    ProcessBuilder pb = new ProcessBuilder(cmd)
        .directory(runDir.toFile())
        .redirectErrorStream(true);
    Mc125Paths.applyHeadlessEnv(pb.environment(), false);
    Process process = pb.start();
    StringBuilder log = new StringBuilder();
    String doneLine = null;
    boolean stopSent = false;
    try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        BufferedWriter writer = new BufferedWriter(
            new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        log.append(line).append('\n');
        System.out.println("[mc125-server] " + line);
        if (!stopSent && line.contains("Done (") && line.contains(")!")) {
          doneLine = line.trim();
          writer.write("stop\n");
          writer.flush();
          stopSent = true;
        }
      }
    }
    int exit = Mc125Paths.waitChecked(process, TIMEOUT_SECONDS,
        "1.2.5 dedicated server boot", log.toString());
    Mc125Paths.require(exit == 0,
        "1.2.5 dedicated server exited " + exit + "\n" + log);
    Mc125Paths.require(doneLine != null,
        "1.2.5 dedicated server never reached Done (...)!\n" + log);
    Path worldDir = runDir.resolve("world");
    Path levelDat = worldDir.resolve("level.dat");
    Mc125Paths.require(Files.isRegularFile(levelDat) && Files.size(levelDat) > 0,
        "missing Anvil world/level.dat after server stop");
    int mcaCount = Mc125Paths.countMcaFiles(worldDir.resolve("region"));
    Mc125Paths.require(mcaCount > 0, "no Anvil .mca region files written under world/region");
    System.out.println("MC125_SERVER_BOOT_SUMMARY sha256=" + server.sha256()
        + " port=" + port + " exit=" + exit
        + " level_dat_bytes=" + Files.size(levelDat)
        + " anvil_mca_files=" + mcaCount);
    System.out.println("MC125_SERVER_BOOT_CHECK=PASS");
  }

  private static void writeServerProperties(Path target, int port) throws Exception {
    String content = String.join("\n",
        "level-name=world",
        "level-seed=17320110",
        "level-type=DEFAULT",
        "server-ip=127.0.0.1",
        "server-port=" + port,
        "online-mode=false",
        "view-distance=4",
        "spawn-animals=true",
        "spawn-monsters=true",
        "spawn-npcs=true",
        "allow-nether=true",
        "max-players=2",
        "motd=Worldline 1.2.5 Headless Boot") + "\n";
    Files.writeString(target, content, StandardCharsets.UTF_8);
  }

  private static int findFreePort() throws Exception {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      return socket.getLocalPort();
    }
  }
}
