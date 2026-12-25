package worldline.testkit;

import java.io.ByteArrayOutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.tools.ToolProvider;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.GameContext;
import org.lazuria.playtest.MatchResult;
import org.lazuria.playtest.Matcher;
import org.lazuria.playtest.PlaytestExtension;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.Registry;
import org.lazuria.playtest.Rotation;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Items;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Expect.expectAtEnd;
import static org.lazuria.playtest.Expect.given;
import static org.lazuria.playtest.Playtest.block;
import static org.lazuria.playtest.Playtest.empty;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.slot;
import static org.lazuria.playtest.Playtest.test;

/** Matchers, context extensions, rotation tables and packaged files of a mod's own extension. */
public final class ModExtensionTest {
    private static Path root;
    private static int runs;

    private ModExtensionTest() {}

    public static void main(String[] arguments) throws Exception {
        root = Files.createTempDirectory("worldline-mod-extension-");
        matchers();
        failures();
        registration();
        rotations();
        packaged();
        System.out.println("ModExtensionTest passed");
    }

    /** Fills by one unit per tick, so a check of it can wait. */
    public static final class Clock {
        static final AtomicInteger MADE = new AtomicInteger();
        private final GameContext ctx;
        Clock(GameContext ctx) { this.ctx = ctx; MADE.incrementAndGet(); }
        int units() { return ctx.ticks(); }
    }

    public static final class ClockMatchers implements PlaytestExtension {
        @Override public void register(Registry registry) {
            registry.context(Clock.class, Clock::new)
                    .rotation("examplemod:pump", 2, 5, 3, 4).rotation("examplemod:lamp");
        }
        @Matcher public static MatchResult holds(Clock clock, int units) {
            if (clock.units() == units) return MatchResult.pass("the clock holds " + units);
            return MatchResult.fail("the clock does not hold " + units).expected(units).received(clock.units());
        }
        @Matcher public static MatchResult isRunning(Clock clock) {
            return clock.units() > 0 ? MatchResult.pass() : MatchResult.fail("the clock stands still");
        }
        @Matcher public static MatchResult isBetween(Integer value, int low, int high) {
            return value >= low && value <= high ? MatchResult.pass()
                    : MatchResult.fail(value + " is not in " + low + ".." + high);
        }
        @Matcher public static MatchResult isStone(BlockAt block) {
            return block.state().legacyId() == 1 ? MatchResult.pass()
                    : MatchResult.fail("no stone at " + block.pos()).at(block);
        }
    }

    private static void matchers() {
        int made = Clock.MADE.get();
        passes(() -> test("all", game().run(ctx -> {
            Clock clock = ctx.ext(Clock.class);
            require(clock == ctx.ext(Clock.class), "one object per test");
            given(clock).to(ClockMatchers::holds, 0);
            given(clock).notTo(ClockMatchers::isRunning);
            expect(clock).to(ClockMatchers::holds, 3).within(5);
            expect(clock).to(ClockMatchers::isRunning).notTo(ClockMatchers::holds, 4);
            expect(clock).to(ClockMatchers::isRunning).throughout(3);
            expect(5).to(ClockMatchers::isBetween, 1, 9).notTo(ClockMatchers::isBetween, 6, 9);
            BlockAt stone = ctx.block(8, 65, 8);
            expect(stone).notTo(ClockMatchers::isStone);
            stone.set(Blocks.STONE);
            expect(stone).to(ClockMatchers::isStone).toBe(Blocks.STONE);
            expectAtEnd(clock).to(ClockMatchers::isRunning);
        })));
        passes(() -> test("next", game().run(ctx -> expect(ctx.ext(Clock.class)).to(ClockMatchers::holds, 0))));
        require(Clock.MADE.get() == made + 2, "a new object for each test: " + Clock.MADE.get());
    }

