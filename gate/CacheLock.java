import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;

/**
 * Waits for the lock of a build cache entry that another gate may be writing. Linux looks for
 * deadlocks between whole processes: when two gates each write one entry while other threads of
 * theirs wait for the other's, it refuses the wait of {@link FileChannel#lock()}. Asking again does
 * not wait in the system, so nothing is refused.
 */
final class CacheLock {
    private static final long PAUSE_MILLIS = 20L;

    private CacheLock() { }

    static FileLock acquire(FileChannel channel) throws IOException, InterruptedException {
        while (true) {
            FileLock lock = channel.tryLock();
            if (lock != null) return lock;
            BoundedSleep.millis(PAUSE_MILLIS);
        }
    }
}
