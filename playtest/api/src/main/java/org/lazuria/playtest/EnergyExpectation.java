package org.lazuria.playtest;

/** Assertions on the energy of a machine. */
public final class EnergyExpectation extends HandleChecks<EnergyPort, EnergyExpectation> {
    EnergyExpectation(EnergyPort actual) { super(actual); }

    @Override EnergyExpectation self() { return this; }
    @Override String subject() { return "energy"; }

    public EnergyExpectation hasStored(int amount) {
        return check(() -> {
            int stored = actual.stored();
            if (stored != amount) throw new WorldlineAssertionError("the stored energy differs at "
                    + actual.block().context().name(actual.block().pos()), amount, stored);
        });
    }
}
