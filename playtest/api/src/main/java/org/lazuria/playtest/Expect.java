package org.lazuria.playtest;

import java.util.Collection;
import java.util.function.Consumer;
import worldline.api.WorldlineEvidence;

/** Static assertion entrypoint. */
public final class Expect {
    private Expect() {}
    public static BehaviorExpectation expect(WorldlineEvidence actual) {
        return new BehaviorExpectation(actual);
    }
    public static BlockExpectation expect(BlockAt actual) { return new BlockExpectation(actual); }
    public static PlayerExpectation expect(Player actual) { return new PlayerExpectation(actual.context(), actual); }
    public static PlayerInventoryExpectation expect(PlayerInventory actual) {
        return new PlayerInventoryExpectation(actual);
    }
    public static EntityExpectation expect(Entity actual) { return new EntityExpectation(actual.context(), actual); }
    public static RegionExpectation expect(Region actual) { return new RegionExpectation(actual); }
    public static DroppedItemsExpectation expect(DroppedItems actual) { return new DroppedItemsExpectation(actual); }
    public static WorldEffectsExpectation expect(WorldEffects actual) { return new WorldEffectsExpectation(actual); }
    public static ChunkExpectation expect(ChunkAt actual) { return new ChunkExpectation(actual); }
    public static <E> ListExpectation<E> expect(Collection<E> actual) { return new ListExpectation<>(actual); }
    /** A value read once. For one that later ticks change, give a lambda: {@code expect(() -> value)}. */
    public static TankExpectation expect(Tank actual) { return new TankExpectation(actual); }
    public static EnergyExpectation expect(EnergyPort actual) { return new EnergyExpectation(actual); }
    public static <T> Expectation<T> expect(T actual) { return new Expectation<>(actual); }
    /** A value read for each check, and again after every tick of {@code within} and {@code throughout}. */
    public static <T> LiveExpectation<T> expect(CheckedValue<T> value) { return new LiveExpectation<>(value); }

    /** A precondition: a miss reports a setup failure. */
    public static BlockExpectation given(BlockAt actual) { return expect(actual).asSetup(); }
    public static PlayerExpectation given(Player actual) { return expect(actual).asSetup(); }
    public static PlayerInventoryExpectation given(PlayerInventory actual) { return expect(actual).asSetup(); }
    public static EntityExpectation given(Entity actual) { return expect(actual).asSetup(); }
    public static RegionExpectation given(Region actual) { return expect(actual).asSetup(); }
    public static DroppedItemsExpectation given(DroppedItems actual) { return expect(actual).asSetup(); }
    public static ChunkExpectation given(ChunkAt actual) { return expect(actual).asSetup(); }
    public static TankExpectation given(Tank actual) { return expect(actual).asSetup(); }
    public static EnergyExpectation given(EnergyPort actual) { return expect(actual).asSetup(); }

    public static <T> Expectation<T> given(T actual) { return expect(actual).asSetup(); }

    /** The checks on it run once, when the test body returns. */
    public static BlockExpectation expectAtEnd(BlockAt actual) { return expect(actual).asLast(); }
    public static PlayerExpectation expectAtEnd(Player actual) { return expect(actual).asLast(); }
    public static RegionExpectation expectAtEnd(Region actual) { return expect(actual).asLast(); }
    public static DroppedItemsExpectation expectAtEnd(DroppedItems actual) { return expect(actual).asLast(); }
    /** For something that reads the game itself, such as what {@code ctx.ext(type)} gives. */
    public static <T> LiveExpectation<T> expectAtEnd(T actual) { return expectAtEnd(() -> actual); }
    public static <T> LiveExpectation<T> expectAtEnd(CheckedValue<T> value) { return expect(value).asLast(); }

    /** Runs every {@code s.expect} in the block, then fails once with all that failed. */
    public static void softly(Consumer<Soft> checks) {
        if (checks == null) throw new NullPointerException("checks");
        GameContext context = GameContext.active();
        if (context != null) context.flush();
        Soft soft = new Soft();
        checks.accept(soft);
        if (context != null) context.flush();
        soft.finish();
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
