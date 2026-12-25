package org.lazuria.playtest;

/** Somewhere an action can happen: a block handle or a plain {@link Pos}. */
public interface Place {
    Pos pos();
}
