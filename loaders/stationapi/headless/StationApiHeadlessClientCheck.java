import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Boots the real StationAPI client (Fabric Loader 0.19.3, StationAPI 2.0.0-alpha.6.5, and the
 * first-party probe mod) strictly headless on Mesa EGL surfaceless llvmpipe, proving zero window
 * creation and inline resource/tag reloads on the main/init thread.
 */
public final class StationApiHeadlessClientCheck {
  private static final Path MESA_EGL_ICD =
      Path.of("/usr/share/glvnd/egl_vendor.d/50_mesa.json");

  private StationApiHeadlessClientCheck() {
  }

  public static void main(String[] args) throws Exception {
    Path root = Path.of("").toAbsolutePath().normalize();
    Path gradle = root.resolve("local/toolchains/gradle-9.5.1/gradle-9.5.1/bin/gradle");
    require(Files.isExecutable(gradle), "missing pinned Gradle 9.5.1: " + gradle);
    Path probeProject = root.resolve("loaders/probes/stationapi");
    require(Files.isRegularFile(probeProject.resolve("build.gradle")),
        "missing first-party StationAPI probe project");
    Path out = root.resolve(".worldline/stationapi-headless");
    Path buildDir = out.resolve("client-check-build");
    Path runDir = out.resolve("client-check-run");
    Path cacheDir = root.resolve(".worldline/probes/stationapi-gradle-cache");
    recreate(runDir);
    Files.createDirectories(buildDir);
    Files.createDirectories(cacheDir);
    Path initScript = root.resolve("loaders/stationapi/headless/stationapi-headless.init.gradle");
    String built = capture(root, List.of(javaTool("java"), "-Xmx512m",
        root.resolve("loaders/stationapi/headless/StationApiAgentBuilder.java").toString(),
        root.toString()), false, 180, "StationApiAgentBuilder");
    String nativeLib = prop(built, "nativeLib");
    String bootstrapJar = prop(built, "bootstrapJar");
    String agentJar = prop(built, "agentJar");
    String glClassesDir = prop(built, "glClassesDir");
    List<String> cmd = new ArrayList<>(List.of(
        gradle.toString(),
        "--no-daemon",
        "--max-workers=1",
        "--project-dir", probeProject.toString(),
        "--project-cache-dir", cacheDir.toString(),
        "--init-script", initScript.toString(),
        "-PworldlineBuildDir=" + buildDir,
        "-PworldlineRunDir=" + runDir,
        "-PworldlineGlLib=" + nativeLib,
        "-PworldlineBootstrapJar=" + bootstrapJar,
        "-PworldlineAgentJar=" + agentJar,
        "-PworldlineGlClasses=" + glClassesDir,
        "-PworldlineExitAfterInit=true",
        "runClient"));
    String output = capture(root, cmd, true, 300, "StationAPI headless client check");
    require(output.contains("WORLDLINE_STATIONAPI_NO_WINDOW display_created=0 env_display=unset"
        + " env_wayland=unset awt_headless=1 x11_wayland_sockets=0"),
        "missing zero-window proof marker");
    require(output.contains("WORLDLINE_STATIONAPI_INLINE_RELOAD status=PASS"),
        "missing inline reload proof marker");
    require(output.contains("off_thread_tasks=0") && output.contains("worker_threads=0"),
        "inline reload reported off-thread work");
    require(output.contains("WORLDLINE_STATIONAPI_PROBE_REGISTERED mod=worldline version=1.0.0"),
        "first-party StationAPI probe mod did not register");
    System.out.println("STATIONAPI_HEADLESS_CLIENT_CHECK=PASS");
  }

  private static String capture(Path root, List<String> cmd, boolean offscreenEnv,
      int timeoutSeconds, String label) throws Exception {
    ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).redirectErrorStream(true);
    Map<String, String> env = pb.environment();
    env.put("JAVA_HOME", System.getProperty("java.home"));
    env.put("GRADLE_OPTS", "-Xmx1g");
    if (offscreenEnv) {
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
    Process process = pb.start();
    StringBuilder output = new StringBuilder();
    try (var reader = new java.io.BufferedReader(
        new java.io.InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        output.append(line).append('\n');
        if (offscreenEnv) {
          System.out.println(line);
          System.out.flush();
        }
      }
    }
    if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
      process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
          .forEach(ProcessHandle::destroyForcibly);
      process.destroyForcibly();
      throw new IllegalStateException(label + " timed out\n" + output);
    }
    if (process.exitValue() != 0) {
      throw new IllegalStateException(label + " exited " + process.exitValue() + "\n" + output);
    }
    return output.toString();
  }

  private static String prop(String text, String key) {
    String prefix = key + "=";
    for (String line : text.split("\\R")) {
      if (line.startsWith(prefix)) {
        return line.substring(prefix.length()).trim();
      }
    }
    throw new IllegalStateException("missing builder output " + key + "\n" + text);
  }

  private static void recreate(Path dir) throws IOException {
    if (Files.exists(dir)) {
      deleteTree(dir);
    }
    Files.createDirectories(dir);
  }

  private static void deleteTree(Path dir) throws IOException {
    if (Files.isDirectory(dir)) {
      try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
        for (Path entry : stream) {
          deleteTree(entry);
        }
      }
    }
    Files.deleteIfExists(dir);
  }

  private static String javaTool(String name) {
    return Path.of(System.getProperty("java.home"), "bin", name).toString();
  }

  private static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
