package net.minecraft.src;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.lwjgl.input.Keyboard;

/**
 * Connect mode ({@code world connect}): the client joins the official dedicated server
 * (ClientstepServer) over a loopback socket and every tick ends at the wire oracle's barrier.
 */
public final class ClientstepConnect {
  private static ClientstepConnect active;
  private final net.minecraft.client.Minecraft mc;
  private final int port;
  private final Object tick; // WireTickClient of the server's control port
  private final ClientstepNet net = new ClientstepNet();
  private final boolean keepStepping;
  private final Set<Integer> dropTicks = new HashSet<Integer>();
  private Object counter; // WireNetCounter of this client's NetworkManager
  /** A connection of {@link ClientstepPartNet}, which no server step drives. */
  static boolean aside;
  private Object activeManager;
  private ClientstepPeer peer;
  private int closing = -1; // ticks until this client's ThreadCloseConnection would fire
  private String dig = "";

  ClientstepConnect(net.minecraft.client.Minecraft mc, ClientstepScript script, int port,
      int stepPort) {
    this.mc = mc;
    this.port = port;
    boolean step = false;
    for (int t = 0; t <= script.ticks; t++) {
      for (String[] op : script.inputs(t)) {
        if ("fault".equals(op[0]) && op.length >= 2 && "connect".equals(op[1])) {
          step = true;
        }
        if ("server".equals(op[0]) && op.length >= 2 && "drop".equals(op[1])) {
          dropTicks.add(Integer.valueOf(t));
        }
      }
    }
    this.keepStepping = step;
    tick = ClientstepWire.call(null, ClientstepWire.type("WireTickClient"), "connect",
        new Class<?>[] {int.class}, stepPort);
  }

  /** Minecraft.startGame with a server address: {@code displayGuiScreen(new GuiConnecting(...))}. */
  void open() {
    active = this;
    mc.displayGuiScreen(new GuiConnecting(mc, "127.0.0.1", port));
    ClientstepScript.require(counter != null, "GuiConnecting opened no connection");
  }

  /** The rewritten end of {@code NetworkManager.<init>}: before anything is queued on it. */
  public static void created(Object manager) {
    if (aside) {
      return;
    }
    ClientstepConnect self = active;
    ClientstepScript.require(self != null && self.counter == null, "a second client NetworkManager");
    self.activeManager = manager;
    self.counter = ClientstepWire.call(null, ClientstepWire.type("WireNetCounter"), "attach",
        new Class<?>[] {Object.class}, manager);
    ClientstepWire.call(self.tick, "accept", new Class<?>[] {int.class}, 0);
    self.net.attach(manager);
  }

  public static void closeTimer(Thread timer) {
    ClientstepScript.require(active.closing < 0, "a second quit");
    active.closing = ClientstepWire.CLOSE_TIMER_TICKS;
  }

  public static void masterTimer(Thread timer) {
  }

  void before() {
    if (counter != null) {
      ClientstepWire.call(counter, "newTick", new Class<?>[0]);
    }
  }

  /** The barrier after tick N: the peer's tick, server tick N, the delivered packets read. */
  void after(int tickNumber) {
    net.tick();
    if (counter == null) {
      if (!keepStepping) {
        return;
      }
      if (peer != null) {
        peer.tick();
      }
      long theirs = peer == null ? -1L : peer.delivered();
      long[] reply = (long[]) ClientstepWire.call(tick, "step", new Class<?>[] {long[].class},
          (Object) new long[] {-1L, theirs});
      if (peer != null) {
        peer.receive(reply[1]);
      }
      return;
    }
    ClientstepWire.call(counter, "endTick", new Class<?>[0]);
    if (peer != null) {
      peer.tick();
    }
    long mine = (Long) ClientstepWire.call(counter, "delivered", new Class<?>[0]);
    long theirs = peer == null ? -1L : peer.delivered();
    long[] reply = (long[]) ClientstepWire.call(tick, "step", new Class<?>[] {long[].class},
        (Object) new long[] {mine, theirs});
    ClientstepWire.call(counter, "awaitRead", new Class<?>[] {long.class, long.class},
        reply[0], 30_000L);
    if (peer != null) {
      peer.receive(reply[1]);
    }
    if (dropTicks.contains(Integer.valueOf(tickNumber + 1))) {
      awaitTerminated(counter, 10_000L);
    }
    if (closing > 0 && --closing == 0) {
      ClientstepWire.call(counter, "closeTimer", new Class<?>[0]);
      dropConnection();
    } else if (closing < 0
        && (Boolean) ClientstepWire.call(counter, "isTerminated", new Class<?>[0])) {
      dropConnection();
    }
  }

