package org.lazuria.playtest;

/** The body of a test that does not use the game, which then never starts. */
@FunctionalInterface
public interface PlainBody {
    void run() throws Exception;
}
