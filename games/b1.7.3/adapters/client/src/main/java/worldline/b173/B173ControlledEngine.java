package worldline.b173;

import net.minecraft.client.Minecraft;
import net.minecraft.src.Block;
import net.minecraft.src.EffectRenderer;
import net.minecraft.src.EntityPlayerSP;
import net.minecraft.src.EntityRenderer;
import net.minecraft.src.GameSettings;
import net.minecraft.src.GuiIngame;
import net.minecraft.src.MovementInputFromOptions;
import net.minecraft.src.PlayerController;
import net.minecraft.src.PlayerControllerSP;
import net.minecraft.src.RenderGlobal;
import net.minecraft.src.Session;
import net.minecraft.src.World;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/** The exact mapped client without a display, in a flat stone world that lives in memory. */
final class B173ControlledEngine implements B173Engine {
    private static final int X = 8;
    private static final int Z = 8;
    private static final int NEAR = 128;
    private final B173VirtualClock clock;
    private final B173VirtualFileSystem files;
    private final B173ThreadControl threads = new B173ThreadControl();
    private B173Boundaries.Client client;
    private B173MemoryWorld save;
    private String name;
    private long seed;

    B173ControlledEngine(B173VirtualClock clock, B173VirtualFileSystem files) {
        this.clock = clock; this.files = files;
    }

    @Override public Minecraft boot() {
        System.setProperty("java.awt.headless", "true");
        require(!Display.isCreated(), "LWJGL display was created before boot");
        B173ClockHooks.install(clock);
        Keyboard.worldlineReset();
        Mouse.worldlineReset();
        client = new B173Boundaries.Client();
        threads.capture();
        client.displayWidth = 854;
        client.displayHeight = 480;
        client.session = new Session("Worldline", "offline");
        client.gameSettings = new GameSettings();
        client.gameSettings.difficulty = 0;
        client.statFileWriter = B173Boundaries.allocateWithoutConstructor(B173Boundaries.Statistics.class);
        client.renderEngine = new B173Boundaries.Textures(client.gameSettings);
        client.ingameGUI = new GuiIngame(client);
        client.playerController = new PlayerController(client);
        client.entityRenderer = new EntityRenderer(client);
        client.renderGlobal = B173Boundaries.allocateWithoutConstructor(RenderGlobal.class);
        require(!Display.isCreated(), "controlled client created a display");
        return client;
    }

    @Override public void open(String name, long seed, B173Terrain terrain) {
        this.name = name; this.seed = seed;
        save = new B173MemoryWorld(seed, name, files, terrain);
        EntityPlayerSP player = enter();
        if (terrain == B173Terrain.GENERATED) {
            surface(client.theWorld, player);
            return;
        }
        player.setLocationAndAngles(8.5D, 66.0D, 8.5D, 0.0F, 0.0F);
        require(client.theWorld.getBlockId(X, 64, Z) != 0, "fixture ground missing");
    }

    /** Generates the chunks the game loads around the spawn, in its order, and puts the player on the ground. */
    static void surface(World world, EntityPlayerSP player) {
        for (int x = -NEAR; x <= NEAR; x += 16) for (int z = -NEAR; z <= NEAR; z += 16) {
            world.getBlockId(x, 64, z);
            while (world.updatingLighting()) continue;
        }
        double eyes = world.findTopSolidBlock(0, 0) + player.yOffset;
        player.setLocationAndAngles(0.5D, eyes, 0.5D, 0.0F, 0.0F);
    }

    private EntityPlayerSP enter() {
        World world = new World(save, name, seed);
        if (!save.generated()) for (int chunkX = -2; chunkX <= 2; chunkX++)
            for (int chunkZ = -2; chunkZ <= 2; chunkZ++) world.getChunkFromChunkCoords(chunkX, chunkZ);
        EntityPlayerSP player = new EntityPlayerSP(client, world, client.session, 0);
        player.movementInput = new MovementInputFromOptions(client.gameSettings);
        client.theWorld = world;
        client.thePlayer = player;
        client.renderViewEntity = player;
        client.effectRenderer = new EffectRenderer(world, client.renderEngine);
        return player;
    }

    @Override public void save() {
        require(client.theWorld.playerEntities.contains(client.thePlayer), "only a world with its player is saved");
        save.write(client.theWorld);
    }

    @Override public void reopen() {
        save();
        client.displayGuiScreen(null);
        EntityPlayerSP player = enter();
        client.theWorld.spawnPlayerWithLoadedChunks(player);
        require(client.theWorld.playerEntities.contains(player), "the saved player did not join the world");
    }

    @Override public void play() {
        require(!client.theWorld.loadedEntityList.contains(client.thePlayer), "player already joined the world");
        require(client.theWorld.entityJoinedWorld(client.thePlayer), "world rejected the player");
        client.playerController = new PlayerControllerSP(client);
        client.mouseHelper = B173Boundaries.allocateWithoutConstructor(B173Boundaries.Pointer.class);
        client.windowActive = true;
        client.setIngameFocus();
        // The world has been open for a while: the wait after a focus click is over.
        B173Reflect.setInt(Minecraft.class, "@f:net/minecraft/client/Minecraft:leftClickCounter", client, 0);
    }

    @Override public void beforeTick() { clock.advance(50L); }

    @Override public void tick() { ((Minecraft) client).runTick(); }

    @Override public void key(int key, boolean pressed, char character) {
        Keyboard.worldlinePush(key, pressed, character);
    }

    @Override public void mouse(int button, boolean pressed, int wheel, int x, int y) {
        Mouse.worldlinePush(button, pressed, wheel, x, y);
    }

    @Override public void close() {
        client.running = false;
        threads.stop();
        client.theWorld = null;
        client.thePlayer = null;
        client = null;
        B173ClockHooks.clear(clock);
    }

    boolean timerThreadAlive() { return threads.isAlive(); }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
