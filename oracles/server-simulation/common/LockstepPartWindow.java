import java.awt.Graphics;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import javax.swing.JComponent;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListModel;

/**
 * {@code @ TICK part NAME} (Beta 1.7.3) for the server's own window. Its parts are plain Swing components, so
 * they are made and used without a desktop; {@code window-start} runs the game's main method on a host that
 * says it has a desktop, with and without {@code nogui}.
 */
final class LockstepPartWindow {
  private static final String SERVER = LockstepPartNames.SERVER;
  private final LockstepPartNames names;
  private final Object server;

  LockstepPartWindow(LockstepPartNames names, Object server) {
    this.names = names;
    this.server = server;
  }

  /** The part's result, or null when this class has no such part. */
  String apply(String name) throws Exception {
    String line = name.startsWith("window-") ? play(name) : null;
    if (line != null)
      stopTimers();
    return line;
  }

  /** The memory graph's half-second timer would keep the process alive: every waiting Swing timer is stopped. */
  private static void stopTimers() throws ReflectiveOperationException {
    Class<?> type = Class.forName("javax.swing.TimerQueue");
    Method shared = type.getDeclaredMethod("sharedInstance");
    shared.setAccessible(true);
    Field queue = type.getDeclaredField("queue");
    queue.setAccessible(true);
    for (Object waiting : ((java.util.Collection<?>) queue.get(shared.invoke(null))).toArray()) {
      Method timer = waiting.getClass().getDeclaredMethod("getTimer");
      timer.setAccessible(true);
      ((javax.swing.Timer) timer.invoke(waiting)).stop();
    }
  }

  private String play(String name) throws Exception {
    switch (name) {
      case "window-log":
        return log();
      case "window-stats":
        return stats();
      case "window-players":
        return players();
      case "window-command":
        return command();
      case "window-close":
        return close();
      case "window-start":
        return start(new String[0]) + " " + start(new String[] {"gui"}) + " " + start(new String[] {"nogui"});
      default:
        return null;
    }
  }

  /** Each level once, one line with an error, then more lines than the window keeps. */
  private String log() {
    JTextArea area = new JTextArea();
    Handler handler = (Handler) names.create("GuiLogOutputHandler", area);
    for (Level level : new Level[] {Level.FINEST, Level.FINER, Level.FINE, Level.CONFIG, Level.INFO, Level.WARNING,
        Level.SEVERE})
      handler.publish(new LogRecord(level, "part"));
    LogRecord failed = new LogRecord(Level.SEVERE, "failed");
    Throwable thrown = new IllegalStateException("thrown");
    thrown.setStackTrace(new StackTraceElement[0]);
    failed.setThrown(thrown);
    handler.publish(failed);
    String first = area.getText().replaceAll("\\s+", "_");
    for (int line = 0; line < 1024; line++)
      handler.publish(new LogRecord(Level.INFO, "line " + line));
    return first + " kept=" + area.getLineCount() + " " + area.getText().substring(0, 13).replace(' ', '_');
  }

  /** The memory graph before its first reading and after it: the numbers are the host's, so only their count. */
  private String stats() {
    JComponent component = (JComponent) names.create("GuiStatsComponent");
    Graphics picture = new BufferedImage(256, 196, BufferedImage.TYPE_INT_RGB).createGraphics();
    component.paint(picture);
    int before = shown(component);
    names.call(component, "GuiStatsComponent", "updateStats", LockstepParts.NONE);
    component.paint(picture);
    picture.dispose();
    return "lines=" + before + "," + shown(component);
  }

  private int shown(Object component) {
    int count = 0;
    for (String line : (String[]) names.get(component, "GuiStatsComponent", "displayStrings"))
      count += line == null ? 0 : 1;
    return count;
  }

