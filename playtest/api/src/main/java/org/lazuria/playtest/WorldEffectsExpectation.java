package org.lazuria.playtest;

/** Assertions on the sounds or particles of the world. */
public final class WorldEffectsExpectation {
    private final WorldEffects actual;

    WorldEffectsExpectation(WorldEffects actual) {
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    /** Passes when the name came at least once. */
    public WorldEffectsExpectation toContain(String name) {
        if (actual.count(name) > 0) return this;
        throw new WorldlineAssertionError(actual.kind() + " do not contain " + name, name, actual.toString());
    }

    /** Passes when the name came exactly {@code count} times. */
    public WorldEffectsExpectation toContain(String name, int count) {
        if (actual.count(name) == count) return this;
        throw new WorldlineAssertionError(actual.kind() + " do not contain " + name + " " + count + " times",
                count + " " + name, actual.toString());
    }

    public WorldEffectsExpectation notToContain(String name) { return toContain(name, 0); }

    public WorldEffectsExpectation toBeEmpty() {
        if (actual.count() == 0) return this;
        throw new WorldlineAssertionError("the world sent out " + actual.kind(), "no " + actual.kind(),
                actual.toString());
    }
}
