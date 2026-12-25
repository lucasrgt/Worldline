package org.lazuria.playtest;

import worldline.api.GameEntity;

/** Assertions on one entity. */
public final class EntityExpectation extends BodyExpectation<EntityExpectation> {
    private final Entity actual;

    EntityExpectation(GameContext context, Entity actual) { super(context); this.actual = actual; }

    @Override EntityExpectation self() { return this; }
    @Override String subject() { return actual.type().key(); }
    @Override GameEntity body() { return actual.gameEntity(); }
    @Override int health() { return actual.health(); }
}
