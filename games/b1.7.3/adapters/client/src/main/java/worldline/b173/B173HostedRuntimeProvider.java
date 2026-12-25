package worldline.b173;

import org.lazuria.playtest.TestRuntimeProvider;
import org.lazuria.playtest.TestRuntimeRequest;
import org.lazuria.playtest.TestRuntimeSession;
import worldline.api.AutomatedMinecraftRuntime;
import worldline.api.WorldSource;

/** Sessions on the client of the process that runs the tests, one world after another. */
public final class B173HostedRuntimeProvider implements TestRuntimeProvider {
    private static volatile B173Engine engine;

    /** Names the client of this process, before any test runs. */
    public static void host(B173Engine value) {
        if (value == null || engine != null) throw new IllegalStateException("one client hosts the tests");
        engine = value;
    }

    @Override public String runtimeId() { return "b1.7.3-hosted"; }

    @Override public TestRuntimeSession open(TestRuntimeRequest request) {
        if (request == null) throw new NullPointerException("request");
        if (engine == null) throw new IllegalStateException("no client hosts these tests");
        if (request.modPath() != null)
            throw new IllegalArgumentException("the loader of this client has the mods; a test cannot add one");
        B173Runtime runtime = new B173Runtime(request.seed(), engine);
        try {
            B173TestRuntimeProvider.options(runtime, request);
            runtime.bootHeadless(); runtime.loadWorld(WorldSource.at(request.worldPath()));
            if (request.runtimeOption(B173TestRuntimeProvider.PLAYER_OPTION) != null) runtime.joinPlayerToWorld();
            return new Session(runtime);
        } catch (RuntimeException | Error failure) {
            runtime.close(); throw failure;
        }
    }

    private static final class Session implements TestRuntimeSession {
        private final B173Runtime runtime;
        Session(B173Runtime runtime) { this.runtime = runtime; }
        @Override public AutomatedMinecraftRuntime runtime() { return runtime; }
        @Override public void close() { runtime.close(); }
    }
}
