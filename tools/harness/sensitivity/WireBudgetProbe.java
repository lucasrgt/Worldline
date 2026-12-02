import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Exercises the real wire watchdog and slot allocator in a private two-slot directory. */
final class WireBudgetProbe {
  public static void main(String[] args) throws Exception {
    if (args.length == 1 && args[0].equals("holder")) {
      try (var reservation = GameSlots.reserve(2, "budget control")) {
        System.out.println("ready");
        System.in.read();
      }
      return;
    }
    if (args.length == 1) {
      try (var clock = new GameSlots.QueueClock()) {
        Thread watchdog = WireSensitivityRunner.start(clock, Duration.ofMillis(600));
        try (var reservation = GameSlots.reserve(2, "budget replay")) {
          if (args[0].equals("overrun")) BoundedSleep.millis(5000);
          System.out.println("completed");
        } finally {
          watchdog.interrupt();
          watchdog.join();
        }
      }
      return;
    }
    if (!"2".equals(System.getenv(GameSlots.ENV)) || System.getenv(GameSlots.DIR_ENV) == null)
      throw new IllegalArgumentException("use a private slot directory with two slots");
    Process holder = launch("holder");
    try {
      if (!"ready".equals(holder.inputReader().readLine())) throw new AssertionError("holder did not start");
      Process queued = launch("queued");
      try {
        // The marker is printed only while another process owns both real file locks.
        if (!queued.inputReader().readLine().contains("waits for 2")) throw new AssertionError("no slot wait");
        if (queued.waitFor(1000, TimeUnit.MILLISECONDS)) throw new AssertionError("queue charged to execution");
        holder.getOutputStream().close();
        if (!queued.waitFor(15, TimeUnit.SECONDS) || queued.exitValue() != 0)
          throw new AssertionError("queued session did not finish");
      } finally {
        queued.destroyForcibly();
      }
    } finally {
      holder.destroyForcibly();
    }
    Process overrun = launch("overrun");
    try {
      if (!overrun.waitFor(8, TimeUnit.SECONDS) || overrun.exitValue() != 124)
        throw new AssertionError("active session escaped its execution deadline");
    } finally {
      overrun.destroyForcibly();
    }
    System.out.println("wire budget passed queued and active timeout controls");
  }

  private static Process launch(String mode) throws Exception {
    return new ProcessBuilder(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-Xmx64m", "-cp", System.getProperty("java.class.path"), "WireBudgetProbe", mode))
        .redirectErrorStream(true).start();
  }
}
