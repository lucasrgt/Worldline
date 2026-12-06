package example;

import java.util.Arrays;
import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.test;

public final class SnapshotSpec extends PlaytestSpec {
    @Override protected void define() {
        test("snapshots player state", context -> expect(Arrays.asList(context.health(),
                context.selectedHotbarSlot())).toMatchSnapshot("player"));
        test("snapshots position", context -> expect(context.position().toString())
                .toMatchSnapshot("position"));
    }
}
