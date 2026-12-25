import java.io.ByteArrayInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.Reference;
import java.lang.reflect.Proxy;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.Permission;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.zip.GZIPOutputStream;

/**
 * {@code @ TICK part NAME} (Beta 1.7.3) for the server process: its console, its log, its region
 * files, cells past the edge of the world, and {@code MinecraftServer.run} itself over a port that is
 * taken, an address that is none, a stop while the world is prepared, and a clock that jumps. A
 * {@code run-} part starts a second server in the run directory; the exit it asks for is refused.
 */
final class LockstepPartRuns {
  private static final String SERVER = LockstepPartNames.SERVER;
  private final LockstepPartNames names;
  private final Object server, world;

  LockstepPartRuns(LockstepPartNames names, Object server, Object world) {
    this.names = names;
    this.server = server;
    this.world = world;
  }

  String apply(String name) throws IOException {
    switch (name) {
      case "regions-freed":
        return regionsFreed();
      case "log-lines":
        return logLines();
      case "console-end":
        return consoleEnd();
      case "convert-slow":
        return convertSlow();
      case "borders":
        return borders();
      case "run-port-taken":
        try (ServerSocket taken = new ServerSocket(0)) {
          return run("", taken.getLocalPort(), null, 200L);
        }
      case "run-bad-address":
        return run("[zz]", 0, null, 200L);
      case "run-stopped":
        return run("", 0, "Preparing start region for level 0", 0L);
      case "run-late":
        return run("", 0, null, 0L);
      default:
        return null;
    }
  }

  private String regionsFreed() throws IOException {
    File dir = new File("part-regions");
    Class<?>[] at = {File.class, int.class, int.class};
    names.call(null, "RegionFileCache", "func_22122_a", LockstepParts.NONE);
    Object first = names.call(null, "RegionFileCache", "func_22123_a", at, dir, 0, 0);
    free();
    Object second = names.call(null, "RegionFileCache", "func_22123_a", at, dir, 0, 0);
    boolean same = second == names.call(null, "RegionFileCache", "func_22123_a", at, dir, 31, 31);
    names.call(first, "RegionFile", "close", LockstepParts.NONE);
    free();
    names.call(null, "RegionFileCache", "func_22122_a", LockstepParts.NONE);
    names.call(second, "RegionFile", "close", LockstepParts.NONE);
    return "again=" + (first == second ? 0 : 1) + " same=" + (same ? 1 : 0);
  }

  /** What the garbage collector does to the cached region files when memory is short. */
  private void free() {
    for (Object reference : ((Map<?, ?>) names.get(null, "RegionFileCache", "field_22125_a")).values())
      ((Reference<?>) reference).clear();
  }

  private String logLines() {
    java.util.logging.Formatter format = (java.util.logging.Formatter) names.create("ConsoleLogFormatter");
    StringBuilder out = new StringBuilder();
    for (Level level : new Level[] {Level.INFO, Level.WARNING, Level.SEVERE}) {
      LogRecord record = new LogRecord(level, "part");
      if (level != Level.INFO) {
        Throwable thrown = new IllegalStateException("thrown");
        thrown.setStackTrace(new StackTraceElement[0]);
        record.setThrown(thrown);
      }
      String text = format.format(record);
      out.append(text.substring("yyyy-MM-dd HH:mm:ss".length()).replaceAll("\\s+", "_"));
    }
    return out.toString();
  }

  /** The console closes after one line, then a line waits on a server that ends, and on one that has ended. */
  private String consoleEnd() {
    InputStream before = System.in;
    List<?> commands = (List<?>) names.get(server, SERVER, "commands");
    int waiting = commands.size();
    try {
      readConsole();
      names.set(server, SERVER, "serverRunning", false);
      readConsole();
      names.set(server, SERVER, "serverStopped", true);
      readConsole();
    } finally {
      names.set(server, SERVER, "serverRunning", true);
      names.set(server, SERVER, "serverStopped", false);
      System.setIn(before);
    }
    return "read=" + (commands.size() - waiting);
  }

  private void readConsole() {
    System.setIn(new ByteArrayInputStream("say part\n".getBytes(StandardCharsets.US_ASCII)));
    ((Thread) names.create("ThreadCommandReader", server)).run();
  }

