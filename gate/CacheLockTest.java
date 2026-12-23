import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Self-test for {@link CacheLock}: two processes that each hold one lock and wait for the other's. */
public final class CacheLockTest {
    private static final long HOLD_MILLIS = 600L;

    private CacheLockTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length == 2) { cross(Path.of(arguments[0]), Path.of(arguments[1])); return; }
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Path directory = Files.createTempDirectory("worldline-cache-lock-");
        Path one = directory.resolve("one"), two = directory.resolve("two");
        Process first = start(one, two), second = start(two, one);
        try {
            require(first.waitFor(30, TimeUnit.SECONDS) && first.exitValue() == 0
                    && second.waitFor(30, TimeUnit.SECONDS) && second.exitValue() == 0,
                    "two processes could not wait for each other's locks");
        } finally { first.destroyForcibly(); second.destroyForcibly(); }
        for (Path file : List.of(one, two, ready(one), ready(two), directory)) Files.delete(file);
        System.out.println("  cache lock self-test: passed");
    }

    private static Process start(Path held, Path wanted) throws IOException {
        return new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx64m",
                "-cp", System.getProperty("java.class.path"), "CacheLockTest", held.toString(), wanted.toString())
                .inheritIO().start();
    }

    /** Holds one lock for a while on this thread while another one waits for the other process's lock. */
    private static void cross(Path held, Path wanted) throws Exception {
        FutureTask<Void> wait = new FutureTask<>(() -> {
            try (FileChannel channel = open(wanted); FileLock lock = CacheLock.acquire(channel)) {
                require(lock.isValid(), "invalid lock");
            }
            return null;
        });
        try (FileChannel channel = open(held); FileLock lock = CacheLock.acquire(channel)) {
            require(lock.isValid(), "invalid lock");
            Files.createFile(ready(held));
            while (!Files.exists(ready(wanted))) BoundedSleep.millis(5L);
            new Thread(wait).start();
            BoundedSleep.millis(HOLD_MILLIS);
        }
        wait.get();
    }

    private static Path ready(Path lock) { return lock.resolveSibling(lock.getFileName() + ".ready"); }

    private static FileChannel open(Path path) throws IOException {
        return FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
