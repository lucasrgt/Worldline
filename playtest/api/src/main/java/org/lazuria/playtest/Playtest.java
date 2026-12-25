package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Blocks;
import java.util.ArrayDeque;
import java.util.Deque;
import worldline.api.BlockState;
import org.lazuria.playtest.SemanticSelector.Kind;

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

    public static TestDefinition test(String name, TestBody body) {
        if (body == null) throw new NullPointerException("body");
        TestDefinition test = new TestDefinition(name(name, "test"), body, location());
        Long timeout = body instanceof TestCase ? ((TestCase) body).timeoutMillis() : null;
        if (timeout != null) test.timeout(timeout);
        active().current().add(test); return test;
    }

    public static TestDefinition it(String name, TestBody body) { return test(name, body); }

    public static SuiteDefinition describe(String name, SuiteBody body) {
        if (body == null) throw new NullPointerException("body");
        Collector collector = active(); SuiteDefinition suite = new SuiteDefinition(name(name, "suite"));
        collector.current().add(suite); collector.stack.push(suite);
        try { body.define(); } finally { collector.stack.pop(); }
        return suite;
    }

    public static SuiteDefinition suite(String name, SuiteBody body) { return describe(name, body); }
    public static void beforeAll(Runnable hook) { require(hook, "beforeAll"); active().current().beforeAll(hook); }
    public static void afterAll(Runnable hook) { require(hook, "afterAll"); active().current().afterAll(hook); }
    public static void beforeEach(TestHook hook) { require(hook, "beforeEach"); active().current().beforeEach(hook); }
    public static void afterEach(TestHook hook) { require(hook, "afterEach"); active().current().afterEach(hook); }
    public static void onTestFailed(TestHook hook) { require(hook, "onTestFailed"); active().current().onFailed(hook); }
    public static void onTestFinished(TestHook hook) { require(hook, "onTestFinished"); active().current().onFinished(hook); }
    public static <T> Each<T> each(Iterable<T> values) { return new Each<>(values); }
    /** The test-case builder: per-test runtime settings, and the body gets a {@link GameContext}. */
    public static GameCaseBuilder game() { return new GameCaseBuilder(new TestCaseBuilder()); }
    public static Pos pos(int x, int y, int z) { return new Pos(x, y, z); }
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

    private static final class Collector {
        final String spec; final SuiteDefinition root = new SuiteDefinition("root");
        final Deque<SuiteDefinition> stack = new ArrayDeque<>();
        Collector(String spec) { this.spec = spec; stack.push(root); }
        SuiteDefinition current() { return stack.peek(); }
    }
}