    private static void failures() {
        fails("the clock does not hold 7, because it is set to 7", "7", "2", () -> test("t", game().run(ctx -> {
            ctx.tick(2);
            expect(ctx.ext(Clock.class)).because("it is set to 7").to(ClockMatchers::holds, 7);
        })));
        fails("did not pass within 3 ticks: the clock does not hold 7", "7", "3", () -> test("t", game().run(ctx ->
                expect(ctx.ext(Clock.class)).to(ClockMatchers::holds, 7).within(3))));
        fails("the clock holds 0", "not holds(0)", "it passed", () -> test("t", game().run(ctx ->
                expect(ctx.ext(Clock.class)).notTo(ClockMatchers::holds, 0))));
        fails("expected isBetween(1, 9) to fail", "not isBetween(1, 9)", "it passed",
                () -> test("t", game().run(ctx -> expect(5).notTo(ClockMatchers::isBetween, 1, 9))));
        fails("no stone at (8, 65, 8)", null, null, () -> test("t", game().run(ctx ->
                expect(ctx.block(8, 65, 8)).to(ClockMatchers::isStone))));
        fails("the clock stands still", null, null, () -> test("t", game().run(ctx ->
                expectAtEnd(ctx.ext(Clock.class)).to(ClockMatchers::isRunning))));
        fails("Setup failed: the clock does not hold 1: expected 1, was 0", null, null, () -> test("t",
                game().run(ctx -> given(ctx.ext(Clock.class)).to(ClockMatchers::holds, 1))));
        fails("no extension offers " + Path.class.getName() + "; register it with registry.context(Path.class, ...)",
                null, null, () -> test("t", game().run(ctx -> ctx.ext(Path.class))));
    }

    private static final class Hidden implements PlaytestExtension {
        @Matcher static MatchResult storesEnergy(Clock clock) { return MatchResult.pass(); }
    }

    private static void registration() {
        refused("Hidden.storesEnergy: a @Matcher must be public static and return MatchResult", new Hidden());
        refused("two extensions offer " + Clock.class.getName(), new ClockMatchers(), new ClockMatchers());
        refused("examplemod:pump: a rotation table has 4 values, for north, east, south and west, not 2",
                registering(registry -> registry.rotation("examplemod:pump", 2, 5)));
        refused("not a mod block: b1.7.3:furnace", registering(registry -> registry.rotation("b1.7.3:furnace")));
        refused("examplemod:pump has two rotation tables", registering(registry ->
                registry.rotation("examplemod:pump").rotation("examplemod:pump")));
        try { Registry.of(Collections.emptyList()).rotation("examplemod:pump"); }
        catch (IllegalStateException late) { return; }
        throw new AssertionError("a finished registry took a table");
    }

    private static void rotations() {
        List<Integer> facing = new ArrayList<>();
        Runnable turned = () -> test("t", game().fixture(empty(2, 1, 1).set(0, 0, 0, block("examplemod:pump").meta(2))
                .set(1, 0, 0, block("examplemod:lamp").meta(7))).rotations(Rotation.ALL).run(ctx -> {
                    facing.add(ctx.rel(0, 0, 0).state().metadata());
                    expect(ctx.rel(1, 0, 0)).toBe(block("examplemod:lamp").meta(7));
                }));
        passes(turned);
        require(facing.equals(Arrays.asList(2, 5, 3, 4)), "the pump turns with the fixture: " + facing);
        TestRunResult without = new TestRunner().run(spec(turned), options(Registry.of(Collections.emptyList())), null);
        require(without.count(TestStatus.PASSED) == 1 && without.tests().get(1).errorMessage().equals(
                "examplemod:pump has no rotation table; rotation 90 would keep its metadata 2"),
                without.tests().get(1).errorMessage());
        fails("examplemod:pump has no direction for metadata 1 in its rotation table; rotation 180 would keep its "
                + "metadata 1", null, null, () -> test("t", game().fixture(empty(1, 1, 1)
                .set(0, 0, 0, block("examplemod:pump").meta(1))).rotations(Rotation.HALF).run(ctx -> {})));
    }

