import java.util.List;

/** Names the frozen wire sessions and the launch options that select each one. */
final class WireSessions {
  /** Every official session that {@code verify --all} and {@code freeze --all} run, in order. */
  static final List<String> ALL = List.of("base", "multi", "rare", "rare-multi");

  private WireSessions() {
  }

  static String validate(String session) {
    if (!ALL.contains(session)) {
      throw new IllegalArgumentException("unsupported --session: " + session);
    }
    return session;
  }

  static String of(boolean multi) {
    return multi ? "multi" : "base";
  }

  static boolean isMulti(String session) {
    return "multi".equals(session) || "rare-multi".equals(session);
  }

  static boolean isRare(String session) {
    return "rare".equals(session) || "rare-multi".equals(session);
  }

  /** The rare sessions seed their world-random owners by game; every other session keeps the defaults. */
  static List<String> seedOptions(String session, String game) {
    if (!isRare(session)) {
      return List.of();
    }
    return List.of("-Dwire.seeds=" + serverSeeds(session, game));
  }

  /** The six server seeds of a session: world, rand, dist, math, entity and container. */
  static String serverSeeds(String session, String game) {
    String rand = !isRare(session) ? "17320110701" : "1.2.5".equals(game) ? "17320110739" : "17320110725";
    return WireServerHandle.SEED + "," + rand + ",17320110702,17320110703,17320110704,17320110705";
  }
}
