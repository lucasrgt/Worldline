package worldline.testkit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.Rotation;
import org.lazuria.playtest.vanilla.Blocks;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.batch;
import static org.lazuria.playtest.Playtest.describe;
import static org.lazuria.playtest.Playtest.empty;
import static org.lazuria.playtest.Playtest.environment;
import static org.lazuria.playtest.Playtest.fixture;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.test;
import static org.lazuria.playtest.Playtest.time;

/** Environments, fixtures, their files and variants, and batches, on a world of one map. */
public final class ProjectFilesTest {
    private static final BuildingRuntimeProvider GAME = new BuildingRuntimeProvider();
    private static Path root;
    private static int runs;

    private ProjectFilesTest() {}

    public static void main(String[] arguments) throws Exception {
        root = Files.createTempDirectory("worldline-project-files-");
        files();
        refusals();
        variants();
        batches();
        brokenBatches();
        System.out.println("ProjectFilesTest passed");
    }

    private static void files() throws Exception {
        write("environments/night.toml", "# late", "time = 18000 # midnight");
        write("fixtures/post.fixture", "# post 1 x 2 x 1", "", "0 0 0  b1.7.3:stone", "0 1 0  b1.7.3:torch:5");
        TestRunResult both = run(() -> test("both", game().environment("night").fixture("post").run(ctx -> {
            expect(ctx.runtime().world().time()).toBe(18000L);
            expect(ctx.rel(0, 1, 0)).toBe(Blocks.TORCH.meta(5));
        })));
        require(both.passed(), told(both));
        fails("environment storm not found in src/playtest/environments",
                () -> test("t", game().environment("storm").run(ctx -> {})));
        fails("fixture pump not found in src/playtest/fixtures",
                () -> test("t", game().fixture("pump").run(ctx -> {})));
        fails("environment night is declared twice", () -> {
            environment("night", time(1));
            test("t", game().environment("night").run(ctx -> {}));
        });
        fails("fixture pump is declared twice", () -> {
            fixture("pump", empty(1, 1, 1));
            fixture("pump", empty(1, 1, 1));
        });
        environmentLine("src/playtest/environments/bad.toml:2: unknown key tiem", "tiem = 1");
        environmentLine("bad.toml:2: rain must be true or false, not yes", "rain = yes");
        environmentLine("bad.toml:2: difficulty must be 0..3", "difficulty = 4");
        environmentLine("bad.toml:3: time is set twice", "time = 1", "time = 2");
        environmentLine("bad.toml:2: spawn must be [x, y, z], not 4", "spawn = 4");
        fixtureLine("bad.fixture:2: expected <x> <y> <z>", "0 0 stone");
        fixtureLine("bad.fixture:2: (2, 0, 0) is outside 2 x 2 x 2", "2 0 0  b1.7.3:stone");
        fixtureLine("bad.fixture:3: (0, 0, 0) is written twice", "0 0 0  b1.7.3:stone", "0 0 0  b1.7.3:dirt");
        fixtureLine("bad.fixture:2: air is never written", "0 0 0  b1.7.3:air");
        fixtureLine("bad.fixture:2", "0 0 0  b1.7.3:no_such_block");
        fixtureLine("bad.fixture:2: expected a value at character 7", "0 0 0  b1.7.3:chest  {Text:}");
        write("fixtures/bad.fixture", "bad 2 x 2");
        fails("bad.fixture:1: expected # <name> <W> x <H> x <D>, found bad 2 x 2",
                () -> test("t", game().fixture("bad").run(ctx -> {})));
    }

    private static void refusals() {
        fails("sealed() needs a fixture", () -> test("t", game().sealed().run(ctx -> {})));
        fails("rotations(...) needs a fixture", () -> test("t", game().rotations(Rotation.HALF).run(ctx -> {})));
        fails("a fixture stands on flat ground, not in worldgen()",
                () -> test("t", game().worldgen().fixture(empty(1, 1, 1)).run(ctx -> {})));
        fails("only, skip and retry apply to the whole batch \"b\"",
                () -> batch("b", game(), () -> test("t", ctx -> {}).retry(1)));
        fails("write outside the sealed area", () -> test("t", game().fixture(empty(1, 1, 1)).sealed().run(ctx -> {
            ctx.rel(3, 0, 0).set(Blocks.STONE);
            ctx.tick();
        })));
    }

    private static void variants() {
        Runnable spec = () -> {
            test("turned", game().fixture(empty(2, 1, 3)).rotations(Rotation.ALL).run(ctx -> {}));
            test("free", game().fixture(empty(1, 1, 1)).run(ctx -> {}));
            test("seeded", game().seed(7).fixture(empty(1, 1, 1)).run(ctx -> {}));
            test("bare", ctx -> {});
        };
        require(names(run(spec)).equals(Arrays.asList("turned [rot 0]", "turned [rot 90]", "turned [rot 180]",
                "turned [rot 270]", "free", "seeded", "bare")), names(run(spec)).toString());
        List<String> verified = names(run(options().verify(3), spec));
        require(count(verified, "turned [seed ") == 12 && count(verified, "free [seed ") == 12
                && count(verified, "seeded [rot ") == 4 && verified.contains("bare"), verified.toString());
    }

