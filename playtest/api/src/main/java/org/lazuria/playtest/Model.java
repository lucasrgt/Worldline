package org.lazuria.playtest;

import java.util.function.Function;

/**
 * What a player can do to a machine and what must stay true: a class with {@link Action} and {@link Invariant}
 * methods, for {@link Playtest#stateful}.
 */
public interface Model {
    /** The factory runs at the start of every sequence, in a new world: {@code Model.of(FurnaceModel::new)}. */
    static ModelTest of(Function<GameContext, ? extends Model> factory) { return new ModelTest(factory); }
}
