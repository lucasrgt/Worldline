package example;

import java.util.concurrent.atomic.AtomicInteger;
import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class LifecycleSpec extends PlaytestSpec {
    private final AtomicInteger attempts = new AtomicInteger();
    @Override protected void define() {
        beforeEach(context -> attempts.incrementAndGet());
        afterEach(context -> context.attach("lifecycle.txt", "closed attempt " + context.attempt()));
        test("runs beforeEach", context -> expect(attempts.get()).toBeGreaterThan(0));
        test("exposes attempt", context -> expect(context.attempt()).toEqual(1));
    }
}