    private static void batches() {
        List<String> order = new ArrayList<>();
        Runnable spec = () -> {
            test("before", ctx -> order.add("before"));
            batch("line", game(), () -> {
                test("first", ctx -> { order.add("first"); ctx.tick(3); });
                describe("inner", () -> test("second", ctx -> {
                    order.add("second");
                    expect(ctx.ticks()).toBe(3);
                }));
                test("plain", () -> order.add("plain"));
                org.lazuria.playtest.Playtest.test("later", ctx -> {}).todo();
            });
            test("after", ctx -> order.add("after"));
        };
        int opened = GAME.opened;
        TestRunResult result = run(spec);
        require(result.passed() && result.count(TestStatus.TODO) == 1, told(result));
        require(GAME.opened - opened == 3 && GAME.closed == GAME.opened, "one world for the batch, closed after it");
        require(order.equals(Arrays.asList("before", "first", "second", "plain", "after")), order.toString());
        order.clear();
        require(run(options().name(Pattern.compile("second")), spec).passed()
                && order.equals(Arrays.asList("first", "second", "plain")), "one test takes its batch: " + order);
        for (int seed = 0; seed < 8; seed++) {
            order.clear();
            require(run(options().shuffle(true).seed(seed), spec).passed(), "shuffled");
            int first = order.indexOf("first");
            require(order.size() == 5 && order.subList(first, first + 3)
                    .equals(Arrays.asList("first", "second", "plain")), "a shuffled batch stays together: " + order);
        }
    }

    private static void brokenBatches() {
        int[] attempts = new int[1];
        Runnable spec = () -> {
            batch("line", game(), () -> {
                test("first", ctx -> ctx.tick(2));
                test("second", ctx -> {
                    expect(ctx.ticks()).toBe(2);
                    if (attempts[0]++ == 0) throw new IllegalStateException("broken once");
                });
                test("third", ctx -> {});
            });
            test("after", ctx -> {});
        };
        TestRunResult broken = run(spec);
        require(statuses(broken).equals(Arrays.asList(TestStatus.PASSED, TestStatus.FAILED, TestStatus.SKIPPED,
                TestStatus.PASSED)), told(broken));
        require("an earlier test in batch \"line\" failed".equals(broken.tests().get(2).note()), told(broken));
        require(GAME.closed == GAME.opened, "a broken batch closes its world");
        attempts[0] = 0;
        int opened = GAME.opened;
        TestRunResult again = run(options().retry(1), spec);
        require(statuses(again).equals(Arrays.asList(TestStatus.FLAKY, TestStatus.FLAKY, TestStatus.FLAKY,
                TestStatus.PASSED)), told(again));
        require(GAME.opened - opened == 3 && GAME.closed == GAME.opened, "a retry starts the batch in a new world");
    }

    private static void environmentLine(String message, String... lines) throws Exception {
        write("environments/bad.toml", "# bad", lines);
        fails(message, () -> test("t", game().environment("bad").run(ctx -> {})));
    }

    private static void fixtureLine(String message, String... lines) throws Exception {
        write("fixtures/bad.fixture", "# bad 2 x 2 x 2", lines);
        fails(message, () -> test("t", game().fixture("bad").run(ctx -> {})));
    }

    private static void write(String name, String first, String... more) throws Exception {
        Path file = root.resolve("src/playtest").resolve(name);
        Files.createDirectories(file.getParent());
        List<String> lines = new ArrayList<>(Arrays.asList(more));
        lines.add(0, first);
        Files.write(file, lines);
    }

    private static RunnerOptions options() {
        return new RunnerOptions().provider(GAME).sources(root.resolve("src/playtest"))
                .artifacts(root.resolve("artifacts-" + runs++)).snapshots(root.resolve("snapshots"))
                .runtimeLock(root.resolve("runtime.lock"));
    }

    private static TestRunResult run(Runnable spec) { return run(options(), spec); }

    private static TestRunResult run(RunnerOptions options, Runnable spec) {
        return new TestRunner().run(new PlaytestSpec() {
            @Override protected void define() { spec.run(); }
        }, options, null);
    }

    private static void fails(String message, Runnable spec) {
        String told;
        try {
            TestRunResult result = run(spec);
            told = result.passed() ? "passed" : told(result);
        } catch (RuntimeException refused) { told = String.valueOf(refused.getMessage()); }
        require(told.contains(message), "expected " + message + " but: " + told);
    }

    private static String told(TestRunResult result) {
        return result.fatalError() + result.tests().stream().map(test -> "\n" + test.path() + " " + test.status() + " "
                + test.note() + " " + test.errorMessage()).collect(Collectors.joining());
    }

    private static List<String> names(TestRunResult result) {
        require(result.passed(), told(result));
        return result.tests().stream().map(TestResult::path).collect(Collectors.toList());
    }

    private static List<TestStatus> statuses(TestRunResult result) {
        return result.tests().stream().map(TestResult::status).collect(Collectors.toList());
    }

    private static long count(List<String> names, String start) {
        return names.stream().filter(name -> name.startsWith(start)).count();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
