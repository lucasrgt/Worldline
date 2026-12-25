package org.lazuria.playtest;

import worldline.api.GameEntity;

/** Assertions on one entity. */
public final class EntityExpectation extends BodyExpectation<Entity, EntityExpectation> {
    EntityExpectation(GameContext context, Entity actual) { super(context, actual); }

    @Override EntityExpectation self() { return this; }
    @Override String subject() { return actual.type().key(); }
    @Override GameEntity body() { return actual.gameEntity(); }
    @Override int health() { return actual.health(); }
}
