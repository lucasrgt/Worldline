package org.lazuria.playtest;

/** The energy a machine holds, in the unit of its mod, read when asked. */
public final class EnergyPort {
    private final BlockAt block;

    EnergyPort(BlockAt block) { this.block = block; adapter(); }

    /** Fails when the machine has no room for all of it. */
    public EnergyPort charge(int amount) {
        if (amount < 1) throw new IllegalArgumentException("amount must be at least 1, not " + amount);
        block.context().flush();
        int taken = adapter().charge(block, port(), amount);
        if (taken != amount) throw new IllegalStateException(block.context().machines().name(block) + " took " + taken
                + " of " + amount + " energy: it stores " + stored());
        return this;
    }

    public int stored() { return adapter().stored(block, port()); }

    BlockAt block() { return block; }

    private int port() {
        MachineMap map = block.context().machines().find(block);
        return map == null ? 0 : map.energy();
    }

    private EnergyAdapter adapter() {
        EnergyAdapter found = block.context().registry().energy(block);
        if (found == null) throw Registry.uncovered("energy", block);
        return found;
    }
}
