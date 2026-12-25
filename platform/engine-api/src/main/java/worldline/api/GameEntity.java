package worldline.api;

/** Stable neutral handle to an active game entity. */
public interface GameEntity {
    int id();

    String type();

    GamePosition position();

    boolean alive();

    void teleport(GamePosition position);

    /** The middle of the entity's underside. */
    default GamePosition feet() { return position(); }

    default boolean onGround() {
        throw new UnsupportedOperationException("ground contact is not supported by this runtime");
    }

    default boolean burning() {
        throw new UnsupportedOperationException("burning is not supported by this runtime");
    }

    /** The name the game saves this kind of entity under, such as {@code Pig}, or null when it has none. */
    default String savedName() { return null; }
}
