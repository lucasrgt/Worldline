package worldline.cli;

/** Top-level fixture used to verify bounded automatic spec discovery. */
public final class DiscoverySpec extends org.lazuria.playtest.PlaytestSpec {
    @Override protected void define() {
        org.lazuria.playtest.Playtest.test("discovered", context ->
                org.lazuria.playtest.Expect.expect(context.seed()).toEqual(173L));
    }
}
