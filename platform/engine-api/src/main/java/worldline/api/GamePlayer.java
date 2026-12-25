package worldline.api;

import java.util.List;

/** Stable neutral automation surface for the controlled local player. */
public interface GamePlayer extends GameEntity {
    String username();

    int health();

    int selectedHotbarSlot();

    void selectHotbarSlot(int slot);

    /** Read-only main, armor, and cursor totals. Not inventory manipulation. */
    ItemCensus items();

    /**
     * Adds {@code count} items of a legacy item id to the main inventory using
     * vanilla stack merging. Bounded counts fail closed on overflow.
     */
    default void give(int itemId, int count) {
        throw new UnsupportedOperationException("give is not supported by this runtime");
    }

    /** Height of {@link #position()} above the player's feet. */
    default double eyeHeight() {
        throw new UnsupportedOperationException("eye height is not supported by this runtime");
    }

    /** Turns the head: yaw 0 looks south (+z), 90 west; pitch 90 looks down, -90 up. */
    default void look(float yaw, float pitch) {
        throw new UnsupportedOperationException("turning the player is not supported by this runtime");
    }

    default float yaw() {
        throw new UnsupportedOperationException("the player's yaw is not supported by this runtime");
    }

    default float pitch() {
        throw new UnsupportedOperationException("the player's pitch is not supported by this runtime");
    }

    /** The stack in the selected hotbar slot, or null when the hand is empty. */
    default RemoteItemStack heldItem() {
        throw new UnsupportedOperationException("the held item is not supported by this runtime");
    }

    /** The 36 inventory slots, hotbar first, and the four of the armor from the boots up; null is empty. */
    default List<RemoteItemStack> slots() {
        throw new UnsupportedOperationException("inventory slots are not supported by this runtime");
    }

    /** Replaces one of {@link #slots()}; a null stack empties it. */
    default void setSlot(int slot, RemoteItemStack stack) {
        throw new UnsupportedOperationException("inventory slots are not supported by this runtime");
    }

    default WearCensus wear() {
        return WearCensus.empty();
    }
}
