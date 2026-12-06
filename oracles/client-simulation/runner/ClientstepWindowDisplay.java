import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * A private X display for one real-window game process, never the user's. It takes the first
 * display number from :90 to :99 that has neither a socket nor a lock file, and refuses any number
 * whose socket existed before the runner started, and :0 and :1 always. The server is Xvfb when one
 * is installed (PATH or {@code local/toolchains/xvfb/usr/bin}); otherwise a rootful Xwayland
 * whose only Wayland compositor is a private {@code kwin_wayland --virtual} (no outputs, no lock
 * screen, no D-Bus, no global shortcuts) on a socket in a fresh 0700 runtime directory. Either
 * server is 854 x 480 x 24 with key auto-repeat off and TCP closed. Only the processes started
 * here, and their descendants, are stopped, by PID; a JVM shutdown hook stops them too.
 */
final class ClientstepWindowDisplay implements AutoCloseable {
  static final String GEOMETRY = "854x480";
  private static final Path SOCKETS = Path.of("/tmp/.X11-unix");
  private static final Set<String> BEFORE = sockets();
  private final List<Process> started = new ArrayList<>();
  private final Thread hook = new Thread(this::stop, "worldline-display-cleanup");
  final String display;
  final String backend;
  private final Path runtime;

  ClientstepWindowDisplay(Path logs) throws Exception {
    Runtime.getRuntime().addShutdownHook(hook);
    runtime = Files.createTempDirectory("wlwin", PosixFilePermissions.asFileAttribute(
        PosixFilePermissions.fromString("rwx------")));
    display = free();
    String xvfb = which("Xvfb");
    try {
      if (xvfb != null) {
        backend = "xvfb";
        start(List.of(xvfb, display, "-screen", "0", GEOMETRY + "x24", "-nolisten", "tcp", "-noreset", "-r",
            "+extension", "GLX"), Map.of(), logs.resolve("xvfb-" + display.substring(1) + ".log"));
      } else {
        backend = "kwin-virtual+xwayland";
        String kwin = require(which("kwin_wayland"), "neither Xvfb nor kwin_wayland is installed");
        String xwayland = require(which("Xwayland"), "neither Xvfb nor Xwayland is installed");
        String socket = "wl-worldline-" + display.substring(1);
        Map<String, String> env = new HashMap<>();
        for (String dir : new String[] {"config", "data", "cache"})
          env.put("XDG_" + dir.toUpperCase() + "_HOME", Files.createDirectories(runtime.resolve(dir)).toString());
        start(List.of(kwin, "--virtual", "--no-lockscreen", "--no-global-shortcuts", "--no-kactivities", "--socket",
            socket, "--width", "854", "--height", "480"), env, logs.resolve("kwin-" + display.substring(1) + ".log"));
        await(runtime.resolve(socket), "the private compositor socket");
        start(List.of(xwayland, display, "-geometry", GEOMETRY, "-shm", "-noreset", "-nolisten", "tcp", "-r"),
            Map.of("WAYLAND_DISPLAY", runtime.resolve(socket).toString()), logs.resolve("xwayland-"
                + display.substring(1) + ".log"));
      }
      await(SOCKETS.resolve("X" + display.substring(1)), "the private X socket");
      checkScreen();
    } catch (Exception error) {
      close();
      throw error;
    }
  }

  /**
   * The environment of a game process on this display: built from nothing, so no variable of the
   * runner's session reaches it; DISPLAY is the private display, WAYLAND_DISPLAY is absent.
   */
  Map<String, String> childEnvironment(Path home, Path alsoft) {
    Map<String, String> env = new HashMap<>();
    env.put("PATH", "/usr/bin:/bin");
    env.put("HOME", home.toString());
    env.put("LANG", "C.UTF-8");
    env.put("TZ", "UTC");
    env.put("DISPLAY", display);
    env.put("WORLDLINE_PRIVATE_DISPLAY", display);
    env.put("XDG_RUNTIME_DIR", runtime.toString());
    env.put("LIBGL_ALWAYS_SOFTWARE", "1");
    env.put("GALLIUM_DRIVER", "llvmpipe");
    env.put("LP_NUM_THREADS", "1");
    env.put("ALSOFT_CONF", alsoft.toString());
    guard(env);
    return env;
  }

