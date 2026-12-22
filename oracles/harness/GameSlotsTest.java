import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Self-test of the host-wide game-JVM slots, in a private slot directory with N=2 and without
 * Minecraft: worker JVMs stand in for runs.
 *
 * <ul>
 *   <li>No deadlock: six runs of weight 2 (a server and its client, each starting two child processes
 *       on its reservation) and weight 1 start at once; all finish, and the slots in use never exceed 2.
 *   <li>Crash safety: a run that holds both slots is killed; a run of weight 2 then gets them at once.
 * </ul>
 */
public final class GameSlotsTest {
  private static final Path ROOT = Path.of("").toAbsolutePath().normalize();

  private GameSlotsTest() {
  }

  private static void pressureParsing() {
    String psi = "some avg10=33.66 avg60=21.63 avg300=21.40 total=1\nfull avg10=0.00 total=0\n";
    if (GameSlots.psiSomeAvg10(psi) != 33.66 || GameSlots.psiSomeAvg10("") != -1)
      throw new IllegalStateException("PSI some avg10 parsing is wrong");
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length == 3 && arguments[0].equals("worker")) {
      worker(Integer.parseInt(arguments[1]), Long.parseLong(arguments[2]));
      return;
    }
    if (arguments.length != 0)
      throw new IllegalArgumentException("no arguments expected");
    System.setProperty("worldline.psi.max", "0"); // the self-test must not wait for host load
    pressureParsing();
    lockstepCases();
    Path directory = ROOT.resolve(".worldline/game-slots-test");
    if (Files.exists(directory))
      SafeTreeDelete.delete(directory);
    Files.createDirectories(directory);
    noDeadlock(directory);
    crashFreesSlots(directory);
    SafeTreeDelete.delete(directory);
    System.out.println("  game slots self-test: passed");
  }

  private static void lockstepCases() {
    int[][] slotsAndCases = {{1, 1}, {2, 1}, {4, 2}, {8, 4}, {32, 4}};
    for (int[] pair : slotsAndCases)
      if (GameSlots.lockstepCases(null, pair[0]) != pair[1] || GameSlots.lockstepCases("3", pair[0]) != 3)
        throw new IllegalStateException("wrong number of lockstep cases for " + pair[0] + " slots");
    for (String raw : List.of("0", "5"))
      try {
        GameSlots.lockstepCases(raw, 8);
        throw new AssertionError("WORLDLINE_LOCKSTEP_PARALLEL=" + raw + " was accepted");
      } catch (IllegalStateException expected) { // 1 to 4 only
      }
  }

  private static void noDeadlock(Path directory) throws Exception {
    List<Process> runs = new ArrayList<>();
    for (int weight : new int[] {2, 1, 2, 1, 2, 1})
      runs.add(worker(directory, weight, 250));
    List<long[]> spans = new ArrayList<>();
    for (Process run : runs) {
      require(run.waitFor(60, TimeUnit.SECONDS), "a slot run never finished: deadlock");
      String output = new String(run.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      require(run.exitValue() == 0, "a slot run failed:\n" + output);
      String[] span = output.lines().filter(line -> line.startsWith("span ")).findFirst()
          .orElseThrow(() -> new IllegalStateException("no span in:\n" + output)).split(" ");
      spans.add(new long[] {Long.parseLong(span[1]), Long.parseLong(span[2]), Long.parseLong(span[3])});
    }
    for (long[] probe : spans) {
      long used = 0;
      for (long[] other : spans)
        if (other[1] <= probe[1] && probe[1] < other[2])
          used += other[0];
      require(used <= 2, "slots in use reached " + used + " of 2");
    }
  }

  private static void crashFreesSlots(Path directory) throws Exception {
    Process holder = worker(directory, 2, 60_000);
    String first = new String(holder.getInputStream().readNBytes(5), StandardCharsets.UTF_8);
    require(first.equals("held "), "the holder did not take its slots: " + first);
    holder.destroyForcibly();
    holder.waitFor(10, TimeUnit.SECONDS);
    long started = System.nanoTime();
    Process next = worker(directory, 2, 10);
    require(next.waitFor(30, TimeUnit.SECONDS) && next.exitValue() == 0, "slots of a killed run stayed taken");
    long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    require(millis < 20_000, "slots of a killed run came back only after " + millis + "ms");
  }

  private static Process worker(Path directory, int weight, long holdMillis) throws Exception {
    ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-Xmx64m", "-cp", System.getenv("WORLDLINE_HARNESS_CP"), "GameSlotsTest", "worker",
        Integer.toString(weight), Long.toString(holdMillis)).redirectErrorStream(true);
    builder.environment().put(GameSlots.ENV, "2");
    builder.environment().put(GameSlots.PSI_ENV, "0");
    builder.environment().put(GameSlots.DIR_ENV, directory.toString());
    return builder.start();
  }

  /** One run: reserves its weight, starts that many children on the reservation, holds, releases. */
  private static void worker(int weight, long holdMillis) throws Exception {
    GameSlots.Reservation slots = GameSlots.reserve(weight, "self-test run of weight " + weight);
    try {
      long start = System.currentTimeMillis();
      System.out.print("held ");
      System.out.flush();
      List<Process> children = new ArrayList<>();
      for (int child = 0; child < weight; child++)
        children.add(GameSlots.start(new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java")
            .toString(), "-version").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD),
            "self-test child"));
      for (Process child : children)
        require(child.waitFor(30, TimeUnit.SECONDS), "a self-test child hung");
      long rest = holdMillis - (System.currentTimeMillis() - start);
      while (rest > 0) {
        BoundedSleep.millis(Math.min(rest, 60_000));
        rest = holdMillis - (System.currentTimeMillis() - start);
      }
      System.out.println("\nspan " + weight + " " + start + " " + System.currentTimeMillis());
    } finally {
      slots.close();
    }
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