  private void dropConnection() {
    ClientstepWire.call(tick, "drop", new Class<?>[] {int.class}, 0);
    Object oldManager = activeManager;
    counter = null;
    activeManager = null;
    closing = -1;
    if (keepStepping) {
      awaitNetworkThreadsExit(oldManager);
    }
  }

  private static void awaitTerminated(Object c, long timeoutMillis) {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
    while (System.nanoTime() < deadline) {
      if ((Boolean) ClientstepWire.call(c, "isTerminated", new Class<?>[0])) {
        return;
      }
      LockSupport.parkNanos(1_000_000L);
    }
    throw new IllegalStateException("timed out waiting for client network termination");
  }

  private static void awaitNetworkThreadsExit(Object manager) {
    if (manager != null) {
      Thread read = (Thread) ClientstepReflect.get(manager, NetworkManager.class,
          "@f:net/minecraft/src/NetworkManager:readThread");
      if (read != null) {
        try {
          read.join(3000L);
        } catch (InterruptedException ignored) {
          Thread.currentThread().interrupt();
        }
      }
    }
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3L);
    while (System.nanoTime() < deadline) {
      boolean alive = false;
      for (Thread thread : Thread.getAllStackTraces().keySet()) {
        String name = thread.getName();
        if ("Client read thread".equals(name) || "Client write thread".equals(name)) {
          alive = true;
          break;
        }
      }
      if (!alive) {
        return;
      }
      LockSupport.parkNanos(1_000_000L);
    }
  }

  String fault(String[] op) throws IOException {
    ClientstepScript.require(op.length >= 3, "fault connect needs mode");
    switch (op[2]) {
      case "reconnect":
        ClientstepScript.require(counter == null, "reconnect requires no active connection");
        mc.displayGuiScreen(new GuiConnecting(mc, "127.0.0.1", port));
        ClientstepScript.require(counter != null, "reconnect opened no connection");
        return "1";
      case "bad-port": {
        int closedPort;
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
          closedPort = probe.getLocalPort();
        }
        mc.displayGuiScreen(new GuiConnecting(mc, "127.0.0.1", closedPort));
        return "1";
      }
      case "bad-host":
        mc.displayGuiScreen(new GuiConnecting(mc, "[", port));
        return "1";
      case "bad-arg":
        mc.displayGuiScreen(new GuiConnecting(mc, "127.0.0.1", -1));
        return "1";
      case "timeout":
        ClientstepScript.require(activeManager != null, "timeout needs active connection");
        ClientstepReflect.set(activeManager, NetworkManager.class,
            "@f:net/minecraft/src/NetworkManager:timeSinceLastRead", Integer.valueOf(1200));
        return "1";
      case "overflow":
        ClientstepScript.require(activeManager != null, "overflow needs active connection");
        ClientstepReflect.set(activeManager, NetworkManager.class,
            "@f:net/minecraft/src/NetworkManager:sendQueueByteLength", Integer.valueOf(1048577));
        return "1";
      default:
        throw new IllegalArgumentException("unknown fault connect mode: " + op[2]);
    }
  }

  boolean mapped(long chunk) {
    return net.mapped.contains(chunk);
  }

  void close() {
    ClientstepWire.call(tick, "close", new Class<?>[0]);
  }

  /** Connect-mode ops; null when the op is not one of them. */
  String apply(String[] op) {
    String echo = "i " + String.join(" ", op);
    switch (op[0]) {
      case "server":
        return echo;
      case "type":
        String text = String.join(" ", java.util.Arrays.copyOfRange(op, 1, op.length));
        for (char character : text.toCharArray()) {
          ClientstepScript.require(Keyboard.worldlineType(character),
              "no key types '" + character + "'");
        }
        return echo;
      case "hold": // hold TICKS [PACKET]
        net.hold(Integer.parseInt(op[1]), op.length > 2 ? Integer.parseInt(op[2]) : -1);
        return echo;
      case "peer":
        return echo + " " + peer(op);
      default:
        return null;
    }
  }

  private String peer(String[] op) {
    if (op[1].equals("connect")) {
      ClientstepScript.require(peer == null, "the peer is already connected");
      peer = new ClientstepPeer(op[2], port);
      ClientstepWire.call(tick, "accept", new Class<?>[] {int.class}, 1);
      peer.handshake();
      return "connected";
    }
    ClientstepScript.require(peer != null, "no peer is playing");
    return peer.apply(op);
  }

  void observe(ClientstepObserver out, World world, EntityPlayerSP player, int radius)
      throws IOException {
    if (world != null) {
      for (Object value : world.loadedEntityList) {
        Entity entity = (Entity) value;
        if (entity != player && entity.getDistanceSqToEntity(player) <= (double) radius * radius) {
          out.line("ei " + entity.entityId + " " + entity.serverPosX + " " + entity.serverPosY
              + " " + entity.serverPosZ + " inc=" + increments(entity));
        }
      }
    }
    if (mc.playerController instanceof PlayerControllerMP) {
      Object c = mc.playerController;
      String value = "mp " + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentBlockX")
          + " " + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentBlockY") + " "
          + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentblockZ") + " damage="
          + ClientstepObserver.bits((Float) field(c,
              "@f:net/minecraft/src/PlayerControllerMP:curBlockDamageMP"))
          + " prev=" + ClientstepObserver.bits((Float) field(c,
              "@f:net/minecraft/src/PlayerControllerMP:prevBlockDamageMP"))
          + " step=" + ClientstepObserver.bits((Float) field(c,
              "@f:net/minecraft/src/PlayerControllerMP:field_9441_h"))
          + " delay=" + field(c, "@f:net/minecraft/src/PlayerControllerMP:blockHitDelay")
          + " hitting=" + ClientstepObserver.flag((Boolean) field(c,
              "@f:net/minecraft/src/PlayerControllerMP:isHittingBlock"))
          + " item=" + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentPlayerItem");
      if (!value.equals(dig)) {
        out.line(value);
      }
      dig = value;
    }
    if (peer != null) {
      out.line("peer " + peer.summary());
    }
    net.observe(out);
    net.mapped.clear();
  }

  private static String increments(Entity entity) {
    if (entity instanceof EntityLiving) {
      return String.valueOf(ClientstepReflect.get(entity, EntityLiving.class,
          "@f:net/minecraft/src/EntityLiving:newPosRotationIncrements"));
    }
    if (entity instanceof EntityMinecart) {
      return String.valueOf(ClientstepReflect.get(entity, EntityMinecart.class,
          "@f:net/minecraft/src/EntityMinecart:field_9415_k"));
    }
    if (entity instanceof EntityBoat) {
      return String.valueOf(ClientstepReflect.get(entity, EntityBoat.class,
          "@f:net/minecraft/src/EntityBoat:field_9394_d"));
    }
    return "-";
  }

  private static Object field(Object owner, String marker) {
    return ClientstepReflect.get(owner, PlayerControllerMP.class, marker);
  }
}
