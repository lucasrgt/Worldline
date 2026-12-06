package example;

import java.util.Arrays;
import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.each;

public final class MatrixSpec extends PlaytestSpec {
    @Override protected void define() {
        each(Arrays.asList(1, 2)).test("ticks row %# value %s", (context, ticks) -> {
            context.tick(ticks); expect(context.runtime().world().time()).toBeGreaterThan(0);
        });
    }
}
