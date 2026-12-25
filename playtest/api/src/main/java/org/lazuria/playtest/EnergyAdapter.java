package org.lazuria.playtest;

/**
 * Reads and charges the machines that one mod's energy API knows, in the unit of that API. An extension
 * registers it with {@link Registry#energy}.
 */
public interface EnergyAdapter {
    boolean covers(BlockAt block);
    int stored(BlockAt block, int port);
    /** Returns how much went in. */
    int charge(BlockAt block, int port, int amount);
}
