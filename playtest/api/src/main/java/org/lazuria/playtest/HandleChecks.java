package org.lazuria.playtest;

/** The checks of something in the world, which each check reads again. */
public abstract class HandleChecks<T, S extends HandleChecks<T, S>> extends LiveChecks<S> {
    final T actual;

    HandleChecks(T actual) {
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    /** Passes when a {@link Matcher} of your own does: {@code to(PumpMatchers::isPumping)}. */
    public final S to(MatcherMethod.None<? super T> matcher) {
        String call = MatcherMethod.call(matcher);
        return check(() -> MatchResult.require(true, matcher.match(actual), call));
    }
    public final <A> S to(MatcherMethod.One<? super T, A> matcher, A first) {
        String call = MatcherMethod.call(matcher, first);
        return check(() -> MatchResult.require(true, matcher.match(actual, first), call));
    }
    public final <A, B> S to(MatcherMethod.Two<? super T, A, B> matcher, A first, B second) {
        String call = MatcherMethod.call(matcher, first, second);
        return check(() -> MatchResult.require(true, matcher.match(actual, first, second), call));
    }

    /** Passes when the matcher fails. */
    public final S notTo(MatcherMethod.None<? super T> matcher) {
        String call = MatcherMethod.call(matcher);
        return checkNot(() -> MatchResult.require(false, matcher.match(actual), call));
    }
    public final <A> S notTo(MatcherMethod.One<? super T, A> matcher, A first) {
        String call = MatcherMethod.call(matcher, first);
        return checkNot(() -> MatchResult.require(false, matcher.match(actual, first), call));
    }
    public final <A, B> S notTo(MatcherMethod.Two<? super T, A, B> matcher, A first, B second) {
        String call = MatcherMethod.call(matcher, first, second);
        return checkNot(() -> MatchResult.require(false, matcher.match(actual, first, second), call));
    }
}
