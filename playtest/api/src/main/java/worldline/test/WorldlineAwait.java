package worldline.test;

import java.util.function.Predicate;
import java.util.function.Supplier;
import org.lazuria.playtest.AwaitTelemetry;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteItemStack;
import worldline.api.RemoteWorldView;

/** The pre-2.0 polling helper that frozen evidence names. New code uses {@link org.lazuria.playtest.WorldlineAwait}. */
public final class WorldlineAwait {
    private final org.lazuria.playtest.WorldlineAwait delegate;

    public WorldlineAwait(int maximumPolls) { delegate = new org.lazuria.playtest.WorldlineAwait(maximumPolls); }

    public RemoteInventoryView awaitSlot(Supplier<RemoteInventoryView> probe, int slot, RemoteItemStack expected) {
        return delegate.awaitSlot(probe, slot, expected);
    }

    public RemoteWorldView awaitBlock(Supplier<RemoteWorldView> probe, BlockPosition position, BlockState expected) {
        return delegate.awaitBlock(probe, position, expected);
    }

    public <T> T awaitEntity(Supplier<T> probe, Predicate<T> accepted, String description) {
        return delegate.awaitEntity(probe, accepted, description);
    }

    public <T> T observeWindow(Supplier<T> probe, int ticks) { return delegate.observeWindow(probe, ticks); }

    public AwaitTelemetry telemetry() { return delegate.telemetry(); }
}
