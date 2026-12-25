package org.lazuria.playtest;

import java.util.List;
import java.util.Map;
import worldline.api.GameWorld;

/** The block entity at one position, read when asked. */
public final class TileEntityAt {
    private final GameWorld world;
    private final Pos position;

    TileEntityAt(GameWorld world, Pos position) { this.world = world; this.position = position; }

    /** The saved id of the block entity, such as {@code Furnace}, or null when there is none. */
    public String id() { return world.tileEntityId(position); }
    public boolean exists() { return id() != null; }

    /**
     * One value of what the block entity saves, such as {@code nbt("Text1")} of a sign or
     * {@code nbt("Items.0.id")} of a chest; null when it saves no such value. Byte, short and int
     * values are {@code Integer}; compounds are maps and lists are lists.
     */
    public Object nbt(String path) { return step(nbt(), path); }

    static Object step(Map<String, Object> data, String path) {
        if (path == null) throw new NullPointerException("path");
        Object value = data;
        for (String part : path.split("\\.", -1)) {
            if (value instanceof Map) value = ((Map<?, ?>) value).get(part);
            else if (value instanceof List && part.matches("[0-9]{1,6}")) {
                List<?> list = (List<?>) value;
                int index = Integer.parseInt(part);
                value = index < list.size() ? list.get(index) : null;
            } else return null;
        }
        return value;
    }

    /** All that the block entity saves; fails when there is none here. */
    public Map<String, Object> nbt() {
        Map<String, Object> data = world.savedData(position);
        if (data == null) throw new IllegalStateException(toString());
        return data;
    }

    /**
     * Replaces one value of what the block entity saves, such as {@code put("BurnTime", 200)}, and loads it
     * again. The key is one of {@link #nbt()}, and an {@code Integer} takes the type the key has in the game.
     */
    public TileEntityAt put(String key, Object value) {
        if (!nbt().containsKey(key)) throw new IllegalArgumentException(this + " saves no " + key + "; it saves "
                + String.join(", ", nbt().keySet()));
        world.setSavedData(position, java.util.Collections.singletonMap(key, value));
        return this;
    }

    @Override public String toString() {
        String id = id();
        return id == null ? "no block entity at " + position : id + " at " + position;
    }
}
