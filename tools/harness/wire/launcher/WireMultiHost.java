import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Single-JVM dual-client host for 2-client wire sessions. Loads {@code C1} ({@code WirePlayer1})
 * and {@code C2} ({@code WirePlayer2}) inside two isolated {@link WireLauncher} class loaders so
 * static Mojang client state never collides while keeping total concurrent game JVMs at two
 * (one server + one dual-client host). Drives both clients in fixed {@code C1 -> C2} per-tick
 * lock-step order against {@link WireTickClient}.
 */
public final class WireMultiHost {
  private final Peer c1;
  private final Peer c2;
  private final WireTickClient tick;
  private final List<String> c1State = new ArrayList<>();
  private final List<String> c2State = new ArrayList<>();
  private boolean c2Connected;

  private WireMultiHost(Peer c1, Peer c2, WireTickClient tick) {
    this.c1 = c1;
    this.c2 = c2;
    this.tick = tick;
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 7) {
      throw new IllegalArgumentException(
          "usage: WireMultiHost CLASSPATH SESSION_CLASS HOST PORT STEP_PORT STATE_C1 STATE_C2");
    }
    String cp = arguments[0];
    String sessionClass = arguments[1];
    String host = arguments[2];
    int port = Integer.parseInt(arguments[3]);
    int stepPort = Integer.parseInt(arguments[4]);
    Path stateC1 = Paths.get(arguments[5]).toAbsolutePath().normalize();
    Path stateC2 = Paths.get(arguments[6]).toAbsolutePath().normalize();
    Files.createDirectories(stateC1.getParent());
    Files.createDirectories(stateC2.getParent());

