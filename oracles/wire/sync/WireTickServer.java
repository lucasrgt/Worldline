import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Deterministic per-tick barrier controller running inside the untouched official dedicated
 * server JVM (Beta 1.7.3 or Minecraft 1.2.5). Replaces wall-clock {@code System.currentTimeMillis}
 * pacing with explicit {@code ACCEPT}/{@code STEP}/{@code DROP}/{@code QUIT} RPCs over loopback
 * TCP so server ticks execute strictly lock-step with scripted client(s).
 */
public final class WireTickServer {
  private static final int MAX_SLOTS = 16;
  private final Object server;
  private final Method doTick;
  private final Method stopServer;
  private final Field listenField;
  private final Runnable afterTick;
  private final WireNetCounter[] slots = new WireNetCounter[MAX_SLOTS];
  private final Map<Object, Boolean> seenManagers = new IdentityHashMap<>();

  private WireTickServer(Object server, Method doTick, Method stopServer, Field listenField,
      Runnable afterTick) {
    this.server = server;
    this.doTick = doTick;
    this.stopServer = stopServer;
    this.listenField = listenField;
    this.afterTick = afterTick;
  }

  public static long[] parseSeeds(String text) {
    if (text == null) {
      return new long[] {17320110707L, 17320110701L, 17320110702L, 17320110703L, 17320110704L,
          17320110705L};
    }
    String[] part = text.split(",");
    if (part.length != 6) {
      throw new IllegalArgumentException("wire.seeds needs six values: " + text);
    }
    long[] values = new long[6];
    for (int i = 0; i < 6; i++) {
      values[i] = Long.parseLong(part[i].trim());
    }
    return values;
  }

  public static void run(String statInitClass, String initMethodName, String tickMethodName,
      String stopMethodName, int stepPort) throws Exception {
    run(statInitClass, initMethodName, tickMethodName, stopMethodName, stepPort, null, null);
  }

  public static void run(String statInitClass, String initMethodName, String tickMethodName,
      String stopMethodName, int stepPort, Consumer<Object> afterInit, Runnable afterTick)
      throws Exception {
    try (ServerSocket control = new ServerSocket(
        stepPort, 4, InetAddress.getByName("127.0.0.1"))) {
      Class<?> statClass = Class.forName(statInitClass);
      Method statInit = statClass.getDeclaredMethod(member("a", "func_27092_a"));
      statInit.setAccessible(true);
      statInit.invoke(null);

      Class<?> serverClass = Class.forName("net.minecraft.server.MinecraftServer");
      Object server = serverClass.getDeclaredConstructor().newInstance();
      Method init = serverClass.getDeclaredMethod(initMethodName);
      init.setAccessible(true);
      if (!Boolean.TRUE.equals(init.invoke(server))) {
        throw new IllegalStateException("official MinecraftServer startup returned false");
      }
      if (afterInit != null) {
        afterInit.accept(server);
      }
      Method tick = serverClass.getDeclaredMethod(tickMethodName);
      tick.setAccessible(true);
      Method stop = serverClass.getDeclaredMethod(stopMethodName);
      stop.setAccessible(true);
      Field listen = serverClass.getDeclaredField(member("c", "networkServer"));
      listen.setAccessible(true);

      WireTickServer controller = new WireTickServer(server, tick, stop, listen, afterTick);
      try {
        controller.serve(control);
      } finally {
        stop.invoke(server);
        if (afterTick != null) {
          afterTick.run();
        }
      }
    }
    System.exit(0);
  }

