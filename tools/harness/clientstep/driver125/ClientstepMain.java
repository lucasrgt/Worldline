package net.minecraft.src;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

/**
 * Minecraft 1.2.5 client lockstep driver: boots the headless 1.2.5 client, loads a singleplayer
 * Anvil world through the vanilla startWorld path, then for every tick advances the virtual clock,
 * queues the script's keyboard and mouse events (or applies direct setup ops), increments
 * Minecraft.ticksRan exactly as runGameLoop does, calls Minecraft.runTick() and finishes the
 * runGameLoop iteration in vanilla order (frameEnd), and writes {@code client-trace 1..3}.
 * Remapped to official names by ClientstepRemap for the official twin.
 */
public final class ClientstepMain {
  private static final Set<String> ALLOWED_THREADS = new HashSet<String>(Arrays.asList(
      "main", "Timer hack thread", "File IO Thread", "Reference Handler", "Finalizer",
      "Signal Dispatcher", "Common-Cleaner", "Notification Thread", "Attach Listener"));

  private final ClientstepScript script;
  private final net.minecraft.client.Minecraft mc;
  private final ClientstepBoundaries.Sound sound = new ClientstepBoundaries.Sound();
  private final ClientstepBoundaries.Recorder recorder = new ClientstepBoundaries.Recorder();
  private final ClientstepFrame frame;

  private ClientstepMain(ClientstepScript script) {
    this.script = script;
    this.mc = new ClientstepBoundaries.Client();
    this.frame = new ClientstepFrame(mc);
  }

  public static void main(String[] arguments) throws Exception {
    try {
      runMain(arguments);
    } catch (Throwable error) {
      error.printStackTrace();
      System.exit(1);
    }
  }

  private static void runMain(String[] arguments) throws Exception {
    ClientstepScript.require(arguments.length == 3, "usage: SCRIPT TRACE RUN_DIR");
    ClientstepScript.require(javaFeature() == 21, "the client lockstep is pinned to JDK 21");
    ClientstepScript.require(java.awt.GraphicsEnvironment.isHeadless(), "AWT must be headless");
    ClientstepScript.require(!Display.isCreated(), "a display exists before boot");
    byte[] bytes = Files.readAllBytes(Paths.get(arguments[0]));
    ClientstepScript script = ClientstepScript.parse(new String(bytes, StandardCharsets.UTF_8));
    ClientstepScript.require(script.seed != 0L, "a 1.2.5 world cannot have seed 0: GuiCreateWorld keeps"
        + " its random seed when the seed parses to 0");
    ClientstepScript.require(script.trace <= 3,
        "1.2.5 client lockstep supports trace 1..3 (mod-surface scoped)");
    // the zone the date in a screenshot name is written in; nothing else formats a date
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
    ClientstepReflect.math().setSeed(script.mathSeed);
    ClientstepRandom.configure(script);
    new ClientstepMain(script).run(
        bytes, Paths.get(arguments[1]), new File(arguments[2]).getAbsoluteFile());
  }

