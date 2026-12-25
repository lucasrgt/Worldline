package worldline.testkit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.lazuria.playtest.Action;
import org.lazuria.playtest.Between;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.GameContext;
import org.lazuria.playtest.Invariant;
import org.lazuria.playtest.Model;
import org.lazuria.playtest.ModelTest;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.TestDefinition;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.batch;
import static org.lazuria.playtest.Playtest.block;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.onTestFailed;
import static org.lazuria.playtest.Playtest.stateful;
import static org.lazuria.playtest.Playtest.test;

/** Generated sequences of a model, the shortest one that fails, and what a model must look like. */
public final class StatefulTest {
    private static final BuildingRuntimeProvider GAME = new BuildingRuntimeProvider();
    private static Path root;
    private static int runs;

    private StatefulTest() {}

    public static void main(String[] arguments) throws Exception {
        root = Files.createTempDirectory("worldline-stateful-");
        passes();
        shrinks();
        actionFails();
        endings();
        refusals();
        System.out.println("StatefulTest passed");
    }

    public enum Side { LEFT, RIGHT }

    /** Holds at most ten units; with the bug, a full pump that turned right and then waited holds one more. */
    public static final class PumpModel implements Model {
        static final List<String> CALLS = new ArrayList<>();
        static boolean bug;
        private final BlockAt pump;
        private final GameContext ctx;
        private int right = -1;

        public PumpModel(GameContext ctx) {
            this.ctx = ctx;
            pump = ctx.place(block("examplemod:pump")).at(8, 65, 8);
        }

        private int water() { return (Integer) pump.tileEntity().nbt("water"); }
        public boolean hasRoom() { return water() < 10; }
        public boolean hasWater() { return water() > 0; }

        @Action(when = "hasRoom") public void fill(@Between(min = 1, max = 4) int units) {
            CALLS.add("fill " + units);
            pump.tileEntity().put("water", Math.min(10, water() + units));
        }
        @Action(when = "hasWater") public void drain() { CALLS.add("drain"); pump.tileEntity().put("water", 0); }
        @Action public void turn(Side side, boolean slowly) {
            CALLS.add("turn " + side + slowly);
            right = side == Side.RIGHT ? ctx.ticks() : -1;
        }
        @Invariant("the pump holds 10 units or fewer") public void holds() {
            expect(water() + (bug && water() == 10 && right >= 0 && ctx.ticks() >= right + 5 ? 1 : 0))
                    .toBeLessThanOrEqual(10);
        }
    }

    private static void passes() {
        PumpModel.bug = false;
        TestResult result = run(options().runs(20), () -> stateful("pump", Model.of(PumpModel::new)).actions(12));
        require(result.status() == TestStatus.PASSED && "20 runs, 240 actions".equals(result.note()),
                result.note() + result.errorMessage());
        require(GAME.closed == GAME.opened && GAME.opened == 20, "one world for each sequence: " + GAME.opened);
        List<String> first = new ArrayList<>(PumpModel.CALLS);
        PumpModel.CALLS.clear();
        run(options().runs(20), () -> stateful("pump", Model.of(PumpModel::new)).actions(12));
        require(first.equals(PumpModel.CALLS) && first.contains("fill 4") && first.contains("turn RIGHTtrue"),
                "a seed plays the same sequences");
    }

    private static void shrinks() {
        PumpModel.bug = true;
        int[] failed = new int[1];
        TestResult result = run(options(), () -> {
            onTestFailed(ctx -> failed[0]++);
            stateful("the \"pump\" holds", Model.of(PumpModel::new));
        });
        String told = result.errorMessage();
        require(told.startsWith("invariant \"the pump holds 10 units or fewer\" broke after action 5 (run ")
                && told.contains(" of 100, seed " + result.seed() + "): ") && told.contains("\n  at StatefulTest.java:")
                && told.contains("\n\nShrunk from ") && told.contains(" actions to 5. Paste this test"), told);
        require(told.contains("\n  test(\"the \\\"pump\\\" holds, run ") && told.contains(", game().seed("
                + result.seed() + ").run(ctx -> {\n"
                + "      StatefulTest.PumpModel model = new StatefulTest.PumpModel(ctx);\n"), told);
        require(told.endsWith("      model.holds();\n  }));") && told.contains("      ctx.tick(5);\n")
                && told.contains("      model.turn(Side.RIGHT, false);\n") && !told.contains("LEFT")
                && !told.contains("drain"), told);
        int units = 0;
        for (String line : told.split("\n")) if (line.contains("model.fill("))
            units += Integer.parseInt(line.replaceAll("[^0-9]", ""));
        require(units == 10, "nothing left to simplify: " + told);
        require("at most 10".equals(result.expected()) || result.expected().contains("10"), result.expected());
        require("11".equals(result.received()) && failed[0] == 1, "the hooks of a failure run once: " + failed[0]);
        TestResult again = run(options().runs(1).seed(result.seed()),
                () -> stateful("the \"pump\" holds", Model.of(PumpModel::new)));
        require(again.status() == TestStatus.FAILED && again.errorMessage().contains("(run 1 of 1, seed "
                + result.seed() + ")"), "the seed alone finds it again");
    }

