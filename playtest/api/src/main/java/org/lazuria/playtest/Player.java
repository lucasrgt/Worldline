package org.lazuria.playtest;

import worldline.api.GamePlayer;
import worldline.api.GamePosition;

/** The controlled local player of this test. */
public final class Player {
    private final GameContext context;

    Player(GameContext context) {
        if (context == null) throw new NullPointerException("context");
        this.context = context;
        gamePlayer();
    }

    /** Moves the player so its feet stand at the bottom centre of the block at (x, y, z). */
    public Player moveTo(int x, int y, int z) { return moveTo(new Pos(x, y, z)); }
    public Player moveTo(Pos pos) {
        if (pos == null) throw new NullPointerException("pos");
        context.flush();
        gamePlayer().teleport(new GamePosition(pos.x() + 0.5D, pos.y() + gamePlayer().eyeHeight(), pos.z() + 0.5D));
        return this;
    }

    /** Turns the head: yaw 0 looks south (+z) and 90 west; pitch 90 looks down and -90 up. */
    public Player look(double yaw, double pitch) {
        context.flush(); gamePlayer().look((float) yaw, (float) pitch); return this;
    }

    /** Looks at the centre of a block, so {@code ctx.input()} clicks land on it when it is in reach. */
    public Player lookAt(int x, int y, int z) { return lookAt(new Pos(x, y, z)); }
    public Player lookAt(BlockAt block) {
        if (block == null) throw new NullPointerException("block"); return lookAt(block.pos());
    }
    public Player lookAt(Pos pos) {
        if (pos == null) throw new NullPointerException("pos");
        GamePosition eyes = position();
        double x = pos.x() + 0.5D - eyes.x(), y = pos.y() + 0.5D - eyes.y(), z = pos.z() + 0.5D - eyes.z();
        return look(Math.toDegrees(Math.atan2(-x, z)), -Math.toDegrees(Math.atan2(y, Math.sqrt(x * x + z * z))));
    }
    public float yaw() { context.flush(); return gamePlayer().yaw(); }
    public float pitch() { context.flush(); return gamePlayer().pitch(); }

    /** Adds items to the inventory, as picking them up does. */
    public Player give(ItemType item) { return give(item, 1); }
    public Player give(ItemType item, int count) {
        if (item == null) throw new NullPointerException("item");
        context.flush(); gamePlayer().give(item.legacyId(), count); return this;
    }

    /** Selects a hotbar slot, 0 to 8. */
    public Player selectSlot(int slot) { context.flush(); gamePlayer().selectHotbarSlot(slot); return this; }
    public int selectedSlot() { context.flush(); return gamePlayer().selectedHotbarSlot(); }

    /** The stack in the hand; null when it is empty. */
    public Stack heldItem() { context.flush(); return Stack.from(gamePlayer().heldItem()); }

    public PlayerInventory inventory() { context.flush(); return new PlayerInventory(gamePlayer().items()); }
    public int health() { context.flush(); return gamePlayer().health(); }
    public GamePosition position() { context.flush(); return gamePlayer().position(); }

    /** The neutral runtime handle, for the methods this class does not repeat. */
    public GamePlayer gamePlayer() {
        GamePlayer player = context.runtime().player();
        if (player == null) throw new NullPointerException("player");
        return player;
    }
}