    ClassLoader loader1 = openPeerLoader(cp);
    ClassLoader loader2 = openPeerLoader(cp);
    try (WireTickClient tick = WireTickClient.connect(stepPort)) {
      Peer p1 = new Peer(loader1, sessionClass);
      Peer p2 = new Peer(loader2, sessionClass);
      WireMultiHost hostApp = new WireMultiHost(p1, p2, tick);
      try {
        hostApp.run(host, port);
      } catch (Exception error) {
        hostApp.c1State.add("stage.error " + error.getMessage());
        hostApp.c2State.add("stage.error " + error.getMessage());
        writeLines(stateC1, hostApp.c1State);
        writeLines(stateC2, hostApp.c2State);
        throw error;
      }
      writeLines(stateC1, hostApp.c1State);
      writeLines(stateC2, hostApp.c2State);
    }
    System.exit(0);
  }

  private void run(String host, int port) throws Exception {
    // Stage 1: Join C1, then join C2, wait for mutual spawn, tick out C2 60-tick join invuln.
    c1.connect("WirePlayer1", host, port, tick.isLockstep());
    tick.accept(0);
    c1.sendHandshake();
    await("c1-ready", 400, true, false, c1::ready);

    c2.connect("WirePlayer2", host, port, tick.isLockstep());
    c2Connected = true;
    tick.accept(1);
    c2.sendHandshake();
    await("c2-ready+peers", 400, true, true,
        () -> c2.ready() && c1.seesPeer("WirePlayer2") && c2.seesPeer("WirePlayer1"));
    stepBoth(65);
    c1State.add(c1.summary("stage.01_join_see_peer", "WirePlayer2"));
    c2State.add(c2.summary("stage.01_join_see_peer", "WirePlayer1"));

    // Stage 2: Peer movement (C1 walks east, settles; C2 walks west, settles).
    c1.setWalk(-90.0F, true);
    stepBoth(5);
    c1.setWalk(-90.0F, false);
    stepBoth(12);
    c2.setWalk(90.0F, true);
    stepBoth(5);
    c2.setWalk(90.0F, false);
    stepBoth(12);
    c1State.add(c1.summary("stage.02_peer_move", "WirePlayer2"));
    c2State.add(c2.summary("stage.02_peer_move", "WirePlayer1"));

    // Stage 3: PvP hit (C1 equips Stone Sword, hits C2, knockback + hurt settle).
    c1.equipSlot(3);
    stepBoth(3);
    c1.hitPeer("WirePlayer2");
    stepBoth(24);
    if (c2.health() >= 20) {
      throw new IllegalStateException("C2 health did not drop after PvP hit: " + c2.health());
    }
    c1State.add(c1.summary("stage.03_pvp_hit", "WirePlayer2"));
    c2State.add(c2.summary("stage.03_pvp_hit", "WirePlayer1"));

    // Stage 4: Cooperative block dig (C1), pickup + Cobblestone place (C2).
    c1.equipSlot(0);
    stepBoth(3);
    c1.aim(180.0F, 35.0F);
    stepBoth(3);
    c1.setDig(true);
    for (int i = 0; i < 15 && c1.blockAt(8, 70, 6) == 3; i++) {
      stepBoth(1);
    }
    c1.setDig(false);
    stepBoth(1);
    await("dirt-broken", 60, true, true, () -> c1.blockAt(8, 70, 6) == 0 && c1.hasDroppedItem()
        && c2.blockAt(8, 70, 6) == 0 && c2.hasDroppedItem());
    c1.setWalk(0.0F, true);
    stepBoth(6);
    c1.setWalk(0.0F, false);
    stepBoth(12);

    c2.setWalk(180.0F, true);
    for (int i = 0; i < 35 && c2.posZ() > 6.8D; i++) {
      stepBoth(1);
    }
    c2.setWalk(180.0F, false);
    stepBoth(6);
    c2.setWalk(90.0F, true);
    for (int i = 0; i < 40 && c2.posX() > 8.6D; i++) {
      stepBoth(1);
    }
    c2.setWalk(90.0F, false);
    stepBoth(6);
    await("dirt-collected", 40, true, true, () -> c2.countItem(3) >= 1);
    c2.setWalk(-90.0F, true);
    stepBoth(6);
    c2.setWalk(-90.0F, false);
    stepBoth(12);

    c2.equipSlot(1);
    stepBoth(3);
    c2.placeCobble(8, 69, 6, 1);
    await("cobble-placed", 40, true, true, () -> c1.blockAt(8, 70, 6) == 4
        && c2.blockAt(8, 70, 6) == 4 && c2.slotCount(1) == 7);
    stepBoth(2);
    c1State.add(c1.summary("stage.04_block_coop", "WirePlayer2"));
    c2State.add(c2.summary("stage.04_block_coop", "WirePlayer1"));

    // Stage 5: C2 quits as GuiIngameMenu does, its 2 s close timer runs while C1 keeps playing
    // and observes the peer despawn; then C1 quits the same way.
    c1.assertHeadless();
    c2.assertHeadless();
    c2.sendQuit();
    for (int i = 0; i < WireTickClient.CLOSE_TIMER_TICKS; i++) {
      stepOnce(true, false);
    }
    c2.closeTimer();
    await("c2-despawned", 30, true, false, () -> c1.peerGone("WirePlayer2"));
    tick.drop(1);
    c2Connected = false;
    c2State.add("stage.05_logout clean=true headless=true");
    c1State.add("stage.05_logout peerDespawned=true clean=true headless=true");

    c1.sendQuit();
    for (int i = 0; i < WireTickClient.CLOSE_TIMER_TICKS; i++) {
      stepOnce(false, false);
    }
    c1.closeTimer();
    stepOnce(false, false);
    stepOnce(false, false);
    tick.drop(0);
  }

  private void stepBoth(int count) throws Exception {
    for (int i = 0; i < count; i++) {
      stepOnce(true, true);
    }
  }

  /**
   * One round: the active clients tick (C1 then C2), every connected client reports what its
   * writer has put on the socket, the server ticks, and the active clients wait for what the
   * server's writers put on the socket. A client that has quit no longer ticks or reads.
   */
  private void stepOnce(boolean c1Active, boolean c2Active) throws Exception {
    if (c1Active) {
      c1.tickOne();
    }
    if (c2Active) {
      c2.tickOne();
    }
    long s1 = c1.delivered();
    long s2 = c2Connected ? c2.delivered() : -1L;
    long[] r = tick.step(s1, s2);
    if (tick.isLockstep() && c1Active) {
      c1.receive(r[0]);
    }
    if (tick.isLockstep() && c2Active) {
      c2.receive(r[1]);
    }
  }

  private void await(String label, int maxTicks, boolean c1Active, boolean c2Active,
      Check condition) throws Exception {
    for (int i = 0; i < maxTicks; i++) {
      if (condition.ok()) {
        return;
      }
      stepOnce(c1Active, c2Active);
    }
    if (!condition.ok()) {
      throw new IllegalStateException("multi-client timed out waiting for " + label);
    }
  }

  private static ClassLoader openPeerLoader(String cp) throws Exception {
    if (Boolean.getBoolean("wire.prerewritten")) {
      String[] entries = cp.split(File.pathSeparator);
      URL[] urls = new URL[entries.length];
      for (int i = 0; i < entries.length; i++) {
        urls[i] = Paths.get(entries[i]).toUri().toURL();
      }
      return new URLClassLoader(urls, ClassLoader.getSystemClassLoader().getParent());
    }
    Class<?> launcher = Class.forName("WireLauncher");
    return (ClassLoader) launcher.getMethod("open", String.class).invoke(null, cp);
  }

  private static void writeLines(Path path, List<String> lines) throws Exception {
    StringBuilder out = new StringBuilder();
    for (String line : lines) {
      out.append(line).append('\n');
    }
    Files.write(path, out.toString().getBytes(StandardCharsets.UTF_8));
  }

  @FunctionalInterface
  private interface Check {
    boolean ok() throws Exception;
  }

  private static final class Peer {
    private final Class<?> type;
    private Object instance;

    Peer(ClassLoader loader, String className) throws Exception {
      this.type = loader.loadClass(className);
    }

    void connect(String username, String host, int port, boolean lockstep) throws Exception {
      Method m = type.getMethod("open", String.class, String.class, int.class, boolean.class);
      this.instance = m.invoke(null, username, host, port, lockstep);
    }

    void sendHandshake() throws Exception {
      call("sendHandshake");
    }

    void tickOne() throws Exception {
      call("tickOne");
    }

    long delivered() throws Exception {
      return (Long) call("delivered");
    }

    void receive(long expectedS2c) throws Exception {
      type.getMethod("receive", long.class).invoke(instance, expectedS2c);
    }

    boolean ready() throws Exception {
      return (Boolean) call("ready");
    }

    boolean seesPeer(String peerName) throws Exception {
      return (Boolean) type.getMethod("seesPeer", String.class).invoke(instance, peerName);
    }

    boolean peerGone(String peerName) throws Exception {
      return (Boolean) type.getMethod("peerGone", String.class).invoke(instance, peerName);
    }

    void setWalk(float yaw, boolean forward) throws Exception {
      type.getMethod("setWalk", float.class, boolean.class).invoke(instance, yaw, forward);
    }

    void aim(float yaw, float pitch) throws Exception {
      type.getMethod("aim", float.class, float.class).invoke(instance, yaw, pitch);
    }

    void equipSlot(int slot) throws Exception {
      type.getMethod("equipSlot", int.class).invoke(instance, slot);
    }

    void hitPeer(String peerName) throws Exception {
      type.getMethod("hitPeer", String.class).invoke(instance, peerName);
    }

    int health() throws Exception {
      return (Integer) call("health");
    }

    void setDig(boolean active) throws Exception {
      type.getMethod("setDig", boolean.class).invoke(instance, active);
    }

    int blockAt(int x, int y, int z) throws Exception {
      return (Integer) type.getMethod("blockAt", int.class, int.class, int.class)
          .invoke(instance, x, y, z);
    }

    boolean hasDroppedItem() throws Exception {
      return (Boolean) call("hasDroppedItem");
    }

    double posX() throws Exception {
      return (Double) call("posX");
    }

    double posZ() throws Exception {
      return (Double) call("posZ");
    }

    int countItem(int itemId) throws Exception {
      return (Integer) type.getMethod("countItem", int.class).invoke(instance, itemId);
    }

    int slotCount(int slot) throws Exception {
      return (Integer) type.getMethod("slotCount", int.class).invoke(instance, slot);
    }

    void placeCobble(int x, int y, int z, int face) throws Exception {
      type.getMethod("placeCobble", int.class, int.class, int.class, int.class)
          .invoke(instance, x, y, z, face);
    }

    void assertHeadless() throws Exception {
      call("assertHeadless");
    }

    void sendQuit() throws Exception {
      call("sendQuit");
    }

    void closeTimer() throws Exception {
      call("closeTimer");
    }

    String summary(String stage, String peerName) throws Exception {
      return (String) type.getMethod("summary", String.class, String.class)
          .invoke(instance, stage, peerName);
    }

    private Object call(String name) throws Exception {
      return type.getMethod(name).invoke(instance);
    }
  }
}
