package org.lazuria.playtest;

import worldline.api.GamePlayer;
import worldline.api.GamePosition;

/** The controlled local player of this test. */
public final class Player {
    private final GameContext context;
    private final GamePlayer player;

    Player(GameContext context, GamePlayer player) {
        if (context == null || player == null) throw new NullPointerException("player");
        this.context = context; this.player = player;
    }

    /** Moves the player so its feet stand at the bottom centre of the block at (x, y, z). */
    public Player moveTo(int x, int y, int z) { return moveTo(new Pos(x, y, z)); }
    public Player moveTo(Pos pos) {
        if (pos == null) throw new NullPointerException("pos");
        context.flush();
        player.teleport(new GamePosition(pos.x() + 0.5D, pos.y() + player.eyeHeight(), pos.z() + 0.5D));
        return this;
    }

    public PlayerInventory inventory() { context.flush(); return new PlayerInventory(player.items()); }
    public int health() { context.flush(); return player.health(); }
    public GamePosition position() { context.flush(); return player.position(); }

    /** The neutral runtime handle, for the methods this class does not repeat. */
    public GamePlayer gamePlayer() { return player; }
}
