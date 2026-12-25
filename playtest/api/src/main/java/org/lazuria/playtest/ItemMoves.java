package org.lazuria.playtest;

import java.util.List;
import worldline.api.GamePlayer;
import worldline.api.GameWorld;
import worldline.api.RemoteItemStack;

/** Moves items between the player's 36 slots and a container, as shift and clicks in its screen can. */
final class ItemMoves {
    private static final int SLOTS = 36;
    private final GameWorld world;
    private final GamePlayer player;

    ItemMoves(GameContext context) { world = context.runtime().world(); player = context.runtime().player(); }

    /** Returns how many went in: what the player has, up to {@code count} and to the room in the slot. */
    int put(Container container, int slot, ItemType item, int count) {
        int moved = 0;
        List<RemoteItemStack> slots = player.slots();
        for (int from = 0; from < SLOTS && moved < count; from++) {
            RemoteItemStack held = slots.get(from), there = container.stack(slot);
            if (held == null || !Stack.from(held).is(item)) continue;
            int taken = Math.min(Math.min(held.count(), count - moved), room(there, held));
            if (taken == 0) continue;
            container.stack(slot, with(held, taken + (there == null ? 0 : there.count())));
            player.setSlot(from, with(held, held.count() - taken));
            moved += taken;
        }
        return moved;
    }

    /** Returns how many went out: the rest stays when the inventory is full. */
    int take(Container container, int slot) {
        RemoteItemStack there = container.stack(slot);
        if (there == null) return 0;
        int left = there.count();
        for (boolean empty : new boolean[] {false, true}) for (int to = 0; to < SLOTS && left > 0; to++) {
            RemoteItemStack held = player.slots().get(to);
            if (empty != (held == null)) continue;
            int taken = Math.min(left, room(held, there));
            if (taken == 0) continue;
            player.setSlot(to, with(there, taken + (held == null ? 0 : held.count())));
            left -= taken;
        }
        container.stack(slot, with(there, left));
        return there.count() - left;
    }

    private int room(RemoteItemStack there, RemoteItemStack added) {
        if (there == null) return world.itemLimit(added.legacyId());
        return there.legacyId() != added.legacyId() || there.damage() != added.damage() ? 0
                : Math.max(world.itemLimit(added.legacyId()) - there.count(), 0);
    }

    private static RemoteItemStack with(RemoteItemStack stack, int count) {
        return count == 0 ? null : new RemoteItemStack(stack.legacyId(), count, stack.damage());
    }
}
