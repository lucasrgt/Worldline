package example;

import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.test;

public final class ScenarioSpec extends PlaytestSpec {
    @Override protected void define() {
        test("records one step", context -> {
            context.step("tick once", step -> step.tick()); expect(context.attempt()).toEqual(1);
        });
        test("records ordered steps", context -> {
            context.step("first", step -> step.tick()); context.step("second", step -> step.tick());
            expect(context.runtime().world().time()).toBeGreaterThan(0);
        });
    }
}
