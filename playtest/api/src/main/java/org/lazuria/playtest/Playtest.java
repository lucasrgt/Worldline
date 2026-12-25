package org.lazuria.playtest;

import java.util.ArrayDeque;
import java.util.Deque;
import worldline.api.BlockState;
import org.lazuria.playtest.SemanticSelector.Kind;
import org.lazuria.playtest.vanilla.Blocks;

/** Static Vitest-style collection DSL for Java 8 specs. */
public final class Playtest {
    private static final ThreadLocal<Collector> ACTIVE = new ThreadLocal<>();

    private Playtest() {}

    static void begin(String spec) {
        if (ACTIVE.get() != null) throw new IllegalStateException("nested spec collection");
        ACTIVE.set(new Collector(spec));
    }

    static TestPlan end() {
        Collector value = active(); ACTIVE.remove(); return new TestPlan(value.spec, value.root);
    }

    static void abort() { ACTIVE.remove(); }

    /** A test with its own world: {@code test("name", game().seed(42).run(ctx -> ...))}. */
    public static TestDefinition test(String name, TestCase body) {
        if (body == null) throw new NullPointerException("body");
        TestDefinition test = new TestDefinition(name(name, "test"), body, location());
        if (body.timeoutMillis() != null) test.timeout(body.timeoutMillis());
        active().current().add(test); return test;
    }

    /** A test in the world of its group, or in the default one: the same as {@code game().run(body)}. */
    public static TestDefinition test(String name, GameBody body) { return test(name, active().game().run(body)); }

    /** A test that does not use the game, which then never starts. */
    public static TestDefinition test(String name, PlainBody body) {
        if (body == null) throw new NullPointerException("body");
        return test(name, TestCase.plain(body));
    }

    /**
     * Plays random sequences of the actions of a model and checks its invariants after each: 100 of them, or
     * {@code --runs}. A failure is shrunk to the shortest sequence that still fails.
     */
    public static TestDefinition stateful(String name, ModelTest model) {
        return stateful(name, active().game(), model);
    }
    public static TestDefinition stateful(String name, GameCaseBuilder game, ModelTest model) {
        require(model, "model");
        return test(name, game.run(model::play).playing(model)).stateful();
    }
    public static TestDefinition it(String name, TestCase body) { return test(name, body); }
    public static TestDefinition it(String name, GameBody body) { return test(name, body); }
    public static TestDefinition it(String name, PlainBody body) { return test(name, body); }

    public static SuiteDefinition describe(String name, SuiteBody body) {
        return describe(name, active().game, body);
    }

    /** A group whose tests all start in the world of {@code game}, each in a fresh one. */
    public static SuiteDefinition describe(String name, GameCaseBuilder game, SuiteBody body) {
        if (body == null) throw new NullPointerException("body");
        Collector collector = active(); SuiteDefinition suite = new SuiteDefinition(name(name, "suite"));
        GameCaseBuilder outer = collector.game;
        collector.current().add(suite); collector.stack.push(suite); collector.game = game;
        try { body.define(); } finally { collector.stack.pop(); collector.game = outer; }
        return suite;
    }

    /**
     * A group whose tests share one world of {@code game}, one after another. Each starts where the one
     * before it stopped, and a failure skips the rest.
     */
    public static SuiteDefinition batch(String name, GameCaseBuilder game, SuiteBody body) {
        Collector collector = active();
        if (collector.batch) throw new IllegalStateException("a batch inside a batch");
        if (game == null) throw new NullPointerException("game");
        return describe(name, game, () -> {
            collector.batch = true;
            try { body.define(); } finally { collector.batch = false; }
        }).batch();
    }

    public static SuiteDefinition suite(String name, SuiteBody body) { return describe(name, body); }
    public static void beforeAll(Runnable hook) { require(hook, "beforeAll"); active().current().beforeAll(hook); }
    public static void afterAll(Runnable hook) { require(hook, "afterAll"); active().current().afterAll(hook); }
    /** Runs before every attempt of every test in this group, with the {@code ctx} of the test. */
    public static void beforeEach(GameBody hook) {
        TestHook setup = GameContext.hook(hook);
        active().current().beforeEach(context -> {
            try { setup.run(context); }
            catch (IllegalStateException | IllegalArgumentException | AssertionError failure) {
                GameContext.raise(GameContext.setup("beforeEach", failure));
            }
        });
    }
    public static void afterEach(GameBody hook) { active().current().afterEach(GameContext.hook(hook)); }
    public static void onTestFailed(GameBody hook) { active().current().onFailed(GameContext.hook(hook)); }
    public static void onTestFinished(GameBody hook) { active().current().onFinished(GameContext.hook(hook)); }
    public static <T> Each<T> each(Iterable<T> values) { return new Each<>(values); }
    /** The world of a test: its seed, its mod and how it starts; {@code run} takes the body. */
    public static GameCaseBuilder game() {
        Collector collector = ACTIVE.get();
        if (collector != null && collector.batch)
            throw new IllegalStateException("the batch sets the game of its tests: test(name, ctx -> ...)");
        return collector == null ? new GameCaseBuilder(null, new Names()) : collector.game();
    }
    /** Names conditions that tests of this spec start in, with {@code game().environment(name)}. */
    public static void environment(String name, Environment value) { active().names.environments.add(name, value); }
    public static Environment time(long ticks) { return Environment.DEFAULT.time(ticks); }
    public static Environment rain() { return Environment.DEFAULT.rain(); }
    public static Environment thunder() { return Environment.DEFAULT.thunder(); }
    public static Environment difficulty(int value) { return Environment.DEFAULT.difficulty(value); }
    public static Environment spawn(Pos point) { return Environment.DEFAULT.spawn(point); }

