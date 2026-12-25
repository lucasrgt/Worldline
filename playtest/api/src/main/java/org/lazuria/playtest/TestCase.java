package org.lazuria.playtest;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** Immutable per-test runtime configuration created by {@link TestCaseBuilder}. */
public final class TestCase implements TestBody {
    private static final int HIGHEST_SEED = 1_000_000;
    private final String runtimeId;
    private final Long seed;
    private final Path mod, world;
    private final Map<String, String> runtimeOptions;
    private final Long timeoutMillis;
    private final GameSetup setup;
    private boolean plain;
    private ModelTest model;
    private final TestBody body;

    TestCase(String runtimeId, Long seed, Path mod, Path world,
            Map<String, String> runtimeOptions, Long timeoutMillis, GameSetup setup, TestBody body) {
        this.runtimeId = runtimeId; this.seed = seed; this.mod = mod; this.world = world;
        this.runtimeOptions = Collections.unmodifiableMap(
                new LinkedHashMap<String, String>(runtimeOptions));
        this.timeoutMillis = timeoutMillis; this.setup = setup; this.body = body;
    }
    static TestCase plain(PlainBody body) {
        TestCase test = new TestCaseBuilder().run(context -> body.run());
        test.plain = true; return test;
    }
    TestCase playing(ModelTest model) { this.model = model; return this; }
    /** What a {@code stateful} test plays, or null for any other test. */
    public ModelTest model() { return model; }
    /** True when the body does not use the game, so that no game needs to start for it. */
    public boolean plain() { return plain; }
    public String runtimeId() { return runtimeId; }
    public Long configuredSeed() { return seed; }
    public Path mod() { return mod; }
    public Path world() { return world; }
    public Map<String, String> runtimeOptions() { return runtimeOptions; }
    /** The time limit of one attempt, or null for the default. */
    public Long timeoutMillis() { return timeoutMillis; }
    public TestBody body() { return body; }
    /** Puts the world as the test asked for it. The runner does this before the first hook. */
    public void prepare(TestContext context) throws Exception {
        if (setup != null) GameContext.of(context).prepare(setup::prepare);
    }
    /**
     * This test once per seed and rotation, by what the report adds to its name. A test turns when it
     * asks to, or when {@code seeds} is not 0; then a test that sets no seed also runs on that many,
     * from {@code seed} on. Seeds change nothing in a sealed world.
     */
    public Map<String, TestCase> variants(int seeds, long seed) {
        if (setup == null || setup.fixture == null || seeds == 0 && setup.rotations.isEmpty())
            return Collections.singletonMap("", this);
        Map<String, TestCase> variants = new LinkedHashMap<String, TestCase>();
        Random next = new Random(seed);
        int worlds = this.seed != null || setup.sealed ? 0 : seeds;
        for (int world = 0; world < Math.max(worlds, 1); world++) {
            Long variant = worlds == 0 ? this.seed : Long.valueOf(world == 0 ? seed : next.nextInt(HIGHEST_SEED));
            String name = worlds == 0 ? "" : " [seed " + variant + "]";
            for (Rotation turn : seeds == 0 ? setup.rotations : Rotation.ALL)
                variants.put(name + " [rot " + turn.degrees() + "]", new TestCase(runtimeId, variant, mod, this.world,
                        runtimeOptions, timeoutMillis, setup.turned(turn), body).playing(model));
        }
        return variants;
    }
    /** In place of {@link #prepare}, for a test that goes on in the world of the one before it. */
    public void resume(TestContext context) { GameContext.resume(context); }
    @Override public void run(TestContext context) throws Exception { prepare(context); body.run(context); }
}
