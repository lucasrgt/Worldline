package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import worldline.api.BlockPosition;
import worldline.api.GamePosition;
import worldline.api.WorldEffect;

/** The sounds or the particles the world sent out until they were read, which filters narrow down. */
public final class WorldEffects {
    private final String kind;
    private final List<WorldEffect> values;

    WorldEffects(String kind, List<WorldEffect> values) {
        this.kind = kind; this.values = Collections.unmodifiableList(new ArrayList<>(values));
    }

    public List<WorldEffect> list() { return values; }
    public int count() { return values.size(); }
    public int count(String name) { return named(name).count(); }

    public WorldEffects named(String name) {
        if (name == null) throw new NullPointerException("name");
        return where(value -> name.equals(value.name()));
    }

    /** Those of one tick of this test. */
    public WorldEffects atTick(int tick) { return where(value -> value.tick() == tick); }

    /** Those at most {@code distance} blocks away from the centre of a block. */
    public WorldEffects near(BlockAt block, double distance) { return near(block.pos(), distance); }
    public WorldEffects near(BlockPosition block, double distance) {
        if (!(distance >= 0)) throw new IllegalArgumentException("distance must not be negative");
        double x = block.x() + 0.5D, y = block.y() + 0.5D, z = block.z() + 0.5D;
        return where(value -> {
            GamePosition at = value.position();
            double dx = at.x() - x, dy = at.y() - y, dz = at.z() - z;
            return dx * dx + dy * dy + dz * dz <= distance * distance;
        });
    }

    private WorldEffects where(Predicate<WorldEffect> test) {
        List<WorldEffect> kept = new ArrayList<>();
        for (WorldEffect value : values) if (test.test(value)) kept.add(value);
        return new WorldEffects(kind, kept);
    }

    String kind() { return kind; }

    /** Each name with how often it came, in the order of the first one. */
    @Override public String toString() {
        java.util.Map<String, Integer> names = new java.util.LinkedHashMap<>();
        for (WorldEffect value : values) names.merge(value.name(), 1, Integer::sum);
        return names.isEmpty() ? "no " + kind : names.toString();
    }
}