    public static final class Breaking implements Model {
        private final GameContext ctx;
        public Breaking(GameContext ctx) { this.ctx = ctx; }
        @Action public void tick() { ctx.tick(); }
        @Action public void open(@Between(min = 5, max = 900_000_000_000L) long lid) {
            if (ctx.ticks() > 2) throw new IllegalStateException("the lid is stuck");
        }
        @Invariant("time goes on") public void time() { expect(ctx.ticks()).toBeGreaterThanOrEqual(0); }
    }

    private static void actionFails() {
        String told = run(options(), () -> stateful("lid", Model.of(Breaking::new))).errorMessage();
        require(told.startsWith("action open(5L) failed (run ") && 
                told.contains("): the lid is stuck\n  at StatefulTest")
                && told.contains("      ctx.tick(3);\n      model.open(5L);\n  }));"), told);
    }

    private static void endings() {
        TestResult skipped = run(options(), () -> stateful("t", Model.of(ctx -> {
            ctx.skip("no mod");
            return new Breaking(ctx);
        })));
        require(skipped.status() == TestStatus.SKIPPED && "no mod".equals(skipped.note()), skipped.note());
        int opened = GAME.opened;
        String told = run(options(), () -> stateful("t", Model.of(ctx -> {
            throw new IllegalStateException("no place for the pump");
        }))).errorMessage();
        require(told.equals("no place for the pump") && GAME.opened == opened + 1, "the model itself fails: " + told);
        int[] made = new int[1];
        told = run(options(), () -> stateful("t", Model.of(ctx -> new Odd(made[0]++ == 0)))).errorMessage();
        require(told.startsWith("rule broke in run 1 on seed 173 and passed when the same steps ran again"), told);
        PumpModel.bug = false;
        TestResult turned = run(options().runs(2), () -> stateful("t", game().seed(9), Model.of(PumpModel::new)));
        require(turned.status() == TestStatus.PASSED && turned.seed() == 9, "its own world settings");
    }

    public static final class Odd implements Model {
        private final boolean broken;
        Odd(boolean broken) { this.broken = broken; }
        @Action public void act() {}
        @Invariant("never broken") public void rule() { expect(broken).toBe(false); }
    }

    public static final class NoRule implements Model { @Action public void act() {} }
    public static final class NoRange implements Model { @Action public void act(int count) {} }
    public static final class BadType implements Model { @Action public void act(String name) {} }
    public static final class BadRange implements Model {
        @Action public void act(@Between(min = 3, max = 2) int count) {}
    }
    public static final class Hidden implements Model { @Action void act() {} }
    public static final class NoCondition implements Model { @Action(when = "ready") public void act() {} }
    public static final class Asking implements Model {
        @Action public void act() {}
        @Invariant("x") public void rule(int value) {}
    }

    private static void refusals() {
        refused("NoRule: a model needs an @Invariant", ctx -> new NoRule());
        refused("NoRange.act: a number needs @Between(min = ..., max = ...)", ctx -> new NoRange());
        refused("BadType.act: a parameter must be an int, a long, a boolean or an enum, not String",
                ctx -> new BadType());
        refused("BadRange.act: @Between(min = 3, max = 2) holds no int", ctx -> new BadRange());
        refused("Hidden.act: an @Action or @Invariant must be public", ctx -> new Hidden());
        refused("NoCondition.act: there is no public boolean ready()", ctx -> new NoCondition());
        refused("Asking.rule: an @Invariant takes no parameters", ctx -> new Asking());
        ModelTest model = Model.of(PumpModel::new);
        plan("t: a stateful test runs on many seeds already, without retry or requiredSuccesses",
                () -> stateful("t", model).retry(1));
        plan("t: a stateful test needs a new world per run, so it can't be in the batch \"b\"",
                () -> batch("b", game(), () -> stateful("t", model)));
        plan("actions(n) is for a stateful test", () -> test("t", () -> {}).actions(3));
    }

    private static void refused(String message, Function<GameContext, Model> factory) {
        String told = run(options(), () -> stateful("t", Model.of(factory))).errorMessage();
        require(message.equals(told), "expected " + message + " but: " + told);
    }

    private static void plan(String message, Runnable define) {
        String told = String.valueOf(new TestRunner().run(spec(define), options(), null).fatalError());
        require(told.endsWith(": " + message), "expected " + message + " but: " + told);
    }

    private interface Define { TestDefinition test(); }

    private static TestResult run(RunnerOptions options, Define define) {
        return run(options, (Runnable) define::test);
    }
    private static TestResult run(RunnerOptions options, Runnable define) {
        TestRunResult result = new TestRunner().run(spec(define), options, null);
        require(result.fatalError() == null, result.fatalError());
        return result.tests().get(0);
    }

    private static PlaytestSpec spec(Runnable define) {
        return new PlaytestSpec() {
            @Override protected void define() { define.run(); }
        };
    }

    private static RunnerOptions options() {
        return new RunnerOptions().provider(GAME).artifacts(root.resolve("artifacts-" + runs++))
                .snapshots(root.resolve("snapshots")).runtimeLock(root.resolve("runtime.lock"));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
