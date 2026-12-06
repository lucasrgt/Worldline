import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Single-JVM host of the 16-client crowd session: sixteen official Beta 1.7.3 clients
 * ({@code WireCrowd01}..{@code WireCrowd16}), each in its own {@link WireLauncher} class loader,
 * stepped in index order against {@link WireTickClient} with one server tick per round. Stages:
 * sequential logins until each client sees the other fifteen, walking in two directions, eight
 * PvP hits in one tick, then the second half and the first half quitting together through
 * GuiIngameMenu's packet and the 2 s close timer. Writes one state file per client.
 */
public final class WireMultiCrowdHost {
  static final int CLIENTS = 16;
  private final WireMultiPeer.Peer[] peers = new WireMultiPeer.Peer[CLIENTS];
  private final boolean[] connected = new boolean[CLIENTS], active = new boolean[CLIENTS];
  private final List<List<String>> states = new ArrayList<>();
  private final WireTickClient tick;

  private WireMultiCrowdHost(WireTickClient tick) {
    this.tick = tick;
    for (int i = 0; i < CLIENTS; i++)
      states.add(new ArrayList<>());
  }

  static String name(int index) {
    return String.format(Locale.ROOT, "WireCrowd%02d", index + 1);
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 6)
      throw new IllegalArgumentException(
          "usage: WireMultiCrowdHost CLASSPATH SESSION_CLASS HOST PORT STEP_PORT STATE_DIR");
    Path stateDir = Paths.get(arguments[5]).toAbsolutePath().normalize();
    Files.createDirectories(stateDir);
    try (WireTickClient tick = WireTickClient.connect(Integer.parseInt(arguments[4]))) {
      WireMultiCrowdHost host = new WireMultiCrowdHost(tick);
      for (int i = 0; i < CLIENTS; i++)
        host.peers[i] = new WireMultiPeer.Peer(WireMultiPeer.openLoader(arguments[0]), arguments[1]);
      try {
        host.run(arguments[2], Integer.parseInt(arguments[3]));
      } catch (Exception error) {
        for (List<String> state : host.states)
          state.add("stage.error " + error.getMessage());
        throw error;
      } finally {
        for (int i = 0; i < CLIENTS; i++)
          WireMultiPeer.writeLines(stateDir.resolve("client-c" + (i + 1) + "-state.txt"), host.states.get(i));
      }
    }
    System.exit(0);
  }

  private void run(String host, int port) throws Exception {
    for (int i = 0; i < CLIENTS; i++) { // Stage 1: one login at a time, each waits for its world
      peers[i].connect(name(i), host, port, tick.isLockstep());
      connected[i] = active[i] = true;
      tick.accept(i);
      peers[i].sendHandshake();
      int joined = i;
      await("c" + (i + 1) + "-ready", 400, () -> peers[joined].ready());
    }
    await("all-see-all", 400, this::allSeeAll);
    step(65);
    record("stage.01_join_see_crowd");

    for (int i = 0; i < CLIENTS; i++) // Stage 2: even rows walk south, odd rows north, then back
      peers[i].setWalk(i / 4 % 2 == 0 ? 0.0F : 180.0F, true);
    step(5);
    for (int i = 0; i < CLIENTS; i++)
      peers[i].setWalk(0.0F, false);
    step(12);
    for (int i = 0; i < CLIENTS; i++)
      peers[i].setWalk(i / 4 % 2 == 0 ? 180.0F : 0.0F, true);
    step(5);
    for (int i = 0; i < CLIENTS; i++)
      peers[i].setWalk(0.0F, false);
    step(12);
    record("stage.02_crowd_move");

    for (int i = 0; i < CLIENTS; i += 2) // Stage 3: each even client hits its east neighbour
      peers[i].equipSlot(3);
    step(3);
    for (int i = 0; i < CLIENTS; i += 2)
      peers[i].hitPeer(name(i + 1));
    step(24);
    record("stage.03_crowd_pvp");

    quit(CLIENTS / 2, CLIENTS); // Stage 4: the second half quits in one tick, the first half sees it
    await("half-gone", 30, () -> {
      for (int i = CLIENTS / 2; i < CLIENTS; i++)
        if (!peers[0].peerGone(name(i)))
          return false;
      return true;
    });
    drop(CLIENTS / 2, CLIENTS);
    record("stage.04_half_quit");
    quit(0, CLIENTS / 2); // Stage 5: the rest quits
    step(2);
    drop(0, CLIENTS / 2);
    for (int i = 0; i < CLIENTS; i++)
      states.get(i).add("stage.05_logout clean=true headless=true");
  }

  /** Clients [from, to) quit in one tick; the others keep playing through the close timer. */
  private void quit(int from, int to) throws Exception {
    for (int i = from; i < to; i++) {
      peers[i].assertHeadless();
      peers[i].sendQuit();
      active[i] = false;
    }
    for (int t = 0; t < WireTickClient.CLOSE_TIMER_TICKS; t++)
      stepOnce();
    for (int i = from; i < to; i++)
      peers[i].closeTimer();
  }

  private void drop(int from, int to) throws Exception {
    for (int i = from; i < to; i++) {
      tick.drop(i);
      connected[i] = false;
    }
  }

  private boolean allSeeAll() throws Exception {
    for (int i = 0; i < CLIENTS; i++)
      for (int j = 0; j < CLIENTS; j++)
        if (i != j && !peers[i].seesPeer(name(j)))
          return false;
    return true;
  }

  private void record(String stage) throws Exception {
    for (int i = 0; i < CLIENTS; i++) {
      if (!active[i])
        continue;
      int seen = 0;
      for (int j = 0; j < CLIENTS; j++)
        if (j != i && peers[i].seesPeer(name(j)) && !peers[i].peerGone(name(j)))
          seen++;
      states.get(i).add(String.format(Locale.ROOT, "%s pos=(%.2f,%.2f) health=%d seen=%d", stage,
          peers[i].posX(), peers[i].posZ(), peers[i].health(), seen));
    }
  }

  private void await(String label, int maxTicks, WireMultiPeer.Check condition) throws Exception {
    for (int i = 0; i < maxTicks && !condition.ok(); i++)
      stepOnce();
    if (!condition.ok())
      throw new IllegalStateException("crowd timed out waiting for " + label);
  }

  private void step(int count) throws Exception {
    for (int i = 0; i < count; i++)
      stepOnce();
  }

  /** Every active client ticks in index order, the server ticks, each active client reads. */
  private void stepOnce() throws Exception {
    long[] sent = new long[CLIENTS];
    for (int i = 0; i < CLIENTS; i++) {
      if (active[i])
        peers[i].tickOne();
    }
    for (int i = 0; i < CLIENTS; i++)
      sent[i] = connected[i] ? peers[i].delivered() : -1L;
    long[] received = tick.step(sent);
    if (!tick.isLockstep())
      return;
    for (int i = 0; i < CLIENTS; i++)
      if (active[i])
        peers[i].receive(received[i]);
  }
}