    /** An extension as its own folder of classes, with a fixture and an environment beside them. */
    private static void packaged() throws Exception {
        Path source = root.resolve("source/PumpPack.java"), classes = root.resolve("classes");
        Files.createDirectories(source.getParent());
        Files.createDirectories(classes.resolve("playtest/fixtures"));
        Files.createDirectories(classes.resolve("playtest/environments"));
        Files.write(source, Collections.singletonList("public final class PumpPack implements "
                + "org.lazuria.playtest.PlaytestExtension {"
                + " @Override public String mod() { return \"examplemod\"; } }"));
        ByteArrayOutputStream told = new ByteArrayOutputStream();
        require(ToolProvider.getSystemJavaCompiler().run(null, told, told, "-d", classes.toString(), "-classpath",
                System.getProperty("java.class.path"), source.toString()) == 0, told.toString());
        Files.write(classes.resolve("playtest/fixtures/line.fixture"), Arrays.asList("# line 1 x 1 x 2", "",
                "0 0 0  b1.7.3:stone", "0 0 1  examplemod:pump:3"));
        Files.write(classes.resolve("playtest/fixtures/bad.fixture"), Arrays.asList("# bad 1 x 1 x 1", "0 0 stone"));
        Files.createDirectories(classes.resolve("playtest/machines"));
        Files.write(classes.resolve("playtest/machines/pump.toml"), Arrays.asList("block = \"examplemod:pump\"",
                "[slots]", "battery = 2"));
        Files.write(classes.resolve("playtest/environments/late.toml"), Collections.singletonList("time = 18000"));
        try (URLClassLoader loader = new URLClassLoader(new URL[] {classes.toUri().toURL()},
                ModExtensionTest.class.getClassLoader())) {
            Registry registry = Registry.of(Collections.singletonList((PlaytestExtension)
                    loader.loadClass("PumpPack").getDeclaredConstructor().newInstance()));
            TestRunResult result = new TestRunner().run(spec(() -> {
                test("t", game().environment("examplemod:late").fixture("examplemod:line").run(ctx -> {
                    expect(ctx.runtime().world().time()).toBe(18000L);
                    expect(ctx.rel(0, 0, 1)).toBe(block("examplemod:pump").meta(3));
                    ctx.rel(0, 0, 1).container().put(slot("battery"), Items.COAL);
                    expect(ctx.rel(0, 0, 1).container().get(2)).toBe(Items.COAL);
                }));
                test("bad", game().fixture("examplemod:bad").run(ctx -> {}));
                test("none", game().fixture("examplemod:tank").run(ctx -> {}));
                test("other", game().fixture("othermod:tank").run(ctx -> {}));
            }), options(registry), null);
            String all = result.fatalError() == null ? told(result) : result.fatalError();
            require(all.contains("t=null") && all.contains("bad=examplemod:fixtures/bad.fixture:2: ")
                    && all.contains("none=fixture examplemod:tank not found: the extension has no "
                    + "playtest/fixtures/tank.fixture") && all.contains("other=no extension of the mod othermod is "
                    + "installed"), all);
        }
    }

    private interface Registering { void register(Registry registry); }

    private static PlaytestExtension registering(Registering body) {
        return new PlaytestExtension() {
            @Override public void register(Registry registry) { body.register(registry); }
        };
    }

    private static void refused(String message, PlaytestExtension... extensions) {
        try { Registry.of(Arrays.asList(extensions)); }
        catch (RuntimeException refused) {
            require(message.equals(refused.getMessage()), "expected " + message + " but: " + refused.getMessage());
            return;
        }
        throw new AssertionError("not refused: " + message);
    }

    private static void passes(Runnable define) {
        TestRunResult result = run(define);
        require(result.passed(), told(result));
    }

    private static void fails(String message, String expected, String received, Runnable define) {
        TestResult test = run(define).tests().get(0);
        require(message.equals(test.errorMessage()), "expected " + message + " but: " + test.errorMessage());
        require(String.valueOf(expected).equals(String.valueOf(test.expected()))
                && String.valueOf(received).equals(String.valueOf(test.received())),
                message + ": " + test.expected() + " / " + test.received());
    }

    private static String told(TestRunResult result) {
        StringBuilder all = new StringBuilder();
        for (TestResult test : result.tests())
            all.append(test.path()).append('=').append(test.errorMessage()).append('\n');
        return all.toString();
    }

    private static TestRunResult run(Runnable define) {
        return new TestRunner().run(spec(define),
                options(Registry.of(Collections.singletonList(new ClockMatchers()))), null);
    }

    private static PlaytestSpec spec(Runnable define) {
        return new PlaytestSpec() {
            @Override protected void define() { define.run(); }
        };
    }

    private static RunnerOptions options(Registry registry) {
        return new RunnerOptions().provider(new BuildingRuntimeProvider()).registry(registry)
                .artifacts(root.resolve("artifacts-" + runs++)).snapshots(root.resolve("snapshots"))
                .runtimeLock(root.resolve("runtime.lock"));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
