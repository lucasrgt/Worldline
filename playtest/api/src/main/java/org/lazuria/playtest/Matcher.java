package org.lazuria.playtest;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * An assertion of a {@link PlaytestExtension}: a {@code public static} method that takes the value under test,
 * then its arguments, and returns a {@link MatchResult}. Use it as {@code expect(value).to(Type::method, 500)}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Matcher {}