  /** The progress of a conversion is told once a second at most. */
  private String convertSlow() {
    LockstepOwnStart log = LockstepOwnStart.listen();
    Object progress = names.create("ConvertProgressUpdater", server);
    names.set(progress, "ConvertProgressUpdater", "lastTimeMillis", System.currentTimeMillis() - 2000L);
    names.call(progress, "ConvertProgressUpdater", "setLoadingProgress", new Class<?>[] {int.class}, 50);
    names.call(progress, "ConvertProgressUpdater", "setLoadingProgress", new Class<?>[] {int.class}, 51);
    return String.join("|", log.lines()).replace(' ', '_');
  }

  /** Reads and writes past each edge of the world, sand and a torch where only an edit leaves them. */
  private String borders() {
    Class<?> i = int.class, type = names.type("World"), sky = names.type("EnumSkyBlock");
    Object block = names.get(null, "EnumSkyBlock", "Block");
    StringBuilder out = new StringBuilder();
    int[][] cells = {{-32000001, 64, 0}, {32000001, 64, 0}, {0, 64, -32000001}, {0, 64, 32000001}, {0, -1, 0},
        {0, 128, 0}};
    for (int[] at : cells) {
      out.append(names.call(world, "World", "getBlockLightValue_do", new Class<?>[] {i, i, i, boolean.class},
          at[0], at[1], at[2], true)).append(',');
      names.call(world, "World", "setLightValue", new Class<?>[] {sky, i, i, i, i}, block, at[0], at[1], at[2], 3);
      out.append(names.call(world, "World", "getSavedLightValue", new Class<?>[] {sky, i, i, i}, block, at[0],
          at[1], at[2])).append(',');
      names.call(world, "World", "setBlockMetadataWithNotify", new Class<?>[] {i, i, i, i}, at[0], at[1], at[2], 1);
      out.append((Boolean) names.call(world, "World", "setBlockMetadata", new Class<?>[] {i, i, i, i}, at[0], at[1],
          at[2], 1) ? 1 : 0).append(' ');
    }
    Object cache = names.create("ChunkCache", world, 0, 0, 0, 1, 127, 1);
    for (int y : new int[] {-1, 128})
      out.append(names.call(cache, "ChunkCache", "getBlockMetadata", new Class<?>[] {i, i, i}, 0, y, 0));
    Class<?> d = double.class, box = names.type("AxisAlignedBB");
    for (double y : new double[] {-4D, 130D})
      out.append(' ').append(names.call(world, "World", "getIsAnyLiquid", new Class<?>[] {box}, names.call(null,
          "AxisAlignedBB", "getBoundingBox", new Class<?>[] {d, d, d, d, d, d}, 0D, y, 0D, 1D, y + 2D, 1D)));
    names.call(names.get(null, "Block", "sand"), "BlockSand", "tryToFall", new Class<?>[] {type, i, i, i}, world, 0,
        -1, 0);
    int[] torch = {0, 126, 0};
    names.call(world, "World", "setBlock", new Class<?>[] {i, i, i, i}, torch[0], torch[1] - 1, torch[2], 1);
    names.call(world, "World", "setBlock", new Class<?>[] {i, i, i, i}, torch[0], torch[1], torch[2], 50);
    names.call(world, "World", "setBlockMetadata", new Class<?>[] {i, i, i, i}, torch[0], torch[1], torch[2], 0);
    names.call(names.get(null, "Block", "torchWood"), "BlockTorch", "updateTick",
        new Class<?>[] {type, i, i, i, Random.class}, world, torch[0], torch[1], torch[2], new Random(1L));
    return out + " torch=" + names.call(world, "World", "getBlockMetadata", new Class<?>[] {i, i, i}, torch[0],
        torch[1], torch[2]);
  }

  static final class Exit extends SecurityException {
    private static final long serialVersionUID = 1L;
  }

  /** Refuses the exit that MinecraftServer.run ends with. */
  static final class NoExit extends SecurityManager {
    @Override
    public void checkPermission(Permission permission) {
    }

    @Override
    public void checkExit(int status) {
      throw new Exit();
    }
  }

