package worldline.testkit;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.lazuria.playtest.TestCase;
import org.lazuria.playtest.TestRuntimeRequest;
import org.lazuria.playtest.TestRuntimeSession;

/** The game of one attempt, on a thread of its own. The tests of a batch take turns in it. */
final class AttemptWorld {
    final ExecutorService thread = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "worldline-test-attempt");
        thread.setDaemon(true);
        return thread;
    });
    private RuntimeLease lease;
    private TestRuntimeSession session;
    private boolean prepared, over;

    TestRuntimeSession session() { return session; }
    boolean over() { return over; }

    void open(CollectedTest test, TestSettings settings, RunnerOptions options) throws Exception {
        if (session != null || options.provider == null || !test.usesGame()) return;
        lease = RuntimeLease.acquire(options.runtimeLock);
        session = options.provider.open(new TestRuntimeRequest(settings.seed, settings.world, settings.mod, test.path,
                settings.runtimeOptions));
    }

    /** Puts the world as the test asked, or hands it over as the test before it left it. */
    void prepare(CollectedTest test, TestExecutionContext context) throws Exception {
        if (!(test.body instanceof TestCase) || ((TestCase) test.body).plain()) return;
        if (prepared) ((TestCase) test.body).resume(context);
        else ((TestCase) test.body).prepare(context);
        prepared = true;
    }

    /** Runs on the game's thread; adds what goes wrong to {@code failure}. */
    Throwable close(Throwable failure) {
        over = true;
        if (session != null) try { session.close(); }
        catch (Throwable closeFailure) { failure = AttemptExecutor.combine(failure, closeFailure); }
        if (lease != null) try { lease.close(); }
        catch (Throwable lockFailure) { failure = AttemptExecutor.combine(failure, lockFailure); }
        session = null; lease = null;
        return failure;
    }
}
