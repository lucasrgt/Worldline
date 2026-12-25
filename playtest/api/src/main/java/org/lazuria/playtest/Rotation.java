package org.lazuria.playtest;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** How far a fixture is turned, clockwise as seen from above. */
public enum Rotation {
    NONE(0), RIGHT(90), HALF(180), LEFT(270);

    /** The four rotations, for {@code rotations(ALL)}. */
    public static final List<Rotation> ALL = Collections.unmodifiableList(Arrays.asList(values()));
    private final int degrees;

    Rotation(int degrees) { this.degrees = degrees; }

    public int degrees() { return degrees; }
    int quarters() { return ordinal(); }

    /** Where a position of a box {@code width} wide and {@code depth} deep goes when the box turns. */
    Pos turn(int x, int y, int z, int width, int depth) {
        switch (this) {
            case RIGHT: return new Pos(depth - 1 - z, y, x);
            case HALF: return new Pos(width - 1 - x, y, depth - 1 - z);
            case LEFT: return new Pos(z, y, width - 1 - x);
            default: return new Pos(x, y, z);
        }
    }

    /** The way back of {@link #turn}, with the size the box had before it turned. */
    Pos back(int x, int y, int z, int width, int depth) {
        switch (this) {
            case RIGHT: return new Pos(z, y, depth - 1 - x);
            case HALF: return new Pos(width - 1 - x, y, depth - 1 - z);
            case LEFT: return new Pos(width - 1 - z, y, x);
            default: return new Pos(x, y, z);
        }
    }
}
