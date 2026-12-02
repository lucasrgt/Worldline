import java.time.Duration;
import java.util.Comparator;

/** A wire mutation pair has one 600-second execution budget across its two slot reservations. */
final class WireSensitivityRunner {
  private WireSensitivityRunner() {}

  public static void main(String[] args) throws Exception {
    try (var clock = new GameSlots.QueueClock()) {
      Thread watchdog = start(clock, Duration.ofSeconds(600));
      try {
        WireRunner.main(args);
      } finally {
        watchdog.interrupt();
        watchdog.join();
      }
    }
  }

  static Thread start(GameSlots.QueueClock clock, Duration limit) {
    return Thread.ofPlatform().daemon().name("wire sensitivity timeout").start(() -> {
      try {
        clock.awaitExpiry(limit.toNanos());
      } catch (InterruptedException finished) {
        return;
      }
      System.err.println("wire sensitivity exceeded its execution budget of " + limit.toSeconds() + "s");
      ProcessHandle.current().descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
          .forEach(ProcessHandle::destroyForcibly);
      Runtime.getRuntime().halt(124);
    });
  }
}
