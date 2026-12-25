package org.lazuria.playtest;

import worldline.api.BlockState;

/** A slot by the role that the machine map of its block gives it. */
final class RoleSlot implements ContainerSlot {
    private final String role;
    private final int index;

    RoleSlot(String role, int index) {
        if (role == null || !role.matches("[a-z][a-z0-9_]*")) throw new IllegalArgumentException("invalid slot role: "
                + role);
        this.role = role; this.index = index;
    }

    @Override public int index(BlockAt block) {
        Machines machines = block.context().machines();
        return machines.of(block).slot(machines.name(block), role, index);
    }

    @Override public int index() { throw new IllegalStateException(this + " has a number only in a container"); }
    @Override public String container() { return "a block with a machine map"; }
    @Override public boolean belongsTo(BlockState block) { return true; }
    @Override public String toString() { return "slot(\"" + role + "\"" + (index < 0 ? "" : ", " + index) + ")"; }
}
