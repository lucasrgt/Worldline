package org.lazuria.playtest;

import java.util.List;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockFace;
import worldline.api.BlockPosition;
import worldline.api.GamePlayer;
import worldline.api.GamePosition;
import worldline.api.GameWorld;
import worldline.api.RemoteItemStack;

/** The actions of a {@link GameContext} on its world; one that finds the wrong block fails there. */
final class WorldActions {
    private static final int HOTBAR_AND_MAIN = 36;
    private final GameContext context;
    private final GameWorld world;

    WorldActions(GameContext context) { this.context = context; world = context.runtime().world(); }

    /** Clicks with an empty hand; what the hand held comes back after the click. */
    void use(Pos at, BlockFace face) {
        GamePlayer player = context.runtime().player();
        int slot = player.selectedHotbarSlot();
        RemoteItemStack held = player.slots().get(slot);
        player.setSlot(slot, null);
        try { click("useBlock", at, face); }
        finally {
            RemoteItemStack got = player.slots().get(slot);
            player.setSlot(slot, held == null ? got : held);
            if (held != null && got != null) player.setSlot(free(player.slots()), got);
        }
    }

    /** Clicks with an item, whose result stays in the hand. */
    void use(Pos at, ItemType item, BlockFace face) {
        if (item == null) throw new NullPointerException("item");
        GamePlayer player = context.runtime().player();
        player.setSlot(player.selectedHotbarSlot(), new RemoteItemStack(item.legacyId(), 1, item.damage()));
        click("useBlock", at, face);
    }

    void press(String action, Pos at, Blocks block, String name) {
        if (!block.matches(world.block(at))) throw wrong(action, at, "a " + name);
        use(at, (BlockFace) null);
    }

    private void click(String action, Pos at, BlockFace face) {
        if (world.block(at).legacyId() == 0) throw wrong(action, at, "a block");
        world.useBlock(at, face);
    }

    void pulse(Pos at, int ticks) {
        if (ticks < 1) throw new IllegalArgumentException("a pulse lasts at least 1 tick");
        BlockPosition source = world.power(at);
        if (source == null) throw wrong("pulseRedstone", at,
                "a solid block with a free side, or an empty place beside or above one");
        context.rules().pulse(source, ticks);
    }

    void randomTick(Pos at) {
        if (!world.randomTick(at)) throw wrong("forceRandomTick", at, "a block with random ticks");
    }

    void scheduledTick(Pos at) {
        if (!world.scheduledTick(at)) throw failed("forceScheduledTick at " + at + ": no scheduled tick pending");
    }

    Entity spawn(EntityType type, Pos at) {
        if (type == null) throw new NullPointerException("type");
        return new Entity(context, type, world.spawn(type.type(),
                new GamePosition(at.x() + 0.5D, at.y(), at.z() + 0.5D)));
    }

    private static int free(List<RemoteItemStack> slots) {
        for (int slot = 0; slot < HOTBAR_AND_MAIN; slot++) if (slots.get(slot) == null) return slot;
        throw new IllegalStateException("the inventory has no free slot for what the click gave");
    }

    private IllegalStateException wrong(String action, Pos at, String expected) {
        return failed(action + " at " + at + ": expected " + expected + ", found " + Blocks.describe(world.block(at)));
    }

    private static IllegalStateException failed(String message) {
        IllegalStateException failure = new IllegalStateException(message);
        failure.setStackTrace(GameContext.origin());
        return failure;
    }
}
