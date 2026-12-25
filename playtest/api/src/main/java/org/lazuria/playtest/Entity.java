package org.lazuria.playtest;

import java.util.Map;
import worldline.api.GameEntity;
import worldline.api.GamePosition;

/** One entity of this test's world; every read sees it as it is now. */
public final class Entity {
    /** Feet sink a little into farmland and soul sand; the entity still stands in the block above. */
    private static final double SUNK = 0.13D;
    private final GameContext context;
    private final EntityType type;
    private final GameEntity entity;

    Entity(GameContext context, EntityType type, GameEntity entity) {
        this.context = context; this.type = type; this.entity = entity;
    }

    public EntityType type() { return type; }
    public int id() { return entity.id(); }
    public boolean alive() { context.flush(); return entity.alive(); }
    public boolean burning() { context.flush(); return entity.burning(); }
    public boolean onGround() { context.flush(); return entity.onGround(); }

    /** The middle of the entity's underside. */
    public GamePosition position() { context.flush(); return entity.feet(); }

    /** The block the entity stands in. */
    public Pos pos() { return standing(position()); }

    /** The health of a mob in half hearts; fails for an entity without health. */
    public int health() {
        Object health = nbt("Health");
        if (health instanceof Integer) return (Integer) health;
        throw new IllegalStateException(type.key() + " has no health");
    }

    /** One value of what the entity saves, such as {@code nbt("Fire")}; see {@link TileEntityAt#nbt(String)}. */
    public Object nbt(String path) { return TileEntityAt.step(nbt(), path); }
    public Map<String, Object> nbt() { context.flush(); return context.runtime().world().savedData(entity); }

    /** Takes the entity out of the world without killing it. */
    public void remove() { context.flush(); context.runtime().world().remove(entity); }

    GameContext context() { return context; }

    /** The neutral runtime handle, for the methods this class does not repeat. */
    public GameEntity gameEntity() { return entity; }

    static Pos standing(GamePosition feet) {
        return new Pos((int) Math.floor(feet.x()), (int) Math.floor(feet.y() + SUNK), (int) Math.floor(feet.z()));
    }

    static String where(GamePosition feet) {
        return "at " + standing(feet) + String.format(java.util.Locale.ROOT, ", feet %.2f %.2f %.2f",
                feet.x(), feet.y(), feet.z());
    }

    @Override public String toString() { return type.key() + " " + where(position()); }
}