    /** Names a structure that tests of this spec start with, with {@code game().fixture(name)}. */
    public static void fixture(String name, Fixture value) { active().names.fixtures.add(name, value); }
    /** A box of air to build a fixture in: {@code empty(3, 4, 3).floor(Blocks.STONE)}. */
    public static Fixture empty(int x, int y, int z) { return Fixture.empty(x, y, z); }

    public static Pos pos(int x, int y, int z) { return new Pos(x, y, z); }
    /** A slot of a mod's machine by the role its machine map names, such as {@code slot("input")}. */
    public static ContainerSlot slot(String role) { return new RoleSlot(role, -1); }
    /** One slot of a role that has several, counted from 0. */
    public static ContainerSlot slot(String role, int index) {
        if (index < 0) throw new IllegalArgumentException("a slot index counts from 0, not " + index);
        return new RoleSlot(role, index);
    }
    public static Fluid fluid(String key) { return new Fluid(key); }
    public static Fluid gas(String key) { return new Fluid(key); }
    /**
     * A block by key: a vanilla one such as {@code b1.7.3:chest}, or a mod's, such as
     * {@code examplemod:ruby_block}, which is looked up in the game when the test uses it. It matches
     * every variant of the block; {@code meta(n)} picks one.
     */
    public static BlockType block(String key) {
        SemanticSelector value = SemanticSelectors.find(key);
        if (value == null) {
            Blocks vanilla = Blocks.find(key);
            if (vanilla != null) return vanilla;
            if (key == null || key.indexOf(':') < 1 || key.startsWith(Blocks.NAMESPACE))
                SemanticSelectors.require(key, Kind.BLOCK);
            if (GameContext.active() != null) GameContext.active().modSelector(key, Kind.BLOCK);
            return new NamedBlock(key);
        }
        BlockState state = SemanticSelectors.require(key, Kind.BLOCK).state();
        TestMappingAccess.record(state, value.key(), value.evidence(), value.writable());
        Blocks known = Blocks.byId(value.legacyId());
        return value.metadata() > 0 ? StateBlock.of(state) : known;
    }
    /** An item by key; a mod's item or block item resolves inside a {@code game().run} body, like {@link #block}. */
    public static SemanticSelector item(String key) {
        return SemanticSelectors.find(key) == null && GameContext.active() != null
                ? GameContext.active().modSelector(key, Kind.ITEM) : SemanticSelectors.require(key, Kind.ITEM);
    }
    public static SemanticSelector entity(String key) { return SemanticSelectors.require(key, Kind.ENTITY); }
    public static SemanticSelector packet(String key) { return SemanticSelectors.require(key, Kind.PACKET); }
    public static WorldlineAwait awaitPolls(int maximumPolls) {
        return new WorldlineAwait(maximumPolls);
    }

    static String name(String value, String role) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException(role + " name is blank");
        String clean = value.trim(); if (clean.length() > 200) throw new IllegalArgumentException(role + " name too long");
        for (int index = 0; index < clean.length(); index++)
            if (Character.isISOControl(clean.charAt(index))) throw new IllegalArgumentException(role + " name has control character");
        return clean;
    }

    private static void require(Object value, String role) { if (value == null) throw new NullPointerException(role); }
    private static Collector active() {
        Collector value = ACTIVE.get();
        if (value == null) throw new IllegalStateException("Playtest DSL used outside PlaytestSpec.define");
        return value;
    }

    /** Playtest's own frames, including the frozen-evidence shims in worldline.test. */
    static boolean library(String className) {
        return className.startsWith("org.lazuria.playtest.") || className.startsWith("worldline.test.");
    }

    private static TestLocation location() {
        for (StackTraceElement frame : new Throwable().getStackTrace())
            if (!library(frame.getClassName()))
                return new TestLocation(frame.getFileName() == null ? frame.getClassName() : frame.getFileName(),
                        Math.max(frame.getLineNumber(), 0));
        return new TestLocation("unknown", 0);
    }

    /** The environments and fixtures a spec named. */
    static final class Names {
        final Declared<Environment> environments = Declared.environments();
        final Declared<Fixture> fixtures = Declared.fixtures();
    }

    private static final class Collector {
        final String spec; final SuiteDefinition root = new SuiteDefinition("root");
        final Deque<SuiteDefinition> stack = new ArrayDeque<>();
        final Names names = new Names();
        GameCaseBuilder game;
        boolean batch;
        Collector(String spec) { this.spec = spec; stack.push(root); }
        SuiteDefinition current() { return stack.peek(); }
        GameCaseBuilder game() { return new GameCaseBuilder(game, names); }
    }
}
