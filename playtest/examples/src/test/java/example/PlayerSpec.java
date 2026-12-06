package example;

import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.test;

public final class PlayerSpec extends PlaytestSpec {
    @Override protected void define() {
        test("reports health", context -> expect(context.health()).toEqual(20));
        test("reports position", context -> expect(context.position().y()).toBeGreaterThan(0));
    }
}
