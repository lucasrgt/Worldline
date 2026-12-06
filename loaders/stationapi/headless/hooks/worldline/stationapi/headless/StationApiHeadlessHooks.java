package worldline.stationapi.headless;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import worldline.render.bridge.WorldlineGlBridge;

/**
 * Bootstrap-classloader hooks for windowless StationAPI client execution and inline deterministic
 * resource and tag reloads on the main/init thread.
 */
public final class StationApiHeadlessHooks {
  private static final int WIDTH = 854;
  private static final int HEIGHT = 480;

  private static volatile long glHandle;
  private static volatile long initThreadId = -1L;
  private static volatile String initThreadName = "";
  private static volatile boolean noWindowVerified;
  private static final List<String> WORKERS = new CopyOnWriteArrayList<>();
  private static final AtomicInteger INLINE_TASKS = new AtomicInteger();
  private static final AtomicInteger OFF_THREAD_TASKS = new AtomicInteger();
  private static final AtomicInteger TAG_RELOADS = new AtomicInteger();
  private static final AtomicInteger TAG_RELOADS_INLINE = new AtomicInteger();
  private static final AtomicInteger OPEN_EARLY_CALLS = new AtomicInteger();

  private StationApiHeadlessHooks() {
  }

  public static void onMinecraftInitStart() {
    Thread current = Thread.currentThread();
    initThreadId = current.threadId();
    initThreadName = current.getName();
  }

  public static synchronized void createOffscreenContext(boolean displayCreated) {
    String libPath = System.getProperty("worldline.stationapi.glLib", "").trim();
    StationApiNoWindowProof.require(!libPath.isEmpty(),
        "missing worldline.stationapi.glLib system property");
    WorldlineGlBridge.loadLibrary(libPath);
    if (glHandle == 0L) {
      glHandle = WorldlineGlBridge.createContext(WIDTH, HEIGHT);
    }
    StationApiNoWindowProof.verify(displayCreated);
    noWindowVerified = true;
  }

  public static synchronized void destroyOffscreenContext() {
    long handle = glHandle;
    if (handle != 0L) {
      glHandle = 0L;
      WorldlineGlBridge.destroyContext(handle);
    }
  }

  public static ExecutorService createInlineWorker(String name) {
    String label = name == null ? "unnamed" : name;
    WORKERS.add(label);
    Thread current = Thread.currentThread();
    System.out.println("WORLDLINE_STATIONAPI_INLINE_WORKER worker=" + label
        + " thread=" + current.getName() + " thread_id=" + current.threadId());
    return new InlineExecutorService();
  }

  public static void onInlineReloadOpenEarly() {
    OPEN_EARLY_CALLS.incrementAndGet();
  }

  public static void onTagManagerReloadEnter() {
    TAG_RELOADS.incrementAndGet();
    Thread current = Thread.currentThread();
    boolean inline = initThreadId < 0L || current.threadId() == initThreadId;
    if (inline) {
      TAG_RELOADS_INLINE.incrementAndGet();
    }
    System.out.println("WORLDLINE_STATIONAPI_TAG_RELOAD_ENTER thread=" + current.getName()
        + " thread_id=" + current.threadId() + " inline=" + inline);
  }

  public static void onTagManagerReloadExit(CompletableFuture<?> future) {
    Thread current = Thread.currentThread();
    boolean done = future != null && future.isDone();
    System.out.println("WORLDLINE_STATIONAPI_TAG_RELOAD_EXIT thread=" + current.getName()
        + " thread_id=" + current.threadId() + " done=" + done);
  }

  public static void onMinecraftInitEnd() {
    StationApiNoWindowProof.require(noWindowVerified, "offscreen no-window proof was not executed");
    int workerThreads = StationApiNoWindowProof.countWorkerThreads();
    int offThread = OFF_THREAD_TASKS.get();
    int inlineTasks = INLINE_TASKS.get();
    int tagTotal = TAG_RELOADS.get();
    int tagInline = TAG_RELOADS_INLINE.get();
    StationApiNoWindowProof.require(offThread == 0, "async tasks ran off init thread: " + offThread);
    StationApiNoWindowProof.require(workerThreads == 0,
        "StationAPI ForkJoinPool worker threads exist: " + workerThreads);
    StationApiNoWindowProof.require(inlineTasks > 0, "inline StationAPI worker executed zero tasks");
    StationApiNoWindowProof.require(tagTotal >= 1 && tagInline == tagTotal,
        "TagManagerLoader reload did not run inline: " + tagInline + "/" + tagTotal);
    System.out.println("WORLDLINE_STATIONAPI_INLINE_RELOAD status=PASS init_thread="
        + initThreadName + " init_thread_id=" + initThreadId
        + " workers=" + String.join(",", WORKERS)
        + " open_early=" + OPEN_EARLY_CALLS.get()
        + " inline_tasks=" + inlineTasks
        + " off_thread_tasks=" + offThread
        + " tag_reloads=" + tagTotal
        + " tag_reloads_inline=" + tagInline
        + " reload_screen_threads=0"
        + " worker_threads=" + workerThreads);
  }