  /**
   * One life of a second server. It stops after {@code stopMillis}; with 0 it stops when lighting runs
   * after the log line {@code stopLine}, or, with no line either, when it says that it cannot keep up.
   */
  private String run(String address, int port, String stopLine, long stopMillis) throws IOException {
    Files.write(new File("server.properties").toPath(), ("level-name=part-world\nlevel-seed=5\nonline-mode=false\n"
        + "allow-nether=false\nserver-ip=" + address + "\nserver-port=" + port + "\n")
        .getBytes(StandardCharsets.UTF_8));
    if (stopLine != null)
      alphaLevel();
    LockstepRandom.restart(); // its worlds are the first two of a server again
    Object other = names.create(SERVER);
    names.create("PlayerListBox", other); // the window's list of players, asked at each tick
    InputStream input = System.in;
    LockstepOwnStart log = LockstepOwnStart.listen();
    Handler watch = watch(other, stopLine);
    Logger.getLogger("Minecraft").addHandler(watch);
    if (stopMillis > 0L)
      stopLater(other, stopMillis);
    else if (stopLine == null)
      stall(other);
    SecurityManager guard = System.getSecurityManager();
    boolean exit = false;
    try {
      System.setIn(new ByteArrayInputStream(new byte[0]));
      System.setSecurityManager(new NoExit());
      ((Runnable) other).run();
    } catch (Exit asked) {
      exit = true;
    } finally {
      System.setSecurityManager(guard);
      System.setIn(input);
      Logger.getLogger("Minecraft").removeHandler(watch);
      close(names.get(other, SERVER, "networkServer"));
    }
    String lines = String.join("|", log.lines()).replace(' ', '_').replaceAll(":[0-9]{2,5}(?=\\||$)", ":PORT");
    return "exit=" + (exit ? 1 : 0) + " stopped=" + names.get(other, SERVER, "serverStopped") + " " + lines;
  }

  private void stop(Object other) {
    names.call(other, SERVER, "initiateShutdown", LockstepParts.NONE);
  }

  private void stopLater(Object other, long millis) {
    Thread stopper = new Thread(() -> {
      LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(millis));
      stop(other);
    }, "lockstep-part-stopper");
    stopper.setDaemon(true);
    stopper.start();
  }

  private Handler watch(Object other, String stopLine) {
    return new Handler() {
      @Override
      public void publish(LogRecord record) {
        if (record.getMessage().startsWith("Can't keep up!"))
          stop(other);
        if (record.getMessage().equals(stopLine))
          stopInLighting(other);
      }

      @Override
      public void flush() {
      }

      @Override
      public void close() {
      }
    };
  }

  /** The stop comes while the start region's light is worked out: on the 50th cell the light changes. */
  private void stopInLighting(Object other) {
    int[] changed = {0};
    Class<?> access = names.type("IWorldAccess");
    ClassLoader loader = access.getClassLoader();
    Object listener = Proxy.newProxyInstance(loader, new Class<?>[] {access}, (proxy, method, at) -> {
      if (at != null && at.length == 3 && at[0] instanceof Integer && ++changed[0] == 50)
        stop(other);
      return method.getName().equals("equals") ? Boolean.valueOf(proxy == at[0]) : null;
    });
    Object first = ((Object[]) names.get(other, SERVER, "worldMngr"))[0];
    names.call(first, "World", "addWorldAccess", new Class<?>[] {access}, listener);
  }

  /** One tick of the server takes more than two seconds. */
  private void stall(Object other) {
    boolean[] stalled = {false};
    Class<?> box = names.type("IUpdatePlayerListBox");
    Object slow = Proxy.newProxyInstance(box.getClassLoader(), new Class<?>[] {box}, (proxy, method, at) -> {
      if (!stalled[0])
        LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(2200));
      stalled[0] = true;
      return null;
    });
    names.call(other, SERVER, "func_6022_a", new Class<?>[] {box}, slow);
  }

  /** The level file of an Alpha world: it has no version, so the server converts the world first. */
  private static void alphaLevel() throws IOException {
    File level = new File("part-world", "level.dat");
    Files.createDirectories(level.getParentFile().toPath());
    try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(level.toPath())))) {
      out.writeByte(10);
      out.writeUTF("");
      out.writeByte(10);
      out.writeUTF("Data");
      out.writeByte(4);
      out.writeUTF("RandomSeed");
      out.writeLong(5L);
      out.writeByte(3);
      out.writeUTF("SpawnY");
      out.writeInt(64);
      out.writeShort(0); // the ends of Data and of the root
    }
  }

  /** The accept thread of a server that did open its port ends with it. */
  private void close(Object listener) throws IOException {
    if (listener == null)
      return;
    names.set(listener, "NetworkListenThread", "field_973_b", false);
    ((ServerSocket) names.get(listener, "NetworkListenThread", "serverSocket")).close();
  }
}
