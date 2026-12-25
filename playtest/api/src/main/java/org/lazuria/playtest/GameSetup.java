package org.lazuria.playtest;

import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/** What a test asked of its world, done before its first hook. */
final class GameSetup {
    int autoTicks, setupTicks;
    boolean sealed;
    Supplier<Environment> environment;
    Supplier<Fixture> fixture;
    List<Rotation> rotations = Collections.emptyList();
    private Rotation turn = Rotation.NONE;

    GameSetup copy() {
        GameSetup copy = new GameSetup();
        copy.autoTicks = autoTicks; copy.setupTicks = setupTicks; copy.sealed = sealed;
        copy.environment = environment; copy.fixture = fixture; copy.rotations = rotations; copy.turn = turn;
        return copy;
    }

    GameSetup turned(Rotation value) { GameSetup copy = copy(); copy.turn = value; return copy; }

    void check(boolean generated) {
        if (fixture == null && sealed) throw new IllegalArgumentException("sealed() needs a fixture");
        if (fixture == null && !rotations.isEmpty())
            throw new IllegalArgumentException("rotations(...) needs a fixture");
        if (fixture != null && generated)
            throw new IllegalArgumentException("a fixture stands on flat ground, not in worldgen()");
    }

    void prepare(GameContext ctx) {
        ctx.autoTicks(autoTicks);
        if (environment != null) environment.get().apply(ctx.runtime().world());
        if (fixture != null) {
            PlacedFixture placed = new PlacedFixture(fixture.get(), turn);
            ctx.fixture(placed);
            placed.build(ctx);
            if (sealed) ctx.rules().seal(placed.seal(ctx));
        }
        for (int tick = 0; tick < setupTicks; tick++) ctx.step();
    }
}