  /** The list of players is read again on every twentieth update. */
  private String players() {
    Object box = names.create("PlayerListBox", server);
    StringBuilder out = new StringBuilder("players=");
    for (int update = 0; update < 21; update++)
      names.call(box, "IUpdatePlayerListBox", "update", LockstepParts.NONE);
    ListModel<?> model = ((javax.swing.JList<?>) box).getModel();
    for (int index = 0; index < model.getSize(); index++)
      out.append(model.getElementAt(index)).append(',');
    ((List<?>) names.get(server, SERVER, "field_9010_p")).remove(box);
    return out.toString();
  }

  /** An empty line and a command, typed below the log. */
  private String command() {
    JTextField field = new JTextField();
    Object window = names.create("ServerGUI", server);
    java.awt.event.ActionListener listener = (java.awt.event.ActionListener) names.create("ServerGuiCommandListener",
        window, field);
    List<?> commands = (List<?>) names.get(server, SERVER, "commands");
    int waiting = commands.size();
    for (String text : new String[] {"  ", " say part "}) {
      field.setText(text);
      listener.actionPerformed(null);
    }
    int read = commands.size() - waiting;
    unlisten();
    return "read=" + read + " left=" + field.getText().length();
  }

  /** ServerGUI's constructor adds its log to the game's logger and its list to the server. */
  private void unlisten() {
    Logger logger = Logger.getLogger("Minecraft");
    for (Handler handler : logger.getHandlers())
      if (names.type("GuiLogOutputHandler").isInstance(handler))
        logger.removeHandler(handler);
    ((List<?>) names.get(server, SERVER, "field_9010_p")).removeIf(names.type("PlayerListBox")::isInstance);
  }

  /** The close button waits until the server has stopped, then ends the process. */
  private String close() {
    Object other = names.create(SERVER);
    Thread stopped = new Thread(() -> {
      LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(250));
      names.set(other, SERVER, "serverStopped", true);
    }, "lockstep-part-stopped");
    stopped.start();
    java.awt.event.WindowListener listener =
        (java.awt.event.WindowListener) names.create("ServerWindowAdapter", other);
    SecurityManager guard = System.getSecurityManager();
    System.setSecurityManager(new LockstepPartRuns.NoExit());
    try {
      listener.windowClosing(null);
      return "returned";
    } catch (LockstepPartRuns.Exit asked) {
      return "exit running=" + names.get(other, SERVER, "serverRunning");
    } finally {
      System.setSecurityManager(guard);
    }
  }

  /**
   * MinecraftServer.main on a host whose flag says that it has a desktop. The window itself cannot open here, and
   * the address is none, so the server that {@code nogui} starts ends at once.
   */
  private String start(String[] arguments) throws Exception {
    Files.write(Paths.get("server.properties"), ("level-name=part-world\nonline-mode=false\nserver-ip=[zz]\n"
        + "server-port=0\n").getBytes(StandardCharsets.UTF_8));
    GraphicsEnvironment.isHeadless();
    Field headless = GraphicsEnvironment.class.getDeclaredField("headless");
    headless.setAccessible(true);
    Object before = headless.get(null);
    LockstepOwnStart log = LockstepOwnStart.listen();
    SecurityManager guard = System.getSecurityManager();
    System.setSecurityManager(new LockstepPartRuns.NoExit());
    headless.set(null, Boolean.FALSE);
    String desktop = "none";
    try {
      try {
        names.type(SERVER).getMethod("main", String[].class).invoke(null, (Object) arguments);
      } catch (InvocationTargetException error) {
        if (!(error.getCause() instanceof LinkageError)) // this JVM was started without a toolkit for windows
          throw error;
        desktop = "window";
      }
      for (Thread thread : Thread.getAllStackTraces().keySet())
        if (thread.getName().equals("Server thread") && thread != Thread.currentThread())
          thread.join(20_000L);
    } finally {
      headless.set(null, before);
      System.setSecurityManager(guard);
      unlisten();
    }
    return (arguments.length == 0 ? "-" : arguments[0]) + "=" + desktop + ":"
        + String.join("|", log.lines()).replace(' ', '_');
  }
}
