package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** The {@code s} of {@code softly(s -> ...)}: every {@code s.expect} runs, and the test fails once with all of them. */
public final class Soft {
    private final List<Throwable> failures = new ArrayList<>();
    private int total;

    Soft() {}

    public BlockExpectation expect(BlockAt actual) { return own(Expect.expect(actual)); }
    public PlayerExpectation expect(Player actual) { return own(Expect.expect(actual)); }
    public PlayerInventoryExpectation expect(PlayerInventory actual) { return own(Expect.expect(actual)); }
    public EntityExpectation expect(Entity actual) { return own(Expect.expect(actual)); }
    public RegionExpectation expect(Region actual) { return own(Expect.expect(actual)); }
    public DroppedItemsExpectation expect(DroppedItems actual) { return own(Expect.expect(actual)); }
    public WorldEffectsExpectation expect(WorldEffects actual) { return own(Expect.expect(actual)); }
    public ChunkExpectation expect(ChunkAt actual) { return own(Expect.expect(actual)); }
    public TankExpectation expect(Tank actual) { return own(Expect.expect(actual)); }
    public EnergyExpectation expect(EnergyPort actual) { return own(Expect.expect(actual)); }
    public <E> ListExpectation<E> expect(Collection<E> actual) { return own(Expect.expect(actual)); }
    public <T> Expectation<T> expect(T actual) { return own(Expect.expect(actual)); }
    public <T> LiveExpectation<T> expect(CheckedValue<T> actual) { return own(Expect.expect(actual)); }

    private <C extends Checks<C>> C own(C checks) { total++; return checks.softly(this); }

    void add(Throwable failure) { failures.add(failure); }

    void finish() {
        if (failures.isEmpty()) return;
        StringBuilder text = new StringBuilder(failures.size() + " of " + total + " soft assertions failed");
        for (int index = 0; index < failures.size(); index++) {
            Throwable failure = failures.get(index);
            text.append("\n   ").append(index + 1).append(") ").append(failure.getMessage());
            if (failure instanceof WorldlineAssertionError)
                text.append("\n      Expected  ").append(((WorldlineAssertionError) failure).expected())
                        .append("\n      Received  ").append(((WorldlineAssertionError) failure).received());
            if (failure.getStackTrace().length > 0) text.append("\n      Source  ")
                    .append(failure.getStackTrace()[0].getFileName()).append(':')
                    .append(failure.getStackTrace()[0].getLineNumber());
        }
        WorldlineAssertionError all = new WorldlineAssertionError(text.toString(), total + " passed",
                (total - failures.size()) + " passed");
        all.setStackTrace(failures.get(0).getStackTrace());
        throw all;
    }
}
