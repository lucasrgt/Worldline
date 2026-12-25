package worldline.api;

/** Controlled lifecycle with stable game-domain automation access. */
public interface AutomatedMinecraftRuntime extends MinecraftRuntime {
    GameWorld world();

    GamePlayer player();

    /** The client's keyboard and mouse. */
    default GameInput input() {
        throw new UnsupportedOperationException("keyboard and mouse input is not supported by this runtime");
    }
}