  private void run(byte[] bytes, java.nio.file.Path trace, File directory) throws Exception {
    ClientstepBoot.boot(mc, script, directory, sound, recorder);
    try (ClientstepObserver observer = new ClientstepObserver(
        mc, script, trace, sound, recorder, frame)) {
      observer.line("client-trace " + script.trace);
      observer.line("script " + ClientstepNbt.sha(bytes));
      observer.line("seeds world=" + script.seed + " rand=" + script.randSeed
          + " dist=" + script.distSeed + " math=" + script.mathSeed
          + " entity=" + script.entitySeed + " container=" + script.containerSeed
          + " display=" + script.displaySeed);
      observer.line("config game=1.2.5 world=" + script.world + " render=" + script.render
          + " difficulty=" + script.difficulty + " ticks=" + script.ticks
          + " digest-every=" + script.digestEvery + " entity-radius=" + script.radius
          + (script.trace > 1 ? " trace=" + script.trace : ""));
      ClientstepBoot.load(mc, script);
      EntityPlayerSP player = mc.thePlayer;
      ChunkCoordinates spawn = mc.theWorld.getSpawnPoint();
      int[] origin = new int[] {spawn.posX, spawn.posY, spawn.posZ};
      ClientstepInputs inputs = new ClientstepInputs(mc, origin, script);
      observer.line("origin " + origin[0] + " " + origin[1] + " " + origin[2]
          + " player=" + player.entityId);
      for (String[] op : script.inputs(0)) {
        observer.line(inputs.apply(op));
      }
      observer.observe("setup", 0);
      for (int tick = 1; tick <= script.ticks; tick++) {
        ClientstepClock.advance();
        AxisAlignedBB.clearBoundingBoxPool();
        Vec3D.initialize();
        List<String> applied = new ArrayList<String>();
        String rejoin = inputs.rejoinStep();
        if (rejoin != null) {
          applied.add(rejoin);
        }
        for (String[] op : script.inputs(tick)) {
          applied.add(inputs.apply(op));
        }
        // runGameLoop recomputes isGamePaused once per frame, after that frame's ticks.
        mc.isGamePaused = !mc.isMultiplayerWorld() && mc.currentScreen != null
            && mc.currentScreen.doesGuiPauseGame();
        setTicksRan(ticksRan() + 1);
        mc.runTick();
        observer.captureRay();
        frameEnd(script.render.equals("frames"));
        ClientstepScript.require(!Display.isCreated(), "a display was created at tick " + tick);
        observer.observe("t " + tick, tick);
        for (String line : applied) {
          observer.line(line);
        }
      }
      ClientstepBoot.drainIo();
      threads(observer);
      observer.finish();
    }
    System.out.println("CLIENTSTEP_HEADLESS=awt:" + java.awt.GraphicsEnvironment.isHeadless()
        + ",display:" + Display.isCreated() + ",lwjgl-natives:" + natives());
    System.out.println("CLIENTSTEP_CLIENT_SOURCE=" + ClientstepMain.class.getClassLoader()
        .getResource("net/minecraft/client/Minecraft.class"));
    System.exit(0);
  }

  /**
   * The rest of one Minecraft.runGameLoop iteration after its ticks, in vanilla order: the grass
   * overlay flag, the sound listener, one light-queue drain, Display.update (the input poll; with
   * F7 held it moves after the achievement toast), third person off inside an opaque block, the
   * frame, the achievement toast and the F2 screenshot key.
   */
  private void frameEnd(boolean frames) {
    RenderBlocks.fancyGrass = mc.gameSettings.fancyGraphics;
    mc.sndManager.setListener(mc.thePlayer, 0F);
    if (mc.theWorld != null) {
      mc.theWorld.updatingLighting();
    }
    boolean f7 = Keyboard.isKeyDown(65); // Keyboard.KEY_F7
    if (!f7) {
      Display.update();
    }
    if (mc.thePlayer != null && mc.thePlayer.isEntityInsideOpaqueBlock()) {
      mc.gameSettings.thirdPersonView = 0;
    }
    frame.run(frames);
    mc.guiAchievement.updateAchievementWindow();
    if (f7) {
      Display.update();
    }
    ClientstepReflect.call(mc, net.minecraft.client.Minecraft.class,
        "@m:net/minecraft/client/Minecraft:screenshotListener:()V");
  }

  private int ticksRan() {
    return ((Integer) ClientstepReflect.get(mc, net.minecraft.client.Minecraft.class,
        "@f:net/minecraft/client/Minecraft:ticksRan")).intValue();
  }

  private void setTicksRan(int value) {
    ClientstepReflect.set(mc, net.minecraft.client.Minecraft.class,
        "@f:net/minecraft/client/Minecraft:ticksRan", Integer.valueOf(value));
  }

  private static void threads(ClientstepObserver observer) throws Exception {
    Set<String> names = new TreeSet<String>();
    for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
      Thread t = entry.getKey();
      if (t.getThreadGroup() != null && !"system".equals(t.getThreadGroup().getName())) {
        names.add(t.getName());
      }
    }
    for (String name : names) {
      ClientstepScript.require(ALLOWED_THREADS.contains(name), "unexpected 1.2.5 thread: " + name);
    }
    StringBuilder joined = new StringBuilder();
    for (String name : names) {
      if (joined.length() > 0) {
        joined.append(',');
      }
      joined.append(name.replace(' ', '_'));
    }
    observer.line("threads " + joined.toString());
  }

  private static int javaFeature() {
    String spec = System.getProperty("java.specification.version", "");
    return Integer.parseInt(spec.startsWith("1.") ? spec.substring(2) : spec);
  }

  private static boolean natives() {
    try {
      Class.forName("org.lwjgl.Sys");
      return true;
    } catch (ClassNotFoundException absent) {
      return false;
    }
  }
}
