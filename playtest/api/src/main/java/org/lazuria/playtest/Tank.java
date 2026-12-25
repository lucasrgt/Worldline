package org.lazuria.playtest;

/** One fluid or gas tank of a machine by the name its machine map gives it, read when asked. */
public final class Tank {
    private final BlockAt block;
    private final String name;
    private final boolean gas;

    Tank(BlockAt block, String name, boolean gas) { this.block = block; this.name = name; this.gas = gas; port(); }

    /** Fails when the tank has no room for all of it. */
    public Tank fill(Fluid fluid, int amount) {
        if (fluid == null) throw new NullPointerException("fluid");
        if (amount < 1) throw new IllegalArgumentException("amount must be at least 1, not " + amount);
        block.context().flush();
        int taken = adapter().fill(block, port(), fluid, amount);
        if (taken != amount) throw new IllegalStateException(this + " took " + taken + " of " + amount + " mB of "
                + fluid + ": it holds " + held());
        return this;
    }

    /** Null when the tank is empty. */
    public Fluid fluid() { return amount() == 0 ? null : adapter().fluid(block, port()); }
    public int amount() { return adapter().amount(block, port()); }

    BlockAt block() { return block; }

    String held() {
        int amount = amount();
        return amount == 0 ? "0 mB" : amount + " mB of " + fluid();
    }

    /** The other ports of the machine, which often tell why a tank is not as expected. */
    String others() {
        StringBuilder all = new StringBuilder();
        MachineMap map = block.context().machines().of(block);
        for (String table : new String[] {"tanks", "gases"}) for (String other : map.names(table)) {
            Tank tank = new Tank(block, other, table.equals("gases"));
            if (other.equals(name) && tank.gas == gas || !tank.covered()) continue;
            all.append(all.length() == 0 ? "" : ", ").append(other).append(' ').append(tank.amount()).append(" mB");
        }
        if (map.names("energy").iterator().hasNext() && block.context().registry().energy(block) != null)
            all.append(all.length() == 0 ? "" : ", ").append("energy ").append(block.energy().stored());
        return all.length() == 0 ? "" : " (" + all + ")";
    }

    private boolean covered() { return block.context().registry().tanks(block, gas) != null; }

    private int port() {
        Machines machines = block.context().machines();
        return machines.of(block).port(gas ? "gases" : "tanks", gas ? "gas tank" : "tank", machines.name(block), name);
    }

    private FluidAdapter adapter() {
        FluidAdapter found = block.context().registry().tanks(block, gas);
        if (found == null) throw Registry.uncovered(gas ? "gas" : "liquids", block);
        return found;
    }

    @Override public String toString() { return (gas ? "gas tank \"" : "tank \"") + name + "\""; }
}