  private void serve(ServerSocket control) throws Exception {
    control.setSoTimeout(60_000);
    try (Socket conn = control.accept()) {
      conn.setTcpNoDelay(true);
      BufferedReader in = new BufferedReader(
          new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
      PrintWriter out = new PrintWriter(
          new OutputStreamWriter(conn.getOutputStream(), StandardCharsets.UTF_8), true);
      String line;
      while ((line = in.readLine()) != null) {
        String trimmed = line.trim();
        if (trimmed.isEmpty()) {
          continue;
        }
        if (line.startsWith("COMMAND ")) {
          handleCommand(line.substring("COMMAND ".length()));
          out.println("OK");
          continue;
        }
        String[] parts = trimmed.split("\\s+");
        String cmd = parts[0];
        if ("ACCEPT".equals(cmd) && parts.length == 2) {
          handleAccept(Integer.parseInt(parts[1]));
          out.println("OK");
        } else if ("STEP".equals(cmd)) {
          String reply = handleStep(parts);
          out.println(reply);
        } else if ("DROP".equals(cmd) && parts.length == 2) {
          int slot = Integer.parseInt(parts[1]);
          slots[slot] = null;
          // a dropped connection's writer is the game's again only through networkShutdown
          out.println("OK");
        } else if ("QUIT".equals(cmd)) {
          out.println("OK");
          break;
        } else {
          out.println("ERR unknown_command " + trimmed);
          throw new IllegalStateException("unknown WireTickServer command: " + trimmed);
        }
      }
    }
  }

  private static String member(String official, String mapped) {
    return Boolean.getBoolean("wire.mappedServer") ? mapped : official;
  }

  private void handleCommand(String text) throws Exception {
    String name = member("a", "addCommand");
    Method[] methods = server.getClass().getDeclaredMethods();
    for (int i = 0; i < methods.length; i++) {
      Method m = methods[i];
      Class<?>[] params = m.getParameterTypes();
      if (name.equals(m.getName()) && params.length == 2
          && params[0] == String.class && params[1].isInstance(server)) {
        m.setAccessible(true);
        m.invoke(server, text, server);
        return;
      }
    }
    throw new IllegalStateException("missing MinecraftServer command method " + name);
  }

  private void handleAccept(int slot) throws Exception {
    Object listenThread = listenField.get(server);
    Field pendingField = listenThread.getClass().getDeclaredField(member("g", "pendingConnections"));
    pendingField.setAccessible(true);
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
    while (System.nanoTime() < deadline) {
      List<?> pending = (List<?>) pendingField.get(listenThread);
      int size = pending.size();
      for (int i = 0; i < size; i++) {
        Object loginHandler;
        try {
          loginHandler = pending.get(i);
        } catch (IndexOutOfBoundsException retry) {
          break;
        }
        Field nmField = loginHandler.getClass().getDeclaredField(member("b", "netManager"));
        nmField.setAccessible(true);
        Object nm = nmField.get(loginHandler);
        if (nm != null && !seenManagers.containsKey(nm)) {
          WireNetCounter counter = WireNetCounter.attach(nm);
          seenManagers.put(nm, Boolean.TRUE);
          slots[slot] = counter;
          return;
        }
      }
      BoundedSleep.millis(1);
    }
    throw new IllegalStateException("timed out waiting for server accept for slot " + slot);
  }

  private String handleStep(String[] parts) throws Exception {
    int count = parts.length - 1;
    for (int i = 0; i < count; i++) {
      long expected = Long.parseLong(parts[i + 1]);
      if (expected >= 0 && slots[i] != null) {
        slots[i].awaitRead(expected, 30_000);
      }
    }
    for (WireNetCounter slot : slots) {
      if (slot != null) {
        slot.newTick();
      }
    }
    doTick.invoke(server);
    if (afterTick != null) {
      afterTick.run();
    }
    StringBuilder reply = new StringBuilder("OK");
    for (int i = 0; i < count; i++) {
      if (slots[i] != null) {
        slots[i].endTick();
        reply.append(' ').append(slots[i].delivered());
      } else {
        reply.append(" -1");
      }
    }
    for (int i = count; i < MAX_SLOTS; i++) {
      if (slots[i] != null) {
        slots[i].endTick();
      }
    }
    return reply.toString();
  }
}
