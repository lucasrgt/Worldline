import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Headless smoke check for the official Minecraft 1.2.5 client JAR.
 * Reuses the windowless Mesa EGL surfaceless bridge, verifies zero window creation and zero
 * X11/Wayland sockets, creates a real 1.2.5 Anvil world, runs 20 client ticks, and stops cleanly.
 */
final class Mc125ClientBootCheck {
  private static final int TIMEOUT_SECONDS = 180;

  private Mc125ClientBootCheck() {
  }

  static void run(Path root) throws Exception {
    Mc125Paths.VerifiedJar client = Mc125Paths.verifyOfficialJar(root, "client");
    Path workDir = root.resolve(".worldline/mc125/client-boot");
    Path nativeLib = buildNativeShim(root, root.resolve(".worldline/mc125/native"));
    Path classes = root.resolve(".worldline/mc125/classes");
    Path bridgeClasses = classes.resolve("bridge");
    Path glClasses = classes.resolve("gl");
    Path probeClasses = classes.resolve("probe");
    compileBridgeAndProbe(root, client.jar(), bridgeClasses, glClasses, probeClasses);
    Path runDir = workDir.resolve("run");
    Mc125Paths.recreateDir(runDir);
    String cp = String.join(File.pathSeparator,
        probeClasses.toString(),
        bridgeClasses.toString(),
        glClasses.toString(),
        client.jar().toString());
    List<String> cmd = List.of(
        Mc125Paths.javaBin("java"),
        "-Xmx1g",
        "-Djava.awt.headless=true",
        "-cp", cp,
        "Mc125ClientProbe",
        nativeLib.toString(),
        runDir.toString());
    String output = exec(root, cmd, true, TIMEOUT_SECONDS, "1.2.5 headless client boot");
    Mc125Paths.require(output.contains("MC125_CLIENT_NO_WINDOW stage=pre-boot display_created=0"
        + " env_display=unset env_wayland=unset awt_headless=1 x11_wayland_sockets=0"),
        "missing pre-boot zero-window proof marker");
    Mc125Paths.require(output.contains("MC125_CLIENT_NO_WINDOW stage=post-tick display_created=0"
        + " env_display=unset env_wayland=unset awt_headless=1 x11_wayland_sockets=0"),
        "missing post-tick zero-window proof marker");
    Mc125Paths.require(output.contains("MC125_CLIENT_WORLD "),
        "missing 1.2.5 world tick summary");
    Mc125Paths.require(output.contains("MC125_CLIENT_PROBE=PASS"),
        "missing 1.2.5 client probe pass marker");
    Path worldDir = runDir.resolve("saves/world");
    Path levelDat = worldDir.resolve("level.dat");
    Mc125Paths.require(Files.isRegularFile(levelDat) && Files.size(levelDat) > 0,
        "missing Anvil saves/world/level.dat after client shutdown");
    int mcaCount = Mc125Paths.countMcaFiles(worldDir.resolve("region"));
    Mc125Paths.require(mcaCount > 0, "no Anvil .mca region files written under saves/world/region");
    System.out.println("MC125_CLIENT_BOOT_SUMMARY sha256=" + client.sha256()
        + " level_dat_bytes=" + Files.size(levelDat)
        + " anvil_mca_files=" + mcaCount);
    System.out.println("MC125_CLIENT_BOOT_CHECK=PASS");
  }

  private static Path buildNativeShim(Path root, Path nativeDir) throws Exception {
    Path source = root.resolve("oracles/rendering/native/worldline_render_gl.c");
    Path target = nativeDir.resolve("libworldline_render_gl.so");
    Files.createDirectories(nativeDir);
    Path javaHome = Path.of(System.getProperty("java.home"));
    List<String> cmd = List.of(
        "gcc", "-shared", "-fPIC", "-O2", "-Wall", "-Wextra", "-Werror",
        "-I" + javaHome.resolve("include"),
        "-I" + javaHome.resolve("include/linux"),
        source.toString(), "-o", target.toString(), "-lEGL", "-lOpenGL");
    exec(root, cmd, false, 120, "gcc Mesa EGL bridge");
    return target;
  }

  private static void compileBridgeAndProbe(Path root, Path clientJar, Path bridgeOut,
      Path glOut, Path probeOut) throws Exception {
    Mc125Paths.recreateDir(bridgeOut);
    Mc125Paths.recreateDir(glOut);
    Mc125Paths.recreateDir(probeOut);
    List<Path> bridgeSrc = Mc125Paths.collectJavaFiles(
        root.resolve("oracles/rendering/bridge"), null);
    javac(root, bridgeOut, null, bridgeSrc, "javac bridge");
    List<Path> glSrc = new ArrayList<>(Mc125Paths.collectJavaFiles(
        root.resolve("oracles/rendering/gl"), "ContextCapabilities.java"));
    glSrc.addAll(Mc125Paths.collectJavaFiles(root.resolve("games/1.2.5/adapters/boot/gl"), null));
    javac(root, glOut, bridgeOut.toString(), glSrc, "javac gl stubs");
    List<Path> probeSrc = Mc125Paths.collectJavaFiles(
        root.resolve("games/1.2.5/adapters/boot/probe"), null);
    String probeCp = String.join(File.pathSeparator,
        bridgeOut.toString(), glOut.toString(), clientJar.toString());
    javac(root, probeOut, probeCp, probeSrc, "javac 1.2.5 probe");
  }

  private static void javac(Path root, Path outDir, String cp, List<Path> sources, String label)
      throws Exception {
    List<String> cmd = new ArrayList<>(List.of(
        Mc125Paths.javaBin("javac"), "-encoding", "UTF-8", "--release", "21",
        "-Xlint:all,-options", "-Werror", "-d", outDir.toString()));
    if (cp != null && !cp.isEmpty()) {
      cmd.add("-cp");
      cmd.add(cp);
    }
    for (Path source : sources) {
      cmd.add(source.toString());
    }
    exec(root, cmd, false, 120, label);
  }

  private static String exec(Path root, List<String> cmd, boolean mesaOffscreen,
      int timeoutSeconds, String label) throws Exception {
    ProcessBuilder pb = new ProcessBuilder(cmd)
        .directory(root.toFile())
        .redirectErrorStream(true);
    Mc125Paths.applyHeadlessEnv(pb.environment(), mesaOffscreen);
    Process process = pb.start();
    StringBuilder out = new StringBuilder();
    try (BufferedReader reader = new BufferedReader(
        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        out.append(line).append('\n');
        if (mesaOffscreen) {
          System.out.println("[mc125-client] " + line);
        }
      }
    }
    int exit = Mc125Paths.waitChecked(process, timeoutSeconds, label, out.toString());
    Mc125Paths.require(exit == 0, label + " exited " + exit + "\n" + out);
    return out.toString();
  }
}