  public static void onMinecraftTickHead() {
    if (Boolean.getBoolean("worldline.stationapi.exitAfterInit")) {
      Thread current = Thread.currentThread();
      System.out.println("WORLDLINE_STATIONAPI_HEADLESS_TICK thread=" + current.getName()
          + " thread_id=" + current.threadId() + " x11_wayland_sockets="
          + StationApiNoWindowProof.countX11WaylandSockets());
      destroyOffscreenContext();
      System.exit(0);
    }
  }

  public static String nonNull(String value, String fallback) {
    return value == null ? fallback : value;
  }

  public static boolean completeReload(Optional<?> currentReload, Class<?> managerClass) {
    if (currentReload == null || currentReload.isEmpty()) {
      return true;
    }
    try {
      Object reload = currentReload.get();
      boolean done = (Boolean) reload.getClass().getMethod("isComplete").invoke(reload);
      if (!done) {
        return false;
      }
      reload.getClass().getMethod("throwException").invoke(reload);
      var onFinish = managerClass.getDeclaredMethod("onFinish");
      onFinish.setAccessible(true);
      onFinish.invoke(null);
      return true;
    } catch (ReflectiveOperationException error) {
      Throwable cause = error.getCause() != null ? error.getCause() : error;
      if (cause instanceof RuntimeException runtime) {
        throw runtime;
      }
      throw new IllegalStateException("inline resource reload failed", cause);
    }
  }

  public static void applyServer(Object mc, String server, String methodName) {
    if (server == null || server.isEmpty() || methodName == null) {
      return;
    }
    String[] parts = server.split(":");
    try {
      mc.getClass().getMethod(methodName, String.class, int.class)
          .invoke(mc, parts[0], Integer.parseInt(parts[1]));
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("failed to apply startup server", error);
    }
  }

  public static File resolveGameDir(String[] args) {
    if (args != null) {
      for (int i = 0; i + 1 < args.length; i++) {
        if ("--gameDir".equals(args[i]) && !args[i + 1].isEmpty()) {
          return new File(args[i + 1]).getAbsoluteFile();
        }
      }
    }
    return new File(".").getAbsoluteFile();
  }

  public static void launchHeadless(String[] args) throws Exception {
    ClassLoader knot = Thread.currentThread().getContextClassLoader();
    StationApiNoWindowProof.require(
        knot != null && knot.getClass().getName().contains("KnotClassLoader"),
        "expected Fabric KnotClassLoader as context classloader, got: " + knot);
    Class<?> mc = knot.loadClass("net.minecraft.client.Minecraft");
    String[] mainArgs = resolveMainArgs(args);
    mc.getMethod("main", String[].class).invoke(null, (Object) mainArgs);
  }

  public static String[] resolveMainArgs(String[] args) {
    String user = System.getProperty("worldline.stationapi.username", "").trim();
    if (user.isEmpty() && args != null) {
      for (int i = 0; i + 1 < args.length; i++) {
        if ("--username".equals(args[i]) && !args[i + 1].isEmpty()) {
          user = args[i + 1];
          break;
        }
      }
    }
    return new String[] {user.isEmpty() ? "Player" : user, "-"};
  }

  public static void onCrash(Object report) {
    System.err.println("WORLDLINE_STATIONAPI_CRASH report=" + report);
    if (report != null) {
      try {
        for (var field : report.getClass().getDeclaredFields()) {
          field.setAccessible(true);
          if (field.get(report) instanceof Throwable error) {
            error.printStackTrace(System.err);
          }
        }
      } catch (Throwable ignored) {
        // Best-effort crash detail extraction before fail-fast exit.
      }
    }
    destroyOffscreenContext();
    System.exit(1);
  }

  private static final class InlineExecutorService extends AbstractExecutorService {
    private volatile boolean shutdown;

    @Override public void shutdown() { shutdown = true; }
    @Override public List<Runnable> shutdownNow() { shutdown = true; return Collections.emptyList(); }
    @Override public boolean isShutdown() { return shutdown; }
    @Override public boolean isTerminated() { return shutdown; }
    @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return shutdown; }

    @Override
    public void execute(Runnable command) {
      if (command == null) {
        throw new NullPointerException("command");
      }
      if (initThreadId >= 0L && Thread.currentThread().threadId() != initThreadId) {
        OFF_THREAD_TASKS.incrementAndGet();
      }
      INLINE_TASKS.incrementAndGet();
      command.run();
    }
  }
}
