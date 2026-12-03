package net.minecraft.src;

import java.io.IOException;
import org.lwjgl.input.Keyboard;

/**
 * Connect mode ({@code world connect}) for Minecraft 1.2.5: joins {@code ClientstepServer125} over
 * loopback with {@code WireNetCounter} / {@code WireTickClient} barrier synchronization and optional
 * {@code OfficialClient125MultiSession} peer.
 */
public final class ClientstepConnect {
  private static ClientstepConnect active;
  private final net.minecraft.client.Minecraft mc;
  private final int port;
  private final Object tick;
  private final ClientstepNet net = new ClientstepNet();
  private Object counter;
  private ClientstepPeer peer;
  private int closing = -1;
  private String dig = "";

  ClientstepConnect(net.minecraft.client.Minecraft mc, int port, int stepPort) {
    this.mc = mc;
    this.port = port;
    this.tick = ClientstepWire.call(null, ClientstepWire.type("WireTickClient"),
        "connect", new Class<?>[] {int.class}, Integer.valueOf(stepPort));
  }

  void open() {
    active = this;
    mc.displayGuiScreen(new GuiConnecting(mc, "127.0.0.1", port));
    ClientstepScript.require(counter != null, "GuiConnecting opened no connection");
  }

  /** Called from rewritten {@code NetworkManager.<init>} returns before any packet queues. */
  public static void created(Object manager) {
    ClientstepConnect self = active;
    ClientstepScript.require(self != null && self.counter == null, "a second client NetworkManager");
    self.counter = ClientstepWire.call(null, ClientstepWire.type("WireNetCounter"),
        "attach", new Class<?>[] {Object.class}, manager);
    ClientstepWire.call(self.tick, "accept", new Class<?>[] {int.class}, Integer.valueOf(0));
    self.net.attach(manager);
  }

  /** Called in place of {@code ThreadCloseConnection.start()}. */
  public static void closeTimer(Thread timer) {
    ClientstepScript.require(active.closing < 0, "a second quit");
    active.closing = ClientstepWire.CLOSE_TIMER_TICKS;
  }

  /** Called in place of {@code NetworkMasterThread.start()}. */
  public static void masterTimer(Thread timer) {
  }

  void before() {
    if (counter != null) {
      ClientstepWire.call(counter, "newTick", new Class<?>[0]);
    }
  }

  void after() {
    if (counter == null) {
      return;
    }
    ClientstepWire.call(counter, "endTick", new Class<?>[0]);
    if (peer != null) {
      peer.tick();
    }
    long mine = ((Long) ClientstepWire.call(counter, "delivered", new Class<?>[0])).longValue();
    long theirs = peer == null ? -1L : peer.delivered();
    long[] reply = (long[]) ClientstepWire.call(tick, "step",
        new Class<?>[] {long[].class}, (Object) new long[] {mine, theirs});
    ClientstepWire.call(counter, "awaitRead",
        new Class<?>[] {long.class, long.class}, Long.valueOf(reply[0]), Long.valueOf(30_000L));
    if (peer != null) {
      peer.receive(reply[1]);
    }
    if (closing > 0 && --closing == 0) {
      ClientstepWire.call(counter, "closeTimer", new Class<?>[0]);
      ClientstepWire.call(tick, "drop", new Class<?>[] {int.class}, Integer.valueOf(0));
      counter = null;
    } else if (closing < 0
        && ((Boolean) ClientstepWire.call(counter, "isTerminated", new Class<?>[0])).booleanValue()) {
      ClientstepWire.call(tick, "drop", new Class<?>[] {int.class}, Integer.valueOf(0));
      counter = null;
    }
  }

  boolean mapped(long chunk) {
    return net.mapped.contains(Long.valueOf(chunk));
  }

  void close() {
    ClientstepWire.call(tick, "close", new Class<?>[0]);
  }

  String apply(String[] op) {
    String echo = "i " + String.join(" ", op);
    switch (op[0]) {
      case "server":
        return echo;
      case "type":
        ClientstepGuiInputs.type(op);
        return echo;
      case "peer":
        return echo + " " + peer(op);
      default:
        return null;
    }
  }

  private String peer(String[] op) {
    if ("connect".equals(op[1])) {
      ClientstepScript.require(peer == null, "the peer is already connected");
      peer = new ClientstepPeer(op[2], port);
      ClientstepWire.call(tick, "accept", new Class<?>[] {int.class}, Integer.valueOf(1));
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
      String value = "mp "
          + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentBlockX") + " "
          + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentBlockY") + " "
          + field(c, "@f:net/minecraft/src/PlayerControllerMP:currentblockZ")
          + " damage=" + ClientstepObserver.bits(
              ((Float) field(c, "@f:net/minecraft/src/PlayerControllerMP:curBlockDamageMP")).floatValue())
          + " prev=" + ClientstepObserver.bits(
              ((Float) field(c, "@f:net/minecraft/src/PlayerControllerMP:prevBlockDamageMP")).floatValue())
          + " step=" + ClientstepObserver.bits(
              ((Float) field(c, "@f:net/minecraft/src/PlayerControllerMP:stepSoundTickCounter")).floatValue())
          + " delay=" + field(c, "@f:net/minecraft/src/PlayerControllerMP:blockHitDelay")
          + " hitting=" + ClientstepObserver.flag(
              ((Boolean) field(c, "@f:net/minecraft/src/PlayerControllerMP:isHittingBlock")).booleanValue())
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
    if (entity instanceof EntityOtherPlayerMP) {
      return String.valueOf(ClientstepReflect.get(entity, EntityOtherPlayerMP.class,
          "@f:net/minecraft/src/EntityOtherPlayerMP:otherPlayerMPPosRotationIncrements"));
    }
    if (entity instanceof EntityLiving) {
      return String.valueOf(ClientstepReflect.get(entity, EntityLiving.class,
          "@f:net/minecraft/src/EntityLiving:newPosRotationIncrements"));
    }
    if (entity instanceof EntityMinecart) {
      return String.valueOf(ClientstepReflect.get(entity, EntityMinecart.class,
          "@f:net/minecraft/src/EntityMinecart:turnProgress"));
    }
    if (entity instanceof EntityBoat) {
      return String.valueOf(ClientstepReflect.get(entity, EntityBoat.class,
          "@f:net/minecraft/src/EntityBoat:boatPosRotationIncrements"));
    }
    return "-";
  }

  private static Object field(Object owner, String marker) {
    return ClientstepReflect.get(owner, PlayerControllerMP.class, marker);
  }
}
