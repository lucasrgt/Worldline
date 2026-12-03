import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Launches isolated offscreen twin JVM processes with Mesa llvmpipe pinned and displays unset. */
final class RenderProcess {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private static final java.util.Set<String> NOISE_KEYS =
      java.util.Set.of("LP_NUM_THREADS", "LP_NATIVE_VECTOR_WIDTH", "LP_PERF", "GALLIVM_PERF");
  private static final Path MESA_EGL_ICD =
      Path.of("/usr/share/glvnd/egl_vendor.d/50_mesa.json");

  private RenderProcess() {
  }

  static void runTwin(Path root, RenderBuilder.BuildOutput build, boolean official,
      Path outDir, Path dumpDir, List<Path> scenes, String label) throws Exception {
    runTwin(root, build, official, outDir, dumpDir, scenes, label, List.of());
  }

  static void runTwin(Path root, RenderBuilder.BuildOutput build, boolean official,
      Path outDir, Path dumpDir, List<Path> scenes, String label, List<String> extraJvmArgs)
      throws Exception {
    runTwin(root, build, official, outDir, dumpDir, scenes, label, extraJvmArgs, Map.of());
  }

  static void runTwinLogged(Path root, RenderBuilder.BuildOutput build, boolean official,
      Path outDir, Path dumpDir, List<Path> scenes, String label, List<String> extraJvmArgs,
      Path logFile) throws Exception {
    runTwinCore(root, build, official, outDir, dumpDir, scenes, label, extraJvmArgs, Map.of(), logFile);
  }

  /** {@code llvmpipe} keys replace the pinned values: calibrate's renderer-noise runs only. */
  static void runTwin(Path root, RenderBuilder.BuildOutput build, boolean official,
      Path outDir, Path dumpDir, List<Path> scenes, String label, List<String> extraJvmArgs,
      Map<String, String> llvmpipeEnv) throws Exception {
    runTwinCore(root, build, official, outDir, dumpDir, scenes, label, extraJvmArgs, llvmpipeEnv, null);
  }

  private static void runTwinCore(Path root, RenderBuilder.BuildOutput build, boolean official,
      Path outDir, Path dumpDir, List<Path> scenes, String label, List<String> extraJvmArgs,
      Map<String, String> llvmpipeEnv, Path logFile) throws Exception {
    for (String key : llvmpipeEnv.keySet()) {
      if (!NOISE_KEYS.contains(key)) {
        throw new IllegalArgumentException("not an llvmpipe noise key: " + key);
      }
    }
    RenderBuilder.cleanDir(outDir);
    Files.createDirectories(outDir);
    List<String> sceneCp = new ArrayList<>();
    sceneCp.add(build.glDir().toString());
    if (official) {
      sceneCp.add(build.officialDir().toString());
      sceneCp.add(build.officialJar().toString());
    } else {
      sceneCp.add(build.mappedDir().toString());
      sceneCp.add(build.mappedBin().toString());
      sceneCp.add(build.resourcesDir().toString());
    }
    for (Path jar : build.soundJars()) {
      sceneCp.add(jar.toString());
    }
    String parentCp = parentClasspath(build);
    String mainClass = official ? "OfficialRenderMain" : "MappedRenderMain";
    List<String> cmd = baseJvmCmd(build, extraJvmArgs);
    cmd.addAll(List.of(
        "-cp", parentCp,
        "RenderLauncher",
        build.nativeLib().toString(),
        String.join(File.pathSeparator, sceneCp),
        mainClass,
        outDir.toString(),
        dumpDir == null ? "-" : dumpDir.toString(),
        build.officialJarSha()));
    for (Path scene : scenes) {
      cmd.add(scene.toString());
    }
    runChecked(root, JvmThroughput.command(cmd), true, 2400, label, llvmpipeEnv, logFile);
  }

  static void runOptions(Path root, RenderBuilder.BuildOutput build, boolean official,
      String mode, Path runDir, Path outDir, String label, List<String> extraJvmArgs)
      throws Exception {
    runOptionsLogged(root, build, official, mode, runDir, outDir, label, extraJvmArgs, null);
  }

  static void runOptionsLogged(Path root, RenderBuilder.BuildOutput build, boolean official,
      String mode, Path runDir, Path outDir, String label, List<String> extraJvmArgs, Path logFile)
      throws Exception {
    Files.createDirectories(runDir);
    Files.createDirectories(outDir);
    List<String> cp = new ArrayList<>();
    cp.add(build.glDir().toString());
    if (official) {
      cp.add(build.officialDir().toString());
      cp.add(build.officialJar().toString());
    } else {
      cp.add(build.mappedDir().toString());
      cp.add(build.mappedBin().toString());
      cp.add(build.resourcesDir().toString());
    }
    for (Path jar : build.soundJars()) {
      cp.add(jar.toString());
    }
    String parentCp = parentClasspath(build);
    String mainClass = official ? "OfficialOptionsMain" : "MappedOptionsMain";
    List<String> cmd = baseJvmCmd(build, extraJvmArgs);
    cmd.addAll(List.of(
        "-cp", parentCp,
        "RenderLauncher",
        build.nativeLib().toString(),
        String.join(File.pathSeparator, cp),
        mainClass,
        "--options",
        mode,
        runDir.toString(),
        outDir.toString()));
    runChecked(root, JvmThroughput.command(cmd), true, 300, label, Map.of(), logFile);
  }

  private static String parentClasspath(RenderBuilder.BuildOutput build) {
    String base = build.bridgeDir() + File.pathSeparator + build.launcherDir();
    return build.twin().isModular() ? base + File.pathSeparator + build.rewriterDir() : base;
  }

  private static List<String> baseJvmCmd(RenderBuilder.BuildOutput build, List<String> extra) {
    List<String> cmd = new ArrayList<>(List.of(
        build.twin().executable(), "-Xmx1g", "-Djava.awt.headless=true"));
    if (build.twin().isModular()) {
      cmd.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    } else {
      cmd.add("-Dworldline.render.prerewritten=true");
    }
    cmd.addAll(extra);
    return cmd;
  }

  static void runChecked(Path root, List<String> command, boolean offscreenGl,
      int timeoutSeconds, String label) throws Exception {
    runChecked(root, command, offscreenGl, timeoutSeconds, label, Map.of(), null);
  }

  private static void runChecked(Path root, List<String> command, boolean offscreenGl,
      int timeoutSeconds, String label, Map<String, String> llvmpipeEnv, Path logFile)
      throws Exception {
    ProcessBuilder pb = new ProcessBuilder(command).directory(root.toFile());
    if (logFile != null) {
      pb.redirectErrorStream(true).redirectOutput(logFile.toFile());
    } else {
      pb.inheritIO();
    }
    if (offscreenGl) {
      configureOffscreenEnv(pb.environment());
      pb.environment().putAll(llvmpipeEnv);
    }
    Process process = offscreenGl ? GameSlots.start(pb, "render " + label) : pb.start();
    if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
      process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
          .forEach(ProcessHandle::destroyForcibly);
      process.destroyForcibly();
      throw new IllegalStateException(label + " timed out after " + timeoutSeconds + "s");
    }
    if (process.exitValue() != 0) {
      throw new IllegalStateException(label + " exited with code " + process.exitValue());
    }
  }

  private static void configureOffscreenEnv(Map<String, String> env) {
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
  }

  static String javaTool(String name) {
    return Path.of(System.getProperty("java.home"), "bin", name).toString();
  }
}
