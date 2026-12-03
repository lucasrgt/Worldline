package net.minecraft.src;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * The second client of a connect-mode script: the wire oracle's 2-client peer
 * ({@code OfficialClientMultiSession}), the untouched official client JAR with the wire headless
 * boundaries, in its own WireLauncher class loader inside the twin's JVM, so its static game state
 * never meets the recorded client's and a client and server pair stays two game processes. It is
 * the same official client in both twins. Its packets go through its own WireNetCounter and the
 * same barrier (slot 1). Opening it reseeds the JVM-wide {@code Math.random()} with the wire
 * client's seed, as the wire oracle does; the {@code math=} field shows that draw order.
 *
 * <p>{@code -Dclientstep.peer=LAUNCHER_DIR|CLASSPATH} names the wire launcher classes and the peer's
 * class path.
 */
final class ClientstepPeer {
  private final Class<?> type;
  private final Object session;

  ClientstepPeer(String name, int port) {
    String[] spec = System.getProperty("clientstep.peer", "").split("\\|");
    ClientstepScript.require(spec.length == 2, "the peer needs -Dclientstep.peer=LAUNCHER|CLASSPATH");
    try {
      ClassLoader parent = ClassLoader.getSystemClassLoader().getParent();
      ClassLoader loader;
      if ("-".equals(spec[0])) {
        String[] parts = spec[1].split(File.pathSeparator);
        URL[] urls = new URL[parts.length];
        for (int i = 0; i < parts.length; i++) {
          urls[i] = Paths.get(parts[i]).toUri().toURL();
        }
        loader = new URLClassLoader(urls, parent);
      } else {
        URLClassLoader host = new URLClassLoader(new URL[] {Paths.get(spec[0]).toUri().toURL()},
            parent);
        loader = (ClassLoader) ClientstepWire.call(null, host.loadClass("WireLauncher"), "open",
            new Class<?>[] {String.class}, spec[1]);
      }
      String cls = "1.2.5".equals(System.getProperty("clientstep.game"))
          ? "OfficialClient125MultiSession" : "OfficialClientMultiSession";
      type = loader.loadClass(cls);
    } catch (java.io.IOException | ClassNotFoundException error) {
      throw new IllegalStateException("cannot load the peer client", error);
    }
    session = ClientstepWire.call(null, type, "open", new Class<?>[] {String.class, String.class, int.class,
        boolean.class}, name, "127.0.0.1", port, true);
  }

  void handshake() {
    call("sendHandshake");
  }

  /** The peer's tick: runTick, or GuiConnecting's packet pump before its world exists. */
  void tick() {
    call("tickOne");
  }

  long delivered() {
    return (Long) call("delivered");
  }

  void receive(long count) {
    ClientstepWire.call(session, type, "receive", new Class<?>[] {long.class}, count);
  }

  /** {@code peer walk YAW on|off}, {@code aim YAW PITCH}, {@code dig on|off}, {@code slot N},
   * {@code hit NAME}, {@code place X Y Z FACE}; actions run at the peer's next input point. */
  String apply(String[] op) {
    switch (op[1]) {
      case "walk":
        ClientstepWire.call(session, type, "setWalk", new Class<?>[] {float.class, boolean.class},
            Float.parseFloat(op[2]), op[3].equals("on"));
        return "ok";
      case "aim":
        ClientstepWire.call(session, type, "aim", new Class<?>[] {float.class, float.class},
            Float.parseFloat(op[2]), Float.parseFloat(op[3]));
        return "ok";
      case "dig":
        ClientstepWire.call(session, type, "setDig", new Class<?>[] {boolean.class}, op[2].equals("on"));
        return "ok";
      case "slot":
        ClientstepWire.call(session, type, "equipSlot", new Class<?>[] {int.class}, Integer.parseInt(op[2]));
        return "ok";
      case "hit":
        ClientstepWire.call(session, type, "hitPeer", new Class<?>[] {String.class}, op[2]);
        return "ok";
      case "place":
        ClientstepWire.call(session, type, "placeCobble", new Class<?>[] {int.class, int.class, int.class,
            int.class}, Integer.parseInt(op[2]), Integer.parseInt(op[3]), Integer.parseInt(op[4]),
            Integer.parseInt(op[5]));
        return "ok";
      default:
        throw new IllegalArgumentException("unknown peer op " + op[1]);
    }
  }

  /** The peer's own view: position and health, for the {@code peer} line. */
  String summary() {
    try {
      return String.format(Locale.ROOT, "x=%s z=%s hp=%s", Long.toHexString(Double.doubleToRawLongBits(
          (Double) call("posX"))), Long.toHexString(Double.doubleToRawLongBits((Double) call("posZ"))),
          call("health"));
    } catch (NullPointerException beforeLogin) { // the peer has no player until its login packet
      return "x=- z=- hp=-";
    }
  }

  private Object call(String name) {
    return ClientstepWire.call(session, type, name, new Class<?>[0]);
  }
}
