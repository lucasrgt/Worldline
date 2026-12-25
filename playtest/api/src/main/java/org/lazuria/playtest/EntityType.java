package org.lazuria.playtest;

import worldline.api.GameEntity;

/** A kind of entity a spec can spawn and find. */
public interface EntityType {
    String key();

    /** The runtime's own name of the kind, such as {@code minecraft:pig}. */
    String type();

    default boolean matches(GameEntity entity) { return entity != null && type().equals(entity.type()); }
}
