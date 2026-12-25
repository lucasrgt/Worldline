package org.lazuria.playtest;

/** The world of this test on disk, as {@code ctx.save()} just wrote it. */
public final class WorldSave {
    private final GameContext context;

    WorldSave(GameContext context) { this.context = context; }

    /**
     * Leaves the world and loads it again from the save, as a player who quits to the title and comes
     * back. {@code ctx} and its block handles go on working and {@link GameContext#ticks()} goes on
     * counting; entity handles from before belong to the world that was left.
     */
    public WorldSave reopen() {
        context.flush();
        context.runtime().reopenWorld();
        return this;
    }
}
