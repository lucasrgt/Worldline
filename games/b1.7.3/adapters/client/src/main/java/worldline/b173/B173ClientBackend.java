package worldline.b173;

import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.src.Entity;
import org.lwjgl.opengl.Display;
import worldline.api.GamePlayer;
import worldline.api.GameUi;
import worldline.api.GameWorld;
import worldline.api.WorldSource;
import worldline.kernel.GameBackend;

/** Drives the Minecraft.runTick root of one {@link B173Engine} without creating a display. */
final class B173ClientBackend implements GameBackend, B173ModContext {
    private static final String TICKS_RAN = "@f:net/minecraft/client/Minecraft:ticksRan";
    private final long seed;
    private final B173Engine engine;
    private final B173Scheduler scheduler;
    private Minecraft client;
    private B173World worldApi;
    private B173Player playerApi;
    private B173Gui gui;
    private long rngSeed;
    private final B173ModHooks hooks = new B173ModHooks(this);
    private final B173Effects effects;
    private boolean generated;

    B173ClientBackend(long seed, B173Engine engine, B173Scheduler scheduler) {
        this.seed = seed; this.engine = engine; this.scheduler = scheduler; rngSeed = seed;
        effects = new B173Effects(() -> client == null ? 0 : ticksRan(), seed);
    }

    @Override
    public void bootHeadless() { client = engine.boot(); }

    @Override
    public void loadWorld(WorldSource source) {
        engine.open(source.path().getFileName().toString(), seed, generated);
        playerApi = new B173Player(this, client.thePlayer);
        worldApi = new B173World(this, playerApi);
        gui = new B173Gui(this);
        reseed(seed);
    }

    @Override
    public void tick() {
        scheduler.advance();
        engine.beforeTick();
        setTicksRan(ticksRan() + 1);
        hooks.beforeTick(ticksRan());
        hooks.onTick(this);
        engine.tick();
    }

    @Override
    public void close() {
        if (client == null) return;
        try { hooks.dispose(); } finally {
            worldApi = null; playerApi = null; gui = null; client = null;
            engine.close();
        }
    }

    B173Observation observe() {
        return B173Observation.capture(client(), rngSeed);
    }

    void assertHeadless() { require(!Display.isCreated(), "controlled client created a display"); }

    String minecraftClassSource() {
        return Minecraft.class.getProtectionDomain().getCodeSource().getLocation().toString();
    }

    /** The world to load is the one the seed generates, not the flat one. */
    void generate() { generated = true; }

    B173Effects effects() { return effects; }

    void play() { client(); engine.play(); listen(); }

    private void listen() { effects.listen(client.theWorld, !(engine instanceof B173ControlledEngine)); }

    void save() { client(); engine.save(); }

    /** The handles of the world stay; the player is a new one, as in the game. */
    void reopen() {
        client(); engine.reopen();
        playerApi = new B173Player(this, client.thePlayer);
        worldApi.player(playerApi);
        listen();
        gui = new B173Gui(this);
        reseed(rngSeed);
    }

    void key(int key, boolean pressed, char character) { engine.key(key, pressed, character); }

    void mouse(int button, boolean pressed, int wheel, int x, int y) {
        engine.mouse(button, pressed, wheel, x, y);
    }

    void reseed(long value) {
        if (client == null || client.theWorld == null) return;
        client.theWorld.rand.setSeed(value);
        Random playerRandom = (Random) B173Reflect.get(Entity.class, "@f:net/minecraft/src/Entity:rand",
                client.thePlayer);
        playerRandom.setSeed(value ^ 0x5deece66dL);
        rngSeed = value;
    }

    boolean timerThreadAlive() {
        return engine instanceof B173ControlledEngine && ((B173ControlledEngine) engine).timerThreadAlive();
    }

    Minecraft client() { require(client != null, "client is not booted"); return client; }

    void install(B173Mod value) {
        require(worldApi != null, "mod install requires a loaded world");
        hooks.install(value);
    }

    public int clientTick() { return ticksRan(); }

    public int blockAt(int x, int y, int z) { return client().theWorld.getBlockId(x, y, z); }

    public boolean setBlock(int x, int y, int z, int blockId) {
        return client().theWorld.setBlockWithNotify(x, y, z, blockId);
    }

    public void at(int tick, Runnable action) { hooks.at(tick, action); }

    @Override public void nameBlock(String key, int blockId) { worldApi.keys().block(key, blockId); }
    @Override public void nameItem(String key, int itemId) { worldApi.keys().item(key, itemId); }

    /** Wall-clock nanoseconds spent in mod callbacks during the last tick. */
    long lastModNanos() { return hooks.lastModNanos(); }

    @Override public GameWorld world() { return worldApi; }
    @Override public GamePlayer player() { return playerApi; }
    @Override public GameUi ui() { require(gui != null, "client is not booted"); return gui; }

    private int ticksRan() { return B173Reflect.getInt(Minecraft.class, TICKS_RAN, client()); }
    private void setTicksRan(int value) { B173Reflect.setInt(Minecraft.class, TICKS_RAN, client(), value); }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

}
