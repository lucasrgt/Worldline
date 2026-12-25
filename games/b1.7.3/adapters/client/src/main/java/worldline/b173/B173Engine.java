package worldline.b173;

import net.minecraft.client.Minecraft;

/**
 * The client a {@link B173ClientBackend} drives: the controlled one this adapter builds, or the
 * official one, with its loader and mods, that a host process already runs.
 */
public interface B173Engine {
    /** The client with its settings, textures and renderers, and no world. */
    Minecraft boot();

    /**
     * Loads the world a test starts in, with the player standing in it: flat stone, or the terrain the
     * seed generates, where the player stands on the surface at x 0 and z 0.
     */
    void open(String name, long seed, boolean generated);

    /** Gives the player to the world, with the window in front and the mouse grabbed. */
    void play();

    /** Writes the world and the player, as the game does on its own while it runs. */
    void save();

    /** Leaves the world, which saves it, and loads it again; the player is in it, as after {@link #play}. */
    void reopen();

    /** What the game does before the ticks of a frame: the clock goes on 50 ms. */
    void beforeTick();

    /** One tick of the client, and what its loader does after it. */
    void tick();

    void key(int key, boolean pressed, char character);

    /** A mouse event at LWJGL window pixels, which count from the bottom left. */
    void mouse(int button, boolean pressed, int wheel, int x, int y);

    void close();
}
