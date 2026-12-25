package net.minecraft.src;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Random;
import java.util.TimeZone;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import worldline.b173.B173Engine;
import worldline.b173.B173HostedRuntimeProvider;
import worldline.b173.B173Terrain;
import worldline.cli.WorldlineCli;

/**
 * Runs Java specs inside the official client. The harness of client-simulation builds and boots the
 * client, with the loader and the mods of the run; this class gives it to the test runner as the
 * engine of the b1.7.3 adapter. The client boots once, and every test starts in a world of its own.
 *
 * <p>It is compiled against the mapped client and remapped with the harness, so its reflection names
 * are the harness's markers.
 */
public final class ClientstepSpecs implements B173Engine {
  private static final String SHIFTED = "~!@#$%^&*()_+{}|:\"<>?";
  private static final int MARK = 1;
  private static final double START = 8.5D;
  private final File directory;
  private final ClientstepScript script;
  private final Minecraft mc;
  private int worlds;
  private ClientstepSpecWorld world;
  private String name;
  private long seed;

  private ClientstepSpecs(File directory, ClientstepScript script) {
    this.directory = directory;
    this.script = script;
    mc = new ClientstepBoundaries.Client();
  }

  public static void main(String[] ignored) throws Exception {
    File directory = new File(System.getProperty("clientstep.dir")).getAbsoluteFile();
    List<String> arguments = Files.readAllLines(Paths.get(System.getProperty("clientstep.script")),
        StandardCharsets.UTF_8);
    ClientstepScript.require(!Display.isCreated(), "a display exists before boot");
    PrintStream console = new PrintStream(new Report(System.out), true, "UTF-8");
    System.setOut(new PrintStream(new FileOutputStream(new File(directory, "game.log")), true, "UTF-8"));
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    ClientstepScript script = ClientstepScript.parse("client-script 1\nseed 0\nworld generated\nrender none\n"
        + "rand-seed 0\ndist-seed 0\nmath-seed 0\nentity-seed 0\ncontainer-seed 0\ndisplay-seed 0\n"
        + "difficulty 0\nticks 1\ndigest-every 1\nentity-radius 0\n");
    ClientstepLoaderHooks.beforeClient(directory);
    ClientstepRandom.configure(script);
    ClientstepSpecs host = new ClientstepSpecs(directory, script);
    host.start();
    B173HostedRuntimeProvider.host(host);
    int status = WorldlineCli.run(arguments.toArray(new String[0]), console, console);
    console.flush();
    System.exit(status);
  }

  /** Marks each line of the test runner, so the launcher can tell it from what the loader prints. */
  private static final class Report extends OutputStream {
    private final PrintStream out;
    private final ByteArrayOutputStream line = new ByteArrayOutputStream();

    Report(PrintStream out) {
      this.out = out;
      line.write(MARK);
    }

    @Override
    public synchronized void write(int value) {
      line.write(value);
      if (value != '\n')
        return;
      out.write(line.toByteArray(), 0, line.size());
      out.flush();
      line.reset();
      line.write(MARK);
    }
  }

  private void start() {
    paulscode.sound.HeadlessAudio.reset(false);
    ClientstepAwt.reset(false);
    ClientstepBoot.boot(mc, script, directory, new ClientstepBoundaries.Sound(),
        new ClientstepBoundaries.Recorder(), null);
  }

  @Override
  public Minecraft boot() {
    return mc;
  }

  /** The steps of Minecraft.startWorld, on the save folder of the loader and a world of the test. */
  @Override
  public void open(String name, long seed, B173Terrain terrain) {
    leave();
    mc.gameSettings.difficulty = 0;
    reseed(seed);
    this.name = name;
    this.seed = seed;
    worlds++;
    world = new ClientstepSpecWorld(folder(), seed, name, terrain);
    enter();
    if (terrain == B173Terrain.GENERATED)
      mc.thePlayer.setLocationAndAngles(0.5D, mc.theWorld.findTopSolidBlock(0, 0) + mc.thePlayer.yOffset, 0.5D,
          0.0F, 0.0F);
    else
      mc.thePlayer.setLocationAndAngles(START, 66.0D, START, 0.0F, 0.0F);
  }

