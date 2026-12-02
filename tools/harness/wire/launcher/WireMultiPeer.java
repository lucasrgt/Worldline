import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Isolated class-loader peer proxy and lockstep loop helpers shared by {@link WireMultiHost} and
 * {@link WireMultiRareHost}. Compiled at {@code --release 8}.
 */
final class WireMultiPeer {
  @FunctionalInterface
  interface Check {
    boolean ok() throws Exception;
  }

  final WireTickClient tick;
  final Peer c1;
  final Peer c2;
  boolean c2Connected;

  WireMultiPeer(Peer c1, Peer c2, WireTickClient tick) {
    this.c1 = c1;
    this.c2 = c2;
    this.tick = tick;
  }

  static ClassLoader openLoader(String cp) throws Exception {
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

  static void writeLines(Path path, List<String> lines) throws Exception {
    StringBuilder out = new StringBuilder();
    for (String line : lines) {
      out.append(line).append('\n');
    }
    Files.write(path, out.toString().getBytes(StandardCharsets.UTF_8));
  }

  void stepBoth(int count) throws Exception {
    for (int i = 0; i < count; i++) {
      stepOnce(true, true);
    }
  }

  void stepOnce(boolean c1Active, boolean c2Active) throws Exception {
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

  void await(String label, int maxTicks, boolean c1Active, boolean c2Active,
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

  static final class Peer {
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

    void chat(String msg) throws Exception {
      type.getMethod("chat", String.class).invoke(instance, msg);
    }

    void setSneak(boolean active) throws Exception {
      type.getMethod("setSneak", boolean.class).invoke(instance, active);
    }

    void clickBlock(int button, int x, int y, int z, int face) throws Exception {
      type.getMethod("clickBlock", int.class, int.class, int.class, int.class, int.class)
          .invoke(instance, button, x, y, z, face);
    }

    int windowId() throws Exception {
      return (Integer) call("windowId");
    }

    boolean screenOpen() throws Exception {
      return (Boolean) call("screenOpen");
    }

    void clickSlot(int wid, int slot, int btn) throws Exception {
      type.getMethod("clickSlot", int.class, int.class, int.class)
          .invoke(instance, wid, slot, btn);
    }

    void closeContainer() throws Exception {
      call("closeContainer");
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

    String rareSummary(String stage, String peerName) throws Exception {
      return (String) type.getMethod("rareSummary", String.class, String.class)
          .invoke(instance, stage, peerName);
    }

    Object call(String name) throws Exception {
      return type.getMethod(name).invoke(instance);
    }
  }
}
