package org.lazuria.playtest;

/** Parameterized test body. */
@FunctionalInterface
public interface EachBody<T> {
    void run(GameContext ctx, T value) throws Exception;
}
