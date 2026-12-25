package org.lazuria.playtest.vanilla;

import org.lazuria.playtest.Fluid;

/** The fluids of the game. */
public final class Fluids {
    public static final Fluid WATER = new Fluid(Blocks.NAMESPACE + "water");
    public static final Fluid LAVA = new Fluid(Blocks.NAMESPACE + "lava");

    private Fluids() {}
}
