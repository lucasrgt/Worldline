import java.util.List;

/**
 * The real-time properties and the ablation that proves each one: a deliberately wrong server (or
 * client) made by changing one constant of the official JAR with {@code RealtimePatch}. A patch site
 * is {@code owner.method[descriptor]:from=to[@occurrence]}; values end in L (long), D (double) or
 * nothing (int). Owners are the official obfuscated class names.
 */
final class RealtimeCatalog {
  /**
   * One property. {@code floor} is the smallest tolerance, the resolution of the measurement;
   * {@code side} is server (checked on a candidate server) or client (official client reference).
   */
  record Property(String id, String side, double floor, String ablation, String patch, String meaning) {
    boolean client() {
      return side.equals("client");
    }
  }

  static final String SERVER = "net/minecraft/server/MinecraftServer";

  static final List<Property> PROPERTIES = List.of(
      new Property("tick.interval.mean-ms", "server", 0.25, "tick-55ms",
          SERVER + ".run:50L=55L", "mean time between server ticks, from the observer's flushes"),
      new Property("tick.interval.stdev-ms", "server", 1.0, "loop-sleep-20ms",
          SERVER + ".run:1L=20L", "run-loop jitter: standard deviation of those intervals"),
      new Property("time-update.interval.mean-ms", "server", 5.0, "time-update-every-40",
          SERVER + ".h()V:20=40", "mean time between UpdateTime packets"),
      new Property("keepalive.count", "server", 0.5, "keepalive-every-tick",
          "ha.a()V:20=-1", "KeepAlive packets the observer receives in the session"),
      new Property("stall.500.debt-ticks", "server", 1.0, "catch-up-cap-100ms",
          SERVER + ".run:2000L=100L", "ticks never run after a 500 ms freeze"),
      new Property("stall.3000.debt-ticks", "server", 1.0, "catch-up-uncapped",
          SERVER + ".run:2000L=60000L", "ticks never run after a 3000 ms freeze (the 2000 ms catch-up cap)"),
      new Property("login.timeout-ms", "server", 100, "login-timeout-300",
          "ee.a()V:600=300", "connect to kick for a connection that never logs in"),
      new Property("read-timeout-ms", "server", 100, "read-timeout-20s",
          "jl.<init>:30000=20000", "last client byte to disconnect for a silent player"),
      new Property("kick.close-ms", "server", 100, "close-timer-500ms",
          "ox.run()V:2000L=500L", "kick packet to socket close"),
      new Property("chunks.flood.initial-ms", "server", 100, "chunk-warm-up-1000",
          "jl.<init>:50=1000", "login to the 49th view chunk while the client sends 200 moves per second"),
      new Property("chunks.flood.burst-max", "server", 1.0, "chunk-queue-16",
          "dl.a(Z)V:4=16", "most chunks in one flush while the client sends 200 moves per second"),
      new Property("peer.move.interval-ms", "server", 5.0, "player-tracking-every-4",
          "nl.a(Llq;)V:2=4@1", "mean time between movement packets of a walking player"),
      new Property("peer.teleport.first-ms", "server", 250, "teleport-resync-100",
          "ff.a(Ljava/util/List;)V:400=100", "spawn of a walking player to its first forced teleport"),
      new Property("stall.3000.peer-teleports", "server", 0.5, "relative-move-range-1024",
          "ff.a(Ljava/util/List;)V:128=1024 ff.a(Ljava/util/List;)V:-128=-1024",
          "teleports of the walker within 1 s after a 3000 ms freeze"),
      new Property("stall.3000.drain-ms", "server", 100, "one-packet-per-tick",
          "jl.b()V:100=0", "resume to the observer seeing the walker within one block again"),
      new Property("lag.corrections", "server", 0.5, "correct-every-move",
          "ha.a(Lfm;)V:0.0625D=-1.0D", "position corrections the walker receives, freezes included"),
      new Property("client.read-timeout-ms", "client", 100, "client-read-timeout-20s",
          "pf.<init>:30000=20000", "official client: silent server to closed socket"),
      new Property("client.close-ms", "client", 100, "client-close-500ms",
          "xh.run()V:2000L=500L", "official client: quit to closed socket"));

  private RealtimeCatalog() {
  }

  static Property property(String id) {
    for (Property property : PROPERTIES)
      if (property.id().equals(id))
        return property;
    throw new IllegalArgumentException("unknown real-time property " + id);
  }
}
