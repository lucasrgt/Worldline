package worldline.api;

/** One sound or particle that a world sent out: its name, its place and the client tick. */
public final class WorldEffect {
    private final String name;
    private final GamePosition position;
    private final float volume, pitch;
    private final int tick;

    public WorldEffect(String name, GamePosition position, float volume, float pitch, int tick) {
        if (name == null || position == null) throw new NullPointerException("effect");
        this.name = name; this.position = position; this.volume = volume; this.pitch = pitch; this.tick = tick;
    }

    /** The name the game uses, such as {@code random.door_open} or {@code smoke}. */
    public String name() { return name; }
    public GamePosition position() { return position; }
    /** The volume of a sound; 0 for a particle. */
    public float volume() { return volume; }
    /** The pitch of a sound; 0 for a particle. */
    public float pitch() { return pitch; }
    public int tick() { return tick; }

    @Override public String toString() {
        return name + " at (" + position.x() + ", " + position.y() + ", " + position.z() + ") in tick " + tick;
    }
}
