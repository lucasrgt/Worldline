import java.io.File;

/**
 * Passive synchronous observation hook for {@code File.renameTo(File)} calls inside save handlers.
 * Passes through directly when un-armed so every other case keeps identical behavior.
 */
public final class SavesRenameProbe {
  public interface Observer {
    void onRename(File src, File dst, boolean ok);
  }

  private static Observer observer;

  private SavesRenameProbe() {
  }

  public static void arm(Observer next) {
    observer = next;
  }

  public static boolean renameTo(File src, File dst) {
    boolean ok = src.renameTo(dst);
    Observer obs = observer;
    if (obs != null) {
      obs.onRename(src, dst, ok);
    }
    return ok;
  }
}
