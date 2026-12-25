package org.lazuria.playtest;

/** A fluid or a gas by its key, such as {@code examplemod:steam}; the mod's adapter knows what it is in the game. */
public final class Fluid {
    private final String key;

    public Fluid(String key) {
        if (key == null || !key.matches("[^\\s:]+:\\S+"))
            throw new IllegalArgumentException("invalid fluid key: " + key);
        this.key = key;
    }

    public String key() { return key; }
    @Override public boolean equals(Object other) { return other instanceof Fluid && ((Fluid) other).key.equals(key); }
    @Override public int hashCode() { return key.hashCode(); }
    @Override public String toString() { return key; }
}