  private ISaveHandler folder() {
    ISaveFormat saves = (ISaveFormat) ClientstepReflect.get(mc, Minecraft.class,
        "@f:net/minecraft/client/Minecraft:saveLoader");
    return saves.getSaveLoader("playtest-" + worlds, false);
  }

  private void enter() {
    mc.playerController = new PlayerControllerSP(mc);
    mc.changeWorld2(new World(world, name, seed), "Loading level");
    mc.displayGuiScreen(null);
    ClientstepScript.require(mc.inGameHasFocus, "the client did not take in-game focus");
  }

  /** Every world starts from the state of the first one, whatever the tests before it did. */
  private void reseed(long seed) {
    script.seed = script.randSeed = script.distSeed = script.mathSeed = seed;
    script.entitySeed = script.containerSeed = script.displaySeed = seed;
    ClientstepReflect.math().setSeed(seed);
    ClientstepReflect.set(null, ClientstepRandom.class, "worlds", 0);
    ClientstepReflect.set(null, ClientstepRandom.class, "distWorlds", 0);
    ClientstepReflect.set(null, ClientstepRandom.class, "displayCalls", 0L);
    ClientstepReflect.set(null, Entity.class, "@f:net/minecraft/src/Entity:nextEntityID", 0);
    ((Random) ClientstepReflect.get(null, Item.class, "@f:net/minecraft/src/Item:itemRand")).setSeed(seed);
    ClientstepReflect.set(mc, Minecraft.class, "@f:net/minecraft/client/Minecraft:ticksRan", 0);
  }

  /** The player is in the world already, as in the game; only the wait after a focus click ends. */
  @Override
  public void play() {
    ClientstepScript.require(mc.theWorld.loadedEntityList.contains(mc.thePlayer), "the player is not in the world");
    ClientstepReflect.set(mc, Minecraft.class, "@f:net/minecraft/client/Minecraft:leftClickCounter", 0);
  }

  @Override
  public void save() {
    mc.theWorld.saveWorld(true, null);
  }

  /** "Save and quit to title", then the world in the list again. */
  @Override
  public void reopen() {
    mc.changeWorld1(null);
    world.reopened(folder());
    enter();
    play();
  }

  /** The start of one frame of Minecraft.run, before its tick. */
  @Override
  public void beforeTick() {
    ClientstepClock.advance();
    AxisAlignedBB.clearBoundingBoxPool();
    Vec3D.initialize();
    mc.isGamePaused = mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame();
  }

  @Override
  public void tick() {
    mc.runTick();
    ClientstepLoaderHooks.afterTick(mc);
    frameEnd();
    ClientstepScript.require(!Display.isCreated(), "a display was created");
  }

  /** The rest of that frame, in the order of ClientstepMain; the world is not drawn. */
  private void frameEnd() {
    RenderBlocks.fancyGrass = mc.gameSettings.fancyGraphics;
    mc.sndManager.func_338_a(mc.thePlayer, 0F);
    if (mc.theWorld != null)
      mc.theWorld.updatingLighting();
    Display.update();
    if (mc.thePlayer != null && mc.thePlayer.isEntityInsideOpaqueBlock())
      mc.gameSettings.thirdPersonView = false;
    mc.skipRenderWorld = true;
    mc.entityRenderer.updateCameraAndRender(0F);
    mc.skipRenderWorld = false;
    mc.guiAchievement.updateAchievementWindow();
  }

  /** The key of a US layout, inside Shift when the character needs it and no Shift is held. */
  @Override
  public void key(int key, boolean pressed, char character) {
    boolean shift = pressed && (Character.isUpperCase(character) || character != 0 && SHIFTED.indexOf(character) >= 0)
        && !Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) && !Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
    if (shift)
      Keyboard.worldlinePush(Keyboard.KEY_LSHIFT, true);
    Keyboard.worldlinePush(key, pressed);
    if (shift)
      Keyboard.worldlinePush(Keyboard.KEY_LSHIFT, false);
  }

  @Override
  public void mouse(int button, boolean pressed, int wheel, int x, int y) {
    Mouse.worldlinePush(button, pressed, wheel, x, y);
  }

  @Override
  public void close() {
    leave();
  }

  private void leave() {
    Keyboard.worldlineReset();
    Mouse.worldlineReset();
    if (mc.theWorld != null) {
      world.end();
      mc.changeWorld1(null);
    }
  }
}
