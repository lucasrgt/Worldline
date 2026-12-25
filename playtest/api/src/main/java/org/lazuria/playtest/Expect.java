package org.lazuria.playtest;

import worldline.api.WorldlineEvidence;

/** Static assertion entrypoint. */
public final class Expect {
    private Expect() {}
    public static BehaviorExpectation expect(WorldlineEvidence actual) {
        return new BehaviorExpectation(actual);
    }
    public static BlockExpectation expect(BlockAt actual) { return new BlockExpectation(actual); }
    public static DroppedItemsExpectation expect(DroppedItems actual) { return new DroppedItemsExpectation(actual); }
    public static PlayerInventoryExpectation expect(PlayerInventory actual) {
        return new PlayerInventoryExpectation(actual);
    }
    public static WorldEffectsExpectation expect(WorldEffects actual) { return new WorldEffectsExpectation(actual); }
    public static ChunkExpectation expect(ChunkAt actual) { return new ChunkExpectation(actual); }
    /** A precondition: a miss reports a setup failure. */
    public static GivenBlock given(BlockAt actual) { return new GivenBlock(actual); }
    public static <T> Expectation<T> expect(T actual) { return new Expectation<>(actual); }
    public static <T> ChangeExpectation<T> expect(CheckedValue<T> sample) {
        if (sample == null) throw new NullPointerException("sample");
        return new ChangeExpectation<>(sample);
    }
    public static void expectThrown(Class<? extends RuntimeException> type, Runnable action) {
        if (type == null || action == null) throw new NullPointerException("thrown expectation");
        try {
            action.run();
        } catch (RuntimeException error) {
            if (type.isInstance(error)) return;
            throw new WorldlineAssertionError("unexpected exception type", type, error.getClass());
        }
        throw new WorldlineAssertionError("expected exception was not thrown", type, null);
    }
}
