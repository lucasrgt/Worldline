package org.lazuria.playtest;

/** Assertions on one tank of a machine. */
public final class TankExpectation extends HandleChecks<Tank, TankExpectation> {
    TankExpectation(Tank actual) { super(actual); }

    @Override TankExpectation self() { return this; }
    @Override String subject() { return "tank"; }

    public TankExpectation contains(Fluid fluid) { return contains(fluid, 1); }

    /** Passes when the tank holds at least {@code amount} of the fluid. */
    public TankExpectation contains(Fluid fluid, int amount) {
        if (fluid == null) throw new NullPointerException("fluid");
        return check(() -> {
            if (fluid.equals(actual.fluid()) && actual.amount() >= amount) return;
            throw new WorldlineAssertionError(actual + " has too little " + fluid, "at least " + amount + " mB of "
                    + fluid, actual.held() + actual.others());
        });
    }

    public TankExpectation isEmpty() {
        return check(() -> {
            if (actual.amount() != 0) throw new WorldlineAssertionError(actual + " is not empty", "0 mB",
                    actual.held() + actual.others());
        });
    }
}
