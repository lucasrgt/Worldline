package org.lazuria.playtest;

/** The body of a test that runs in the game. */
@FunctionalInterface
public interface GameBody {
    void run(GameContext ctx) throws Exception;
}
