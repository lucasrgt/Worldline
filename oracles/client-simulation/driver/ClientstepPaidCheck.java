package net.minecraft.src;

import java.io.File;
import java.io.OutputStream;
import java.io.PrintStream;

/**
 * Tick 6000 of a session: {@code Minecraft.runTick} starts {@code ThreadCheckHasPaid}, which asks
 * the login service whether the account is paid for. The request goes to the loopback stub of
 * {@code fault auth-proxy error}, so nothing leaves the machine, and the thread has ended before the
 * tick is recorded. Vanilla prints the failure and plays on.
 */
final class ClientstepPaidCheck {
  static final int TICK = 6000;

  private ClientstepPaidCheck() {
  }

  static void tick(net.minecraft.client.Minecraft mc, File directory, ClientstepConnect connect) throws Exception {
    PrintStream saved = System.err;
    ClientstepFaults.apply(mc, directory, connect, new String[] {"fault", "auth-proxy", "error"});
    System.setErr(new PrintStream(new OutputStream() {
      @Override
      public void write(int b) {
      }
    }));
    try {
      mc.runTick();
      join(ThreadCheckHasPaid.class);
    } finally {
      System.setErr(saved);
      ClientstepFaults.apply(mc, directory, connect, new String[] {"fault", "auth-proxy", "off"});
    }
  }

  /** Waits for every live thread of a game thread class. */
  static void join(Class<?> type) throws InterruptedException {
    for (Thread thread : Thread.getAllStackTraces().keySet())
      if (type.isInstance(thread)) {
        thread.join(10_000L);
        ClientstepScript.require(!thread.isAlive(), type.getSimpleName() + " did not end");
      }
  }
}
