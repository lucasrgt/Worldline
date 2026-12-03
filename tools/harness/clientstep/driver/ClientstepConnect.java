package net.minecraft.src;

import java.io.IOException;
import org.lwjgl.input.Keyboard;

/**
 * Connect mode ({@code world connect}): the client joins the official dedicated server
 * (ClientstepServer) over a loopback socket and every tick ends at the wire oracle's barrier.
 *
 * <p>Setup opens {@code GuiConnecting} as {@code Minecraft.startGame} does for a server address.
 * Its {@code ThreadConnectToServer} runs on the main thread inside the constructor (the rewriter
 * turns that {@code start()} into {@code run()}), so the socket is open and {@code Packet2Handshake}
 * queued before tick 1, as a loopback connect finishes before the next frame. The rewritten end of
 * {@code NetworkManager.<init>} calls {@link #created}: the connection's {@code WireNetCounter}
 * (which installs {@code WireWriterModel}, the writer thread's real schedule) is attached before
 * the handshake is queued, and the server attaches its own (ACCEPT). After each tick the client's
 * writer reports what reached the socket, the peer client ticks, the server runs one tick (STEP),
 * and the client waits until its reader thread has read every packet the server's writer
 * delivered; the next tick's {@code processReadPackets} handles them, as the real client does.
 */
public final class ClientstepConnect {
  private static ClientstepConnect active;
  private final net.minecraft.client.Minecraft mc;
  private final int port;
  private final Object tick; // WireTickClient of the server's control port
  private final ClientstepNet net = new ClientstepNet();
  private Object counter; // WireNetCounter of this client's NetworkManager
  private ClientstepPeer peer;
  private int closing = -1; // ticks until this client's ThreadCloseConnection would fire
  private String dig = "";

  ClientstepConnect(net.minecraft.client.Minecraft mc, int port, int stepPort) {
    this.mc = mc;
    this.port = port;
    tick = ClientstepWire.call(null, ClientstepWire.type("WireTickClient"), "connect", new Class<?>[] {int.class},
        stepPort);
  }

  /** Minecraft.startGame with a server address: {@code displayGuiScreen(new GuiConnecting(...))}. */
  void open() {
    active = this;
    mc.displayGuiScreen(new GuiConnecting(mc, "127.0.0.1", port));
    ClientstepScript.require(counter != null, "GuiConnecting opened no connection");
  }

  /** The rewritten end of {@code NetworkManager.<init>}: before anything is queued on it. */
  public static void created(Object manager) {
    ClientstepConnect self = active;
    ClientstepScript.require(self != null && self.counter == null, "a second client NetworkManager");
    self.counter = ClientstepWire.call(null, ClientstepWire.type("WireNetCounter"), "attach",
        new Class<?>[] {Object.class}, manager);
    ClientstepWire.call(self.tick, "accept", new Class<?>[] {int.class}, 0);
    self.net.attach(manager);
  }

  /**
   * The rewritten start of ThreadCloseConnection (NetworkManager.func_28142_c, the quit): its 2 s
   * sleep is 40 ticks of the barrier, then WireNetCounter.closeTimer does what its run() does
   * (wake the writer, networkShutdown), as the wire oracle's quit does.
   */
  public static void closeTimer(Thread timer) {
    ClientstepScript.require(active.closing < 0, "a second quit");
    active.closing = ClientstepWire.CLOSE_TIMER_TICKS;
  }

  /**
   * The rewritten start of NetworkMasterThread (networkShutdown): after 5 s it stops the reader and
   * writer threads if they are still alive. Both have ended by then (closed socket, released
   * writer), so it is not started.
   */
  public static void masterTimer(Thread timer) {
  }

  void before() {
    if (counter != null)
      ClientstepWire.call(counter, "newTick", new Class<?>[0]);
  }

  /** The barrier after tick N: the peer's tick, server tick N, the delivered packets read. */
  void after() {
    if (counter == null)
      return;
    ClientstepWire.call(counter, "endTick", new Class<?>[0]);
    if (peer != null)
      peer.tick();
    long mine = (Long) ClientstepWire.call(counter, "delivered", new Class<?>[0]);
    long theirs = peer == null ? -1L : peer.delivered();
    long[] reply = (long[]) ClientstepWire.call(tick, "step", new Class<?>[] {long[].class},
        (Object) new long[] {mine, theirs});
    ClientstepWire.call(counter, "awaitRead", new Class<?>[] {long.class, long.class}, reply[0], 30_000L);
    if (peer != null)
      peer.receive(reply[1]);
    if (closing > 0 && --closing == 0) {
      ClientstepWire.call(counter, "closeTimer", new Class<?>[0]);
      ClientstepWire.call(tick, "drop", new Class<?>[] {int.class}, 0);
      counter = null; // the server ticks on its own no more: the client has left
    } else if (closing < 0 && (Boolean) ClientstepWire.call(counter, "isTerminated", new Class<?>[0])) {
      ClientstepWire.call(tick, "drop", new Class<?>[] {int.class}, 0);
      counter = null; // server-initiated kick/disconnect: client is on GuiConnectFailed
    }
  }

