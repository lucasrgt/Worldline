package org.lazuria.playtest;

import worldline.api.GameEntity;

/** Assertions on the player. */
public final class PlayerExpectation extends BodyExpectation<PlayerExpectation> {
    private final Player actual;

    PlayerExpectation(GameContext context, Player actual) { super(context); this.actual = actual; }

    @Override PlayerExpectation self() { return this; }
    @Override String subject() { return "player"; }
    @Override GameEntity body() { return actual.gamePlayer(); }
    @Override int health() { return actual.gamePlayer().health(); }

    /** Passes when the selected hotbar slot holds this item. */
    public PlayerExpectation holds(ItemType item) {
        if (item == null) throw new NullPointerException("item");
        return check(() -> {
            Stack held = Stack.from(actual.gamePlayer().heldItem());
            if (held == null || !held.is(item))
                throw wrong("does not hold " + item.key(), item.toString(), held == null ? "nothing" : held.toString());
        });
    }
}
