package worldline.testapi;

import java.nio.file.Paths;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import worldline.api.WorldlineBehavior;
import worldline.api.WorldlineEvidence;
import org.lazuria.playtest.TestCase;
import org.lazuria.playtest.TestCaseBuilder;
import org.lazuria.playtest.TestDefinition;
import org.lazuria.playtest.TestNode;
import org.lazuria.playtest.TestPlan;
import org.lazuria.playtest.TestRuntimeRequest;
import org.lazuria.playtest.CheckedValue;
import org.lazuria.playtest.Expect;
import org.lazuria.playtest.WorldlineAssertionError;
import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.describe;
import static org.lazuria.playtest.Playtest.block;
import static org.lazuria.playtest.Playtest.entity;
import static org.lazuria.playtest.Playtest.each;
import static org.lazuria.playtest.Playtest.it;
import static org.lazuria.playtest.Playtest.test;

/** Collection, aliases, immutability, and assertion contract tests. */
public final class WorldlineDslTest {
    private WorldlineDslTest() {}
    public static void main(String[] arguments) throws Exception {
        TestPlan plan = new Sample().collect();
        List<TestNode> children = plan.root().children();
        require(children.size() == 4, "root declaration order");
        require(children.get(0).name().equals("first") && children.get(1).name().equals("group")
                && children.get(2).name().equals("row 0 a"), "aliases and each order");
        TestDefinition first = (TestDefinition) children.get(0);
        require(first.tags().equals(Arrays.asList("fast")) && first.retries() == 1,
                "test modifiers");
        failure(first::skip, "collected plan remained mutable");
        expect("worldline").toContain("line"); expect(4).toBeGreaterThan(3);
        expect(4).toBeGreaterThanOrEqual(4); expect(3).toBeLessThan(4);
        expect(3).toBeLessThanOrEqual(3); expect("worldline").toStartWith("world");
        expect("worldline").toEndWith("line"); expect("worldline").notToContain("xyz");
        expect("ab").toHaveSize(2); expect(java.util.Collections.emptyList()).toBeEmpty();
        expect("worldline").toBeInstanceOf(String.class);
        org.lazuria.playtest.WorldlineAwait waits = org.lazuria.playtest.Playtest.awaitPolls(2);
        String ready = waits.awaitEntity(() -> "ready", "ready"::equals, "ready");
        require("ready".equals(ready) && waits.telemetry().polls() == 1,
                "WorldlineAwait is not usable from TestKit authoring");
        Expect.expectThrown(NullPointerException.class, () -> Expect.expect((CheckedValue<String>) null));
        final int[] value = {1};
        expect(() -> value[0]).toChangeFromTo(1, 2, () -> value[0]++);
        require(block("b1.7.3:glass").legacyId() == 20
                && entity("b1.7.3:pig").legacyId() == 90, "semantic selectors");
        failure(() -> block("b1.7.3:guess"), "unknown mapping was accepted");
        behaviorEvidence();
        failure(() -> expect(1).toEqual(2), "equality assertion passed");
        failure(() -> test("outside", context -> {}), "DSL worked outside collection");
        runtimeOptions();
        System.out.println("WorldlineDslTest passed");
    }

    private static void runtimeOptions() {
        TestCase configured = new TestCaseBuilder().runtime("fake")
                .runtimeOption("fixture.block", "57:1:0")
                .run(context -> {});
        require(configured.runtimeOptions().get("fixture.block").equals("57:1:0"),
                "runtime option was not retained");
        failure(() -> configured.runtimeOptions().put("fixture.block", "1:1:0"),
                "runtime options remained mutable");
        failure(() -> new TestCaseBuilder().runtimeOption("Invalid", "value"),
                "invalid runtime option key was accepted");
        failure(() -> new TestCaseBuilder().runtimeOption("fixture", "line\nbreak"),
                "non-visible runtime option value was accepted");
        TestCaseBuilder duplicate = new TestCaseBuilder().runtimeOption("fixture", "stone");
        failure(() -> duplicate.runtimeOption("fixture", "dirt"),
                "duplicate runtime option was accepted");

        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put("fixture", "stone");
        TestRuntimeRequest request = new TestRuntimeRequest(
                1L, Paths.get("."), null, "suite > case", source);
        source.clear();
        require(request.runtimeOption("fixture").equals("stone"),
                "runtime request did not copy options");
        failure(() -> request.runtimeOptions().clear(), "runtime request options remained mutable");
        source.put("Invalid", "stone");
        failure(() -> new TestRuntimeRequest(1L, Paths.get("."), null, "case", source),
                "invalid direct runtime option was accepted");
    }

    private static void behaviorEvidence() {
        String signal = "walk-off=cap9,steps=7,pose-y<0,health=20->0->20,packet8=0,packet9=09:00,"
                + "dimension=0,spawn-y>=0,persisted=20,clients=1,disconnect=clean";
        String signature = "52332cdbcd2108c4f8baa59811bffe40d9ba676283c851371bb2bee321f7ef98";
        WorldlineEvidence mod = WorldlineEvidence.of(
                WorldlineBehavior.VOID_DEATH, WorldlineEvidence.MOD, signal, signature);
        expect(mod).toMatchVanilla("atlas.scenario.void-death", signal, signature);
        failure(() -> expect(WorldlineEvidence.of(WorldlineBehavior.VOID_DEATH, WorldlineEvidence.MOD,
                signal, "702d4dc074d1db9a965d74f49f1318cb05a4397c343a59b8fde15a3ab8f15505"))
                .toMatchVanilla(WorldlineBehavior.VOID_DEATH, signal, signature),
                "divergent behavior evidence was accepted");
    }

    private static final class Sample extends PlaytestSpec {
        @Override protected void define() {
            test("first", context -> {}).tag("fast").retry(1);
            describe("group", () -> it("alias", context -> {}).todo());
            each(Arrays.asList("a", "b")).test("row %# %s", (context, value) -> {}).get(1).skip();
        }
    }
    private static void failure(Action action, String message) {
        try { action.run(); throw new AssertionError(message); }
        catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException
                | AssertionError expected) {
            if (expected instanceof AssertionError && expected.getMessage().equals(message)) throw expected;
        } catch (Exception expected) { /* expected checked failure */ }
    }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