  /**
   * True once per tick for a chunk a handled MapChunk packet wrote: its trace line is the whole
   * chunk ({@code c=}), not one {@code b} line per cell.
   */
  boolean mapped(long chunk) {
    return net.mapped.contains(chunk);
  }

  /** QUIT: the server stops (stopServer saves the world) and its process exits. */
  void close() {
    ClientstepWire.call(tick, "close", new Class<?>[0]);
  }

  /** Connect-mode ops; null when the op is not one of them. */
  String apply(String[] op) {
    String echo = "i " + String.join(" ", op);
    switch (op[0]) {
      case "server": // run by ClientstepServer before its tick of the same number
        return echo;
      case "type": // each character as the key a US layout types it with (Shift for capitals)
        String text = String.join(" ", java.util.Arrays.copyOfRange(op, 1, op.length));
        for (char character : text.toCharArray())
          ClientstepScript.require(Keyboard.worldlineType(character), "no key types '" + character + "'");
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
    return peer.apply(op); // the peer plays to the end: its own quit would start a real 2 s timer thread
  }

  /**
   * Connect-mode observation lines: per traced entity its last server position and pending
   * interpolation steps ({@code ei}), the PlayerControllerMP dig state, the peer, then the packets.
   */
  void observe(ClientstepObserver out, World world, EntityPlayerSP player, int radius) throws IOException {
    if (world != null)
      for (Object value : world.loadedEntityList) {
        Entity entity = (Entity) value;
        if (entity != player && entity.getDistanceSqToEntity(player) <= (double) radius * radius)
          out.line("ei " + entity.entityId + " " + entity.serverPosX + " " + entity.serverPosY + " "
              + entity.serverPosZ + " inc=" + increments(entity));
      }
    if (mc.playerController instanceof PlayerControllerMP) {
      Object c = mc.playerController;
      String value = "mp " + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentBlockX") + " "
          + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentBlockY") + " "
          + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentblockZ") + " damage="
          + ClientstepObserver.bits((Float) field(c, "@f:net/minecraft/src/PlayerControllerMP:curBlockDamageMP"))
          + " prev=" + ClientstepObserver.bits((Float) field(c,
              "@f:net/minecraft/src/PlayerControllerMP:prevBlockDamageMP"))
          + " step=" + ClientstepObserver.bits((Float) field(c,
              "@f:net/minecraft/src/PlayerControllerMP:field_9441_h"))
          + " delay=" + field(c, "@f:net/minecraft/src/PlayerControllerMP:blockHitDelay") + " hitting="
          + ClientstepObserver.flag((Boolean) field(c, "@f:net/minecraft/src/PlayerControllerMP:isHittingBlock"))
          + " item=" + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentPlayerItem");
      if (!value.equals(dig))
        out.line(value);
      dig = value;
    }
    if (peer != null)
      out.line("peer " + peer.summary());
    net.observe(out);
    net.mapped.clear();
  }

  /** The position steps left of the entity's interpolation towards its last server position. */
  private static String increments(Entity entity) {
    if (entity instanceof EntityLiving)
      return String.valueOf(ClientstepReflect.get(entity, EntityLiving.class,
          "@f:net/minecraft/src/EntityLiving:newPosRotationIncrements"));
    if (entity instanceof EntityMinecart)
      return String.valueOf(ClientstepReflect.get(entity, EntityMinecart.class,
          "@f:net/minecraft/src/EntityMinecart:field_9415_k"));
    if (entity instanceof EntityBoat)
      return String.valueOf(ClientstepReflect.get(entity, EntityBoat.class,
          "@f:net/minecraft/src/EntityBoat:field_9394_d"));
    return "-";
  }

  private static Object field(Object owner, String marker) {
    return ClientstepReflect.get(owner, PlayerControllerMP.class, marker);
  }
}
