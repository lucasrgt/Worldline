package worldline.api;

/** Controlled lifecycle with stable game-domain automation access. */
public interface AutomatedMinecraftRuntime extends MinecraftRuntime {
    GameWorld world();

    GamePlayer player();

    /** The client's keyboard and mouse. */
    default GameInput input() {
        throw new UnsupportedOperationException("keyboard and mouse input is not supported by this runtime");
    }

    /** Writes the world and the player, as the game's own save does. */
    default void saveWorld() {
        throw new UnsupportedOperationException("saving the world is not supported by this runtime");
    }

    /** Saves, leaves the world and loads it again from what was saved; ticks go on counting. */
    default void reopenWorld() {
        throw new UnsupportedOperationException("reopening the world is not supported by this runtime");
    }
}
