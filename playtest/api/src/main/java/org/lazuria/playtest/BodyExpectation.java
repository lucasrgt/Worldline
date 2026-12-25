package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockState;
import worldline.api.GameEntity;
import worldline.api.GamePosition;

/** The assertions that the player and every other entity share. */
public abstract class BodyExpectation<T, S extends BodyExpectation<T, S>> extends HandleChecks<T, S> {
    private final GameContext world;

    BodyExpectation(GameContext world, T actual) { super(actual); this.world = world; }

    abstract GameEntity body();
    abstract int health();

    /** Health in half hearts. */
    public final S hasHealth(int expected) {
        return check(() -> {
            int health = health();
            if (health != expected) throw wrong("has another health", "health " + expected, "health " + health);
        });
    }

    public final S isAlive() {
        return check(() -> { if (!body().alive()) throw wrong("is not alive", "alive", "dead"); });
    }

    /** Passes when the player or entity stands in that block. */
    public final S isAt(Place place) {
        if (place == null) throw new NullPointerException("place");
        Pos expected = place.pos();
        return check(() -> {
            GamePosition feet = body().feet();
            if (!Entity.standing(feet).equals(expected))
                throw wrong("is not at " + world.name(expected), "at " + world.name(expected), Entity.where(feet));
        });
    }

    public final S isBurning() {
        return check(() -> { if (!body().burning()) throw wrong("is not burning", "burning", "not burning"); });
    }

    public final S isOnGround() {
        return check(() -> { if (!body().onGround()) throw wrong("is not on the ground", "on ground", falling()); });
    }

    private String falling() {
        GamePosition feet = body().feet();
        int x = (int) Math.floor(feet.x()), z = (int) Math.floor(feet.z());
        for (int y = (int) Math.floor(feet.y()) - 1; y >= 0; y--) {
            BlockState block = world.runtime().world().block(new Pos(x, y, z));
            if (block.legacyId() != 0) return String.format(java.util.Locale.ROOT,
                    "in the air, %.1f blocks above %s at %s",
                    feet.y() - y - 1, Blocks.keyOf(block), new Pos(x, y, z));
        }
        return "in the air, above no block";
    }

    final WorldlineAssertionError wrong(String what, String expected, String received) {
        return new WorldlineAssertionError(subject() + " " + what, expected, received);
    }
}
