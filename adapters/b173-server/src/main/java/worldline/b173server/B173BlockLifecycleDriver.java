package worldline.b173server;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import worldline.api.BlockFace;
import worldline.api.BlockLifecycleDriver;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.RemoteDroppedItem;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteWorldView;

/** Fresh-login lifecycle driver over a caller-owned official server. */
public final class B173BlockLifecycleDriver implements BlockLifecycleDriver {
    private final B173DedicatedServer server;
    private final Supplier<B173WireClient> sessions;
    private B173WireClient session;
    private ReloadBoundary boundary;
    private boolean breaking;

    public B173BlockLifecycleDriver(B173DedicatedServer server, B173WireClient connectedSession,
            Supplier<B173WireClient> sessions) {
        this.server = Objects.requireNonNull(server, "server");
        this.session = Objects.requireNonNull(connectedSession, "connectedSession");
        this.sessions = Objects.requireNonNull(sessions, "sessions");
    }

    @Override public RemoteInventoryView inventory() { return session.inventory(); }
    @Override public void selectHeldSlot(int slot) { session.selectHeldSlot(slot); }
    @Override public void placeHeldBlock(BlockPosition support, BlockFace face) {
        session.placeHeldBlock(support, face);
    }
    @Override public void useHeldPlacementItem(BlockPosition support, BlockFace face) {
        session.useHeldItemOnBlock(support, face);
    }
    @Override public void beginBreak(BlockPosition position) { session.beginBreak(position); breaking = true; }
    @Override public void finishBreak(BlockPosition position) { session.finishBreak(position); }
    /**
     * The actor stands on the arena, so every tick of a dig reports onGround as a standing vanilla client
     * does: EntityPlayer divides dig speed by five while airborne, which made the obsidian row take 1500
     * ticks instead of 300. A break transition is polled on such ticks rather than on the airborne pulse.
     */
    @Override public RemoteWorldView awaitBlock(BlockPosition position, BlockState expected) {
        if (!breaking) return session.awaitBlock(position, expected);
        breaking = false;
        for (int tick = 0; tick < 2400; tick++) {
            RemoteWorldView view = session.sustainTicks(1, true);
            if (view.containsChunk(Math.floorDiv(position.x(), 16), Math.floorDiv(position.z(), 16))
                    && expected.equals(view.blockAt(position.x(), position.y(), position.z()))) return view;
        }
        return session.awaitBlock(position, expected);
    }
    @Override public RemoteWorldView sustainTicks(int ticks) { return session.sustainTicks(ticks, breaking); }
    @Override public List<RemoteDroppedItem> droppedItems() { return session.droppedItems(); }

    @Override public void saveAndReload() {
        session.close();
        try {
            B173FixtureSupport.awaitPlayers(server, 0);
            server.save();
            session = Objects.requireNonNull(sessions.get(), "reconnected session");
            session.connect();
            session.synchronizePose();
            session.awaitInventory();
            boundary = ReloadBoundary.FRESH_LOGIN;
        } catch (Exception error) {
            throw new IllegalStateException("fresh-login block reload failed", error);
        }
    }

    @Override public ReloadBoundary reloadBoundary() {
        if (boundary == null) throw new IllegalStateException("no reload has completed");
        return boundary;
    }

    @Override public void close() { session.close(); }
}
