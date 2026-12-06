package example;

import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.test;
import static org.lazuria.playtest.Playtest.game;

public final class DeterminismSpec extends PlaytestSpec {
    @Override protected void define() {
        test("uses an explicit seed", game().runtime("b1.7.3").seed(173L)
                .run(context -> expect(context.seed()).toEqual(173L)));
        test("advances deterministic time", context -> expect(() -> context.runtime().world().time())
                .toChange(() -> context.tick()));
    }
}
