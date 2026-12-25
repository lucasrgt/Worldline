package net.minecraft.src;

import java.awt.Window;
import java.awt.event.WindowEvent;
import java.awt.event.WindowListener;

/**
 * The game's own start on a real display: {@code Minecraft.startMainThread} makes its window and its thread,
 * with a name and a session, with a name only, and with neither. Each game is closed by its window's button;
 * the exit it asks for then is refused.
 */
final class ClientstepWindowOwnStart {
  private static final String GAME = "@f:net/minecraft/client/Minecraft:theMinecraft";

  private ClientstepWindowOwnStart() {
  }

  static void run() throws InterruptedException {
    SecurityManager guard = System.getSecurityManager();
    System.setSecurityManager(new ClientstepPartGame.NoExit());
    try {
      start("Part", "1", "Part");
      start("Part", null, "Player");
      start(null, null, "Player");
    } finally {
      System.setSecurityManager(guard);
    }
  }

  private static void start(String name, String session, String expected) throws InterruptedException {
    ClientstepReflect.set(null, net.minecraft.client.Minecraft.class, GAME, null);
    net.minecraft.client.Minecraft.startMainThread(name, session, null);
    net.minecraft.client.Minecraft game = (net.minecraft.client.Minecraft) ClientstepReflect.get(null,
        net.minecraft.client.Minecraft.class, GAME);
    ClientstepScript.require(game.session.username.startsWith(expected)
        && game.session.sessionId.equals(session == null ? "" : session),
        "another session: " + game.session.username);
    ClientstepWindowTailOps.awaitGuiReady(game);
    for (Window window : Window.getWindows())
      for (WindowListener listener : window.getWindowListeners())
        if (listener instanceof GameWindowListener)
          close(window, listener);
    ClientstepScript.require(!game.running, "the game still runs");
  }

  private static void close(Window window, WindowListener listener) {
    try {
      listener.windowClosing(new WindowEvent(window, WindowEvent.WINDOW_CLOSING));
      throw new IllegalStateException("the window's button does not end the process");
    } catch (ClientstepPartGame.Exit asked) {
      window.removeWindowListener(listener);
      window.dispose();
    }
  }
}
