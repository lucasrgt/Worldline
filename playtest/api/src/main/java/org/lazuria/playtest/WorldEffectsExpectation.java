package org.lazuria.playtest;

/** Assertions on the sounds or particles of the world. */
public final class WorldEffectsExpectation extends LiveChecks<WorldEffectsExpectation> {
    private final WorldEffects actual;

    WorldEffectsExpectation(WorldEffects actual) {
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    @Override WorldEffectsExpectation self() { return this; }
    @Override String subject() { return actual.kind(); }

    /** Passes when the name came at least once. */
    public WorldEffectsExpectation toContain(String name) {
        return check(() -> {
            if (actual.count(name) == 0) throw new WorldlineAssertionError(actual.kind() + " do not contain " + name,
                    name, actual.toString());
        });
    }

    /** Passes when the name came exactly {@code count} times. */
    public WorldEffectsExpectation toContain(String name, int count) {
        return check(() -> {
            if (actual.count(name) != count) throw new WorldlineAssertionError(actual.kind() + " do not contain "
                    + name + " " + count + " times", count + " " + name, actual.toString());
        });
    }

    public WorldEffectsExpectation notToContain(String name) {
        return checkNot(() -> {
            if (actual.count(name) > 0) throw new WorldlineAssertionError(actual.kind() + " contain " + name,
                    "no " + name, actual.toString());
        });
    }

    public WorldEffectsExpectation toBeEmpty() {
        return checkNot(() -> {
            if (actual.count() > 0) throw new WorldlineAssertionError("the world sent out " + actual.kind(),
                    "no " + actual.kind(), actual.toString());
        });
    }
}
