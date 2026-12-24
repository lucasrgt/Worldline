import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * What the game's own startServer writes to its log ({@code start server}). The time that a start took
 * and the percentages that depend on it are left out; every other line belongs to the trace.
 */
final class LockstepOwnStart extends Handler {
  private final List<String> lines = new ArrayList<>();

  static LockstepOwnStart listen() {
    LockstepOwnStart log = new LockstepOwnStart();
    Logger.getLogger("Minecraft").addHandler(log);
    return log;
  }

  /** The lines so far; the log is no longer listened to. */
  List<String> lines() {
    Logger.getLogger("Minecraft").removeHandler(this);
    return lines;
  }

  @Override
  public void publish(LogRecord record) {
    String text = record.getMessage();
    if (text.startsWith("Preparing spawn area: "))
      return;
    lines.add("log " + record.getLevel().getName() + " " + (text.startsWith("Done (")
        ? "Done" + text.substring(text.indexOf(')') + 1) : text));
  }

  @Override
  public void flush() {
  }

  @Override
  public void close() {
  }
}