  /** Fails closed when an environment could reach a display the runner did not start. */
  void guard(Map<String, String> env) {
    String target = env.get("DISPLAY");
    require(target != null && target.equals(display), "DISPLAY is not the private display");
    require(!BEFORE.contains("X" + target.substring(1)) && !target.equals(":0") && !target.equals(":1"),
        "DISPLAY " + target + " is a display that existed before the runner");
    require(!env.containsKey("WAYLAND_DISPLAY"), "WAYLAND_DISPLAY is set for a game process");
  }

  private void start(List<String> command, Map<String, String> extra, Path log) throws IOException {
    ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile());
    Map<String, String> env = builder.environment();
    env.clear();
    env.put("PATH", "/usr/bin:/bin");
    env.put("HOME", System.getProperty("user.home"));
    env.put("XDG_RUNTIME_DIR", runtime.toString());
    env.putAll(extra);
    started.add(builder.start());
  }

  private String free() {
    for (int number = 90; number <= 99; number++)
      if (!BEFORE.contains("X" + number) && !Files.exists(SOCKETS.resolve("X" + number))
          && !Files.exists(Path.of("/tmp/.X" + number + "-lock")))
        return ":" + number;
    throw new IllegalStateException("no free private display between :90 and :99");
  }

  private void await(Path socket, String what) throws Exception {
    for (int step = 0; step < 300; step++) {
      if (Files.exists(socket))
        return;
      for (Process process : started)
        if (!process.isAlive())
          throw new IllegalStateException(what + " did not appear: a display process exited " + process.exitValue());
      BoundedSleep.millis(50L);
    }
    throw new IllegalStateException(what + " did not appear: " + socket);
  }

  /** xdpyinfo on the private display: the fixed screen size and depth. */
  private void checkScreen() throws Exception {
    String xdpyinfo = require(which("xdpyinfo"), "xdpyinfo is not installed");
    ProcessBuilder builder = new ProcessBuilder(xdpyinfo, "-display", display).redirectErrorStream(true);
    builder.environment().clear();
    builder.environment().put("PATH", "/usr/bin:/bin");
    Process process = builder.start();
    String output = new String(process.getInputStream().readAllBytes());
    require(process.waitFor(20, TimeUnit.SECONDS) && process.exitValue() == 0, "xdpyinfo failed:\n" + output);
    require(output.contains("dimensions:    " + GEOMETRY + " pixels")
        && output.contains("depth of root window:    24 planes")
        && output.contains("XTEST"), "the private screen is not " + GEOMETRY + "x24 with XTEST:\n" + output);
  }

  @Override
  public void close() {
    stop();
    try {
      Runtime.getRuntime().removeShutdownHook(hook);
    } catch (IllegalStateException shuttingDown) {
      // the hook is running
    }
  }

  /** Stops the started processes and their descendants, newest first, by PID. */
  private synchronized void stop() {
    for (int index = started.size() - 1; index >= 0; index--) {
      Process process = started.get(index);
      List<ProcessHandle> tree = new ArrayList<>(process.descendants().toList());
      tree.sort(Comparator.comparingLong(ProcessHandle::pid).reversed());
      tree.add(process.toHandle());
      for (ProcessHandle handle : tree)
        handle.destroy();
      for (ProcessHandle handle : tree)
        try {
          handle.onExit().get(5, TimeUnit.SECONDS);
        } catch (Exception slow) {
          handle.destroyForcibly();
        }
    }
    started.clear();
    try {
      if (Files.exists(runtime))
        SafeTreeDelete.delete(runtime);
    } catch (IOException ignored) {
      // a leftover private runtime directory under /tmp holds no data
    }
  }

  /** Loads the class, which records the X sockets that exist now; returns how many. */
  static int snapshot() {
    return BEFORE.size();
  }

  static String which(String tool) {
    String variable = System.getenv().getOrDefault("PATH", "/usr/bin");
    List<String> path = new ArrayList<>(List.of(variable.split(File.pathSeparator)));
    path.add(Path.of("local/toolchains/xvfb/usr/bin").toAbsolutePath().toString());
    for (String directory : path) {
      Path candidate = Path.of(directory, tool);
      if (!directory.isEmpty() && Files.isExecutable(candidate))
        return candidate.toString();
    }
    return null;
  }

  private static Set<String> sockets() {
    Set<String> names = new TreeSet<>();
    try (var list = Files.list(SOCKETS)) {
      list.forEach(path -> names.add(path.getFileName().toString()));
    } catch (IOException none) {
      // no X socket directory: no display exists yet
    }
    return names;
  }

  private static String require(String value, String message) {
    require(value != null, message);
    return value;
  }

  private static void require(boolean condition, String message) {
    ClientstepWorkspace.require(condition, message);
  }
}
