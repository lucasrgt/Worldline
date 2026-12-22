import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Runs gate checks that do not depend on each other at the same time. Every check runs to its end, so one gate
 * run names every failure; the first failure in list order is thrown and the others are suppressed under it.
 */
final class StepPool {
    /** One named check. */
    record Task(String name, VerifyReport.Checked action) { }

    private StepPool() { }

    /** Half the processors, 1 to 6: a gate shares the machine with the owner and with other worktrees. */
    static int workers() {
        return Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 2));
    }

    static void run(List<Task> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(workers());
        try {
            List<Future<?>> running = new ArrayList<>();
            for (Task task : tasks)
                running.add(pool.submit(() -> { task.action().run(); return null; }));
            Exception first = null;
            for (int index = 0; index < tasks.size(); index++)
                try {
                    running.get(index).get();
                } catch (ExecutionException error) {
                    String message = tasks.get(index).name() + ": " + error.getCause().getMessage();
                    Exception failure = new IllegalStateException(message, error.getCause());
                    if (first == null) first = failure; else first.addSuppressed(failure);
                }
            if (first != null) throw first;
        } finally { pool.shutdownNow(); }
    }
}
