import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/** Run headless Mesa EGL scenes for a Beta 1.7.3 client pack through RenderOracle components. */
final class PackRenderTrial {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private static final Path MESA_EGL_ICD = Path.of("/usr/share/glvnd/egl_vendor.d/50_mesa.json");

  private PackRenderTrial() {}

  public static void main(String[] args) throws Exception {
    if (args.length < 3 || Runtime.version().feature() != 21) {
      throw new IllegalArgumentException("expected JDK 21 and OUT_DIR PACK_PROPS SCENE...");
    }
    Path root = Path.of("").toAbsolutePath().normalize();
    Path outDir = Path.of(args[0]).toAbsolutePath().normalize();
    if (!outDir.startsWith(root.resolve("local/pack-doctor").toRealPath())) {
      throw new IllegalArgumentException("output directory must live under local/pack-doctor");
    }
    Files.createDirectories(outDir);
    Path propsFile = Path.of(args[1]).toRealPath();
    Properties props = new Properties();
    try (var in = Files.newInputStream(propsFile)) {
      props.load(in);
    }
    RenderBuilder.BuildOutput build = new RenderBuilder(root, root.resolve(".worldline/render")).build();
    Path driverDir = compilePackDriver(root, build);

    List<String> sceneCp = new ArrayList<>();
    sceneCp.add(build.glDir().toString());
    sceneCp.add(driverDir.toString());
    int overlayCount = Integer.parseInt(props.getProperty("overlays.count", "0"));
    for (int i = 0; i < overlayCount; i++) {
      sceneCp.add(Path.of(props.getProperty("overlay." + i)).toRealPath().toString());
    }
    sceneCp.add(build.officialDir().toString());
    sceneCp.add(build.officialJar().toString());
    for (Path jar : build.soundJars()) {
      sceneCp.add(jar.toString());
    }

    String parentCp = build.bridgeDir() + File.pathSeparator + build.launcherDir()
        + (build.twin().isModular() ? File.pathSeparator + build.rewriterDir() : "");
    List<String> cmd = new ArrayList<>(List.of(
        build.twin().executable(), "-Xmx1g", "-Djava.awt.headless=true",
        "-Duser.home=" + outDir));
    if (build.twin().isModular()) {
      cmd.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    } else {
      cmd.add("-Dworldline.render.prerewritten=true");
    }
    cmd.addAll(List.of(
        "-cp", parentCp, "RenderLauncher",
        build.nativeLib().toString(), String.join(File.pathSeparator, sceneCp),
        "OfficialPackRenderMain", outDir.toString(), "-", build.officialJarSha()));
    cmd.addAll(Arrays.asList(args).subList(2, args.length));

    ProcessBuilder pb = new ProcessBuilder(JvmThroughput.command(cmd)).directory(root.toFile());
    pb.redirectErrorStream(true).redirectOutput(outDir.resolve("render.log").toFile());
    Map<String, String> env = pb.environment();
    env.remove("DISPLAY");
    env.remove("WAYLAND_DISPLAY");
    env.remove("XAUTHORITY");
    env.put("LIBGL_ALWAYS_SOFTWARE", "1");
    env.put("GALLIUM_DRIVER", "llvmpipe");
    env.put("LP_NUM_THREADS", "1");
    env.put("EGL_LOG_LEVEL", "fatal");
    if (Files.isRegularFile(MESA_EGL_ICD)) {
      env.put("__EGL_VENDOR_LIBRARY_FILENAMES", MESA_EGL_ICD.toString());
    }
    Process process = GameSlots.start(pb, "pack-doctor render");
    if (!process.waitFor(1200, TimeUnit.SECONDS)) {
      process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
          .forEach(ProcessHandle::destroyForcibly);
      process.destroyForcibly();
      throw new IllegalStateException("pack-doctor render timed out");
    }
    System.exit(process.exitValue());
  }

  private static Path compilePackDriver(Path root, RenderBuilder.BuildOutput build) throws Exception {
    Path driverDir = root.resolve(".worldline/pack-render-driver");
    Path srcMain = root.resolve("tools/packdoctor/OfficialPackRenderMain.java");
    Path srcGame = root.resolve("tools/packdoctor/OfficialPackRenderGame.java");
    CompileStamp stamp = new CompileStamp(driverDir, List.of(srcMain, srcGame, build.officialDir()));
    if (stamp.current() && Files.isRegularFile(driverDir.resolve("OfficialPackRenderMain.class"))) {
      return driverDir;
    }
    stamp.invalidate();
    RenderBuilder.cleanDir(driverDir);
    Files.createDirectories(driverDir);
    String cp = String.join(File.pathSeparator,
        build.bridgeDir().toString(), build.glDir().toString(),
        build.officialDir().toString(), build.officialJar().toString());
    List<String> javac = List.of(
        Path.of(System.getProperty("java.home"), "bin/javac").toString(),
        "-J-Xmx1g", "-encoding", "UTF-8", "--release", "8", "-nowarn",
        "-cp", cp, "-d", driverDir.toString(), srcMain.toString(), srcGame.toString());
    Process p = new ProcessBuilder(javac).directory(root.toFile()).inheritIO().start();
    if (!p.waitFor(120, TimeUnit.SECONDS) || p.exitValue() != 0) {
      throw new IllegalStateException("failed to compile OfficialPackRender*");
    }
    stamp.write();
    return driverDir;
  }
}
