package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import worldline.api.GamePosition;
import worldline.api.GameWorld;
import worldline.api.WorldEffect;

/** The sounds or the particles the world sent out since the test began, which filters narrow down. */
public final class WorldEffects {
    private final String kind;
    private final GameContext context;
    private final Function<GameWorld, List<WorldEffect>> read;

    WorldEffects(String kind, GameContext context, Function<GameWorld, List<WorldEffect>> read) {
        this.kind = kind; this.context = context; this.read = read;
    }

    /** Those the world has sent out by now, in order. */
    public List<WorldEffect> list() {
        context.flush();
        return Collections.unmodifiableList(new ArrayList<>(read.apply(context.runtime().world())));
    }
    public int count() { return list().size(); }
    public int count(String name) { return named(name).count(); }

    public WorldEffects named(String name) {
        if (name == null) throw new NullPointerException("name");
        return where(value -> name.equals(value.name()));
    }

    /** Those of one tick of this test. */
    public WorldEffects atTick(int tick) { return where(value -> value.tick() == tick); }

    /** Those at most {@code distance} blocks away from the centre of a block. */
    public WorldEffects near(Place place, double distance) {
        Pos block = place.pos();
        if (!(distance >= 0)) throw new IllegalArgumentException("distance must not be negative");
        double x = block.x() + 0.5D, y = block.y() + 0.5D, z = block.z() + 0.5D;
        return where(value -> {
            GamePosition at = value.position();
            double dx = at.x() - x, dy = at.y() - y, dz = at.z() - z;
            return dx * dx + dy * dy + dz * dz <= distance * distance;
        });
    }

    private WorldEffects where(Predicate<WorldEffect> test) {
        return new WorldEffects(kind, context, world -> {
            List<WorldEffect> kept = new ArrayList<>();
            for (WorldEffect value : read.apply(world)) if (test.test(value)) kept.add(value);
            return kept;
        });
    }

    String kind() { return kind; }

    /** Each name with how often it came, in the order of the first one. */
    @Override public String toString() {
        java.util.Map<String, Integer> names = new java.util.LinkedHashMap<>();
        for (WorldEffect value : list()) names.merge(value.name(), 1, Integer::sum);
        return names.isEmpty() ? "no " + kind : names.toString();
    }
}
