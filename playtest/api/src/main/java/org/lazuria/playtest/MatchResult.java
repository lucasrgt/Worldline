package org.lazuria.playtest;

/** What a {@link Matcher} found, with the message of the failure. */
public final class MatchResult {
    private final boolean passed;
    private final String message;
    private final Object expected, received;
    private final Pos at;

    private MatchResult(boolean passed, String message, Object expected, Object received, Pos at) {
        this.passed = passed; this.message = message; this.expected = expected; this.received = received; this.at = at;
    }

    public static MatchResult pass() { return new MatchResult(true, null, null, null, null); }

    /** {@code message} is the failure of {@code notTo}, which passes when a matcher fails. */
    public static MatchResult pass(String message) { return new MatchResult(true, told(message), null, null, null); }

    /** {@code message} is the first line of the failure: the subject, where it is and the rule it breaks. */
    public static MatchResult fail(String message) { return new MatchResult(false, told(message), null, null, null); }

    public MatchResult expected(Object value) { return new MatchResult(passed, message, value, received, at); }
    public MatchResult received(Object value) { return new MatchResult(passed, message, expected, value, at); }

    /** The block the report names. */
    public MatchResult at(Place place) { return new MatchResult(passed, message, expected, received, place.pos()); }

    private static String told(String message) {
        if (message == null || message.trim().isEmpty()) throw new IllegalArgumentException("the message is blank");
        return message;
    }

    /** Fails unless the matcher found what the test wants. */
    static void require(boolean wanted, MatchResult result, String call) {
        if (result == null) throw new IllegalStateException(call + " returned null instead of a MatchResult");
        if (result.passed == wanted) return;
        if (result.at != null && GameContext.active() != null) GameContext.active().observe(result.at);
        throw new WorldlineAssertionError(result.message == null ? "expected " + call + " to fail" : result.message,
                wanted ? result.expected : "not " + call, wanted ? result.received : "it passed");
    }
}
