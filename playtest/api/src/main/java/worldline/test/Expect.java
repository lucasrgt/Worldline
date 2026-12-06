package worldline.test;

import org.lazuria.playtest.Expectation;

/** The pre-2.0 assertion entry that frozen evidence calls. New specs use {@link org.lazuria.playtest.Expect}. */
public final class Expect {
    private Expect() { }

    public static <T> Expectation<T> expect(T actual) { return org.lazuria.playtest.Expect.expect(actual); }
}
