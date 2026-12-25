package org.lazuria.playtest;

/**
 * Reads and fills the tanks of the machines that one mod's liquids or gas API knows. An extension registers it
 * with {@link Registry#fluids} or {@link Registry#gases}.
 */
public interface FluidAdapter {
    boolean covers(BlockAt block);
    /** What the tank with that number holds, or null when it is empty. */
    Fluid fluid(BlockAt block, int tank);
    int amount(BlockAt block, int tank);
    /** Returns how much went in. */
    int fill(BlockAt block, int tank, Fluid fluid, int amount);
}
