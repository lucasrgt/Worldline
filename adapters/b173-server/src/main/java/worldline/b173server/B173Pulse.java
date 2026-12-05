package worldline.b173server;

import java.io.DataOutputStream;
import java.io.IOException;

/** Keepalive flying and zero-op packets while a bounded inbound wait is armed. */
final class B173Pulse {
    private B173Pulse() {}
    static Thread start(DataOutputStream output) {
        return start(output, "worldline-b173-pulse", true);
    }

    static Thread startKeepAlive(DataOutputStream output) {
        return start(output, "worldline-b173-keepalive", false);
    }

    private static Thread start(DataOutputStream output, String name, boolean flying) {
        Thread thread = new Thread(() -> { try { while (!Thread.currentThread().isInterrupted()) {
            synchronized (output) {
                if (Thread.currentThread().isInterrupted()) break;
                if (flying) { output.writeByte(10); output.writeBoolean(false); }
                else output.writeByte(0);
                output.flush();
            }
            Thread.sleep(1000L);
        } } catch (IOException ignored) { } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt(); } }, name);
        thread.setDaemon(true); thread.start(); return thread;
    }

    static void stop(Thread pulse) {
        if (pulse == null) return;
        pulse.interrupt();
        boolean interrupted = Thread.interrupted();
        try { pulse.join(2_000L); }
        catch (InterruptedException ignored) { interrupted = true; }
        finally { if (interrupted) Thread.currentThread().interrupt(); }
    }
}
