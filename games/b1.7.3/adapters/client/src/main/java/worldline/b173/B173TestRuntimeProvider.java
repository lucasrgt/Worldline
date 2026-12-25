package worldline.b173;

import java.io.IOException;
import worldline.api.AutomatedMinecraftRuntime;
import worldline.api.WorldSource;
import worldline.mods.LoadedMod;
import worldline.mods.ModLoader;
import org.lazuria.playtest.TestRuntimeProvider;
import org.lazuria.playtest.TestRuntimeRequest;
import org.lazuria.playtest.TestRuntimeSession;

/** Fresh controlled b1.7.3 client session for the neutral TestKit runner. */
public final class B173TestRuntimeProvider implements TestRuntimeProvider {
    /** {@code player=ticked}: the game ticks the local player, as Playtest's game() asks. */
    public static final String PLAYER_OPTION = "player", PLAYER_TICKED = "ticked";
    /** {@code world=generated}, the terrain of the seed, or {@code world=empty}, in place of flat stone. */
    static final String WORLD_OPTION = "world", WORLD_GENERATED = "generated", WORLD_EMPTY = "empty";
    @Override public String runtimeId() { return "b1.7.3"; }

    @Override public TestRuntimeSession open(TestRuntimeRequest request) throws Exception {
        if (request == null) throw new NullPointerException("request");
        B173Runtime runtime = B173Runtimes.create(request.seed());
        LoadedMod<B173Mod> loaded = null;
        try {
            options(runtime, request);
            runtime.bootHeadless(); runtime.loadWorld(WorldSource.at(request.worldPath()));
            String player = request.runtimeOption(PLAYER_OPTION);
            if (PLAYER_TICKED.equals(player)) runtime.joinPlayerToWorld();
            else if (player != null) throw new IllegalArgumentException("runtime option player must be ticked");
            if (request.modPath() != null) {
                loaded = ModLoader.load(request.modPath(), runtimeId(), "1", B173Mod.class);
                runtime.installMod(loaded.instance());
            }
            return new Session(runtime, loaded);
        } catch (Exception | Error failure) {
            runtime.close(); close(loaded, failure); throw failure;
        }
    }

    static void options(B173Runtime runtime, TestRuntimeRequest request) {
        String world = request.runtimeOption(WORLD_OPTION);
        if (WORLD_GENERATED.equals(world)) runtime.terrain(B173Terrain.GENERATED);
        else if (WORLD_EMPTY.equals(world)) runtime.terrain(B173Terrain.EMPTY);
        else if (world != null)
            throw new IllegalArgumentException("runtime option world must be generated or empty");
    }

    private static final class Session implements TestRuntimeSession {
        private final B173Runtime runtime; private final LoadedMod<B173Mod> mod;
        Session(B173Runtime runtime, LoadedMod<B173Mod> mod) { this.runtime = runtime; this.mod = mod; }
        @Override public AutomatedMinecraftRuntime runtime() { return runtime; }
        @Override public void close() {
            Throwable failure = null;
            try { runtime.close(); } catch (RuntimeException | Error error) { failure = error; }
            try { if (mod != null) mod.close(); }
            catch (IOException error) {
                if (failure == null) failure = new IllegalStateException("mod class loader close failed", error);
                else failure.addSuppressed(error);
            }
            if (failure instanceof RuntimeException) throw (RuntimeException) failure;
            if (failure instanceof Error) throw (Error) failure;
        }
    }
    private static void close(LoadedMod<B173Mod> mod, Throwable failure) {
        if (mod == null) return;
        try { mod.close(); } catch (IOException error) { failure.addSuppressed(error); }
    }
}
