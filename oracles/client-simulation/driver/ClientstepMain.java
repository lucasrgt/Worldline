package net.minecraft.src;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.lwjgl.opengl.Display;

/**
 * Client lockstep driver: boots the vanilla Beta 1.7.3 client object graph without a window,
 * loads a singleplayer world through the vanilla changeWorld path, then for every tick advances
 * the virtual clock, queues the script's keyboard and mouse events (or applies direct setup
 * ops), increments Minecraft.ticksRan exactly as the game loop does and calls
 * Minecraft.runTick(). The same bytecode, remapped, drives the official JAR. Boot and world
 * load live in ClientstepBoot, input ops in ClientstepInputs and the rendered frame in
 * ClientstepFrame.
 *
 * <p>Usage (through ClientstepLauncher): {@code ClientstepMain SCRIPT TRACE RUN_DIR}.
 */
public final class ClientstepMain {
  private static final Set<String> ALLOWED_THREADS = Collections.unmodifiableSet(new HashSet<>(
      Arrays.asList("main", "Timer hack thread", "Reference Handler", "Finalizer",
          "Signal Dispatcher", "Common-Cleaner", "Notification Thread", "Attach Listener")));
  /** Connect mode: the NetworkManager reader and writer threads (the writer is parked by the model). */
  private static final Set<String> NETWORK_THREADS = Collections.unmodifiableSet(new HashSet<>(
      Arrays.asList("Client read thread", "Client write thread")));
  private final ClientstepScript script;
  private final net.minecraft.client.Minecraft mc;
  private final ClientstepBoundaries.Sound sound = new ClientstepBoundaries.Sound();
  private final ClientstepBoundaries.Recorder recorder = new ClientstepBoundaries.Recorder();
  private final ClientstepFrame frame;
  private File directory;
  private boolean tailUsed;
  private ClientstepConnect connect;

  private ClientstepMain(ClientstepScript script) {
    this.script = script;
    mc = new ClientstepBoundaries.Client();
    frame = new ClientstepFrame(mc);
  }

  public static void main(String[] arguments) throws Exception {
    String scriptArg, traceArg, dirArg;
    if (arguments.length == 3 || arguments.length == 5) {
      scriptArg = arguments[0];
      traceArg = arguments[1];
      dirArg = arguments[2];
    } else { // a loader's own main (Knot, ModLoader) owns argv: the run comes in as properties
      scriptArg = System.getProperty("clientstep.script");
      traceArg = System.getProperty("clientstep.trace");
      dirArg = System.getProperty("clientstep.dir");
      ClientstepScript.require(scriptArg != null && traceArg != null && dirArg != null,
          "usage: SCRIPT TRACE RUN_DIR [PORT STEP_PORT]");
    }
    ClientstepScript.require(javaFeature() >= 8, "the client lockstep requires JDK 8+");
    ClientstepScript.require(java.awt.GraphicsEnvironment.isHeadless(), "AWT must be headless");
    ClientstepScript.require(!Display.isCreated(), "a display exists before boot");
    byte[] bytes = Files.readAllBytes(Paths.get(scriptArg));
    ClientstepScript script = ClientstepScript.parse(new String(bytes, StandardCharsets.UTF_8));
    // the zone the date in a screenshot name is written in; nothing else formats a date
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
    File runDir = new File(dirArg).getAbsoluteFile();
    ClientstepLoaderHooks.beforeClient(runDir);
    ClientstepReflect.math().setSeed(script.mathSeed);
    ClientstepRandom.configure(script);
    ClientstepScript.require(script.connect() == (arguments.length == 5), "world connect needs PORT STEP_PORT");
    ClientstepMain driver = new ClientstepMain(script);
    if (script.connect())
      driver.connect = new ClientstepConnect(driver.mc, script, Integer.parseInt(arguments[3]),
          Integer.parseInt(arguments[4]));
    driver.run(bytes, Paths.get(traceArg), runDir);
  }

  private void run(byte[] bytes, Path trace, File directory) throws Exception {
    this.directory = directory;
    paulscode.sound.HeadlessAudio.reset(script.soundBelow());
    ClientstepAwt.reset(script.awtSeam);
    if (script.occlusion)
      System.setProperty("worldline.occlusion", "true"); // read once, by the GL stand-in
    ClientstepStats stats = script.trace >= 5 ? new ClientstepStats(directory) : null;
    ClientstepModTrace modTrace = script.modded ? new ClientstepModTrace() : null;
    if (script.modded)
      ClientstepScript.require(ClientstepLoaderHooks.pinned().equals(
          ClientstepLoaderHooks.pinned(script)),
          "script loaders/mods do not match variant policy");
    ClientstepFeel.Effects effects = ClientstepBoot.boot(mc, script, directory, sound, recorder, stats);
    ClientstepFeel feel = script.trace >= 2 ? new ClientstepFeel(mc, sound, effects) : null;
    ClientstepPerception perception = script.trace >= 4 ? new ClientstepPerception() : null;
    sound.perception = recorder.perception = effects.perception = perception;
    try {
      try (ClientstepObserver observer = new ClientstepObserver(mc, script, trace, sound, recorder, feel,
          perception, stats, modTrace)) {
        observer.line("client-trace " + script.trace);
        observer.line("script " + ClientstepObserver.hex(ClientstepObserver.digest().digest(bytes)));
        observer.line("seeds world=" + script.seed + " rand=" + script.randSeed + " dist="
            + script.distSeed + " math=" + script.mathSeed + " entity=" + script.entitySeed
            + " container=" + script.containerSeed + " display=" + script.displaySeed
            + (script.modded ? " mod=" + script.modSeed : ""));
        observer.line("config world=" + script.world + " render=" + script.render + " difficulty="
            + script.difficulty + " ticks=" + script.ticks + " digest-every=" + script.digestEvery
            + " entity-radius=" + script.radius + (script.trace > 1 ? " trace=" + script.trace : "")
            + (script.soundSeam.equals("off") ? "" : " sound-seam=" + script.soundSeam)
            + (script.awtSeam ? " awt-seam=on" : "") + (script.occlusion ? " occlusion=on" : ""));
        if (script.modded) {
          List<String> pinned = ClientstepLoaderHooks.pinned(script);
          for (int i = 0; i < pinned.size(); i++)
            observer.line(pinned.get(i));
          observer.line("mod-config " + script.modConfig);
          modTrace.snapshot(observer);
        }
        int[] origin = new int[3];
        if (connect == null) {
          ClientstepBoot.load(mc, script);
          ChunkCoordinates spawn = mc.theWorld.getSpawnPoint();
          origin = new int[] {spawn.x, spawn.y, spawn.z};
        } else {
          connect.open(); // the server's world arrives by packets; coordinates are absolute
        }
        ClientstepInputs inputs = new ClientstepInputs(mc, origin, script, stats, modTrace);
        observer.connect = connect;
        observer.line("origin " + origin[0] + " " + origin[1] + " " + origin[2] + " player="
            + (mc.thePlayer == null ? "-" : Integer.toString(mc.thePlayer.entityId)));
        for (String[] op : script.inputs(0))
          observer.line(apply(inputs, op));
        observer.observe("setup", 0);
        for (int tick = 1; tick <= script.ticks; tick++) {
          if (perception != null)
            perception.tick(tick);
          if (stats != null)
            stats.tick(tick);
          ClientstepClock.advance();
          // Minecraft.run, start of every frame: the AABB and Vec3D pools are recycled
          AxisAlignedBB.clearBoundingBoxPool();
          Vec3D.initialize();
          List<String> applied = new ArrayList<>();
          String rejoin = inputs.rejoinStep();
          if (rejoin != null)
            applied.add(rejoin);
          for (String[] op : script.inputs(tick))
            applied.add(apply(inputs, op));
          // Minecraft.run recomputes isGamePaused once per frame, after that frame's ticks.
          mc.isGamePaused = !mc.isMultiplayerWorld() && mc.currentScreen != null
              && mc.currentScreen.doesGuiPauseGame();
          setTicksRan(ticksRan() + 1);
          if (connect != null)
            connect.before();
          if (ticksRan() == ClientstepPaidCheck.TICK)
            ClientstepPaidCheck.tick(mc, directory, connect);
          else
            mc.runTick();
          ClientstepLoaderHooks.afterTick(mc);
          observer.captureRay();
          frameEnd(script.render.equals("frames"));
          frame.rest();
          ClientstepScript.require(!Display.isCreated(), "a display was created at tick " + tick);
          observer.observe("t " + tick, tick);
          for (String line : applied)
            observer.line(line);
          if (connect != null)
            connect.after(tick);
        }
        if (connect != null)
          connect.close();
        if (script.soundBelow()) {
          mc.sndManager.closeMinecraft();
          for (String s : ClientstepSeamOps.collect(sound.above, sound.seamAbove, sound.seamBelow, script.awtSeam))
            observer.line(s);
        }
        if (tailUsed)
          observer.line(ClientstepTailOps.finish(mc));
        if (stats != null)
          stats.file.shutdown(mc, observer, script.ticks);
        ClientstepFaults.restoreAll();
        threads(observer);
        observer.finish();
      }
    } finally {
      ClientstepFaults.restoreAll();
    }
    paulscode.sound.HeadlessAudio.reset(false);
    ClientstepAwt.reset(false);
    System.out.println("CLIENTSTEP_HEADLESS=awt:" + java.awt.GraphicsEnvironment.isHeadless()
        + ",display:" + Display.isCreated() + ",lwjgl-natives:" + natives());
    System.out.println("CLIENTSTEP_CLIENT_SOURCE=" + ClientstepMain.class.getClassLoader()
        .getResource("net/minecraft/client/Minecraft.class"));
    System.exit(0); // shutdown hooks run (coverage agent); the timer-hack sleeper is a daemon
  }

  /**
   * The rest of one Minecraft.run iteration after its tick, in vanilla order: the grass overlay
   * flag, the sound listener, one light-queue drain, Display.update (the input poll), third
   * person off inside an opaque block, the frame, the achievement toast and the F2 screenshot
   * key. With {@code render none} the frame is updateCameraAndRender with skipRenderWorld set,
   * which runs only its mouse look.
   */
  private void frameEnd(boolean frames) {
    if (ClientstepPartOdd.called())
      return;
    RenderBlocks.fancyGrass = mc.gameSettings.fancyGraphics;
    mc.sndManager.func_338_a(mc.thePlayer, 0F);
    if (mc.theWorld != null)
      mc.theWorld.updatingLighting();
    Display.update();
    if (mc.thePlayer != null && mc.thePlayer.isEntityInsideOpaqueBlock())
      mc.gameSettings.thirdPersonView = false;
    if (frames) {
      frame.run();
    } else {
      mc.skipRenderWorld = true;
      mc.entityRenderer.updateCameraAndRender(0F);
      mc.skipRenderWorld = false;
    }
    mc.guiAchievement.updateAchievementWindow();
    ClientstepReflect.call(mc, net.minecraft.client.Minecraft.class,
        "@m:net/minecraft/client/Minecraft:screenshotListener:()V");
  }

  /** A connect-mode op (server, peer, type), fault/tail/stored/seam op, else an input op. */
  private String apply(ClientstepInputs inputs, String[] op) {
    if ("fault".equals(op[0])) {
      return ClientstepFaults.apply(mc, directory, connect, op);
    }
    if ("frame".equals(op[0])) {
      ClientstepScript.require(script.render.equals("frames") && op.length == 2, "frame PARTIAL needs render frames");
      frame.later(Float.parseFloat(op[1]));
      return "i frame " + op[1];
    }
    if ("tail".equals(op[0])) {
      tailUsed = true;
      return ClientstepTailOps.apply(mc, directory, op);
    }
    if ("stored".equals(op[0]))
      return ClientstepStored.apply(mc, inputs.origin, op);
    String line = connect == null ? null : connect.apply(op);
    if (line == null && op.length > 0 && ClientstepSeamOps.handles(op[0]))
      line = ClientstepSeamOps.apply(mc, script, op, "i " + String.join(" ", op));
    return line != null ? line : inputs.apply(op);
  }

  private int ticksRan() {
    return (Integer) ClientstepReflect.get(mc, net.minecraft.client.Minecraft.class,
        "@f:net/minecraft/client/Minecraft:ticksRan");
  }

  private void setTicksRan(int value) {
    ClientstepReflect.set(mc, net.minecraft.client.Minecraft.class, "@f:net/minecraft/client/Minecraft:ticksRan",
        value);
  }

  /** Fails closed when the game started any thread beyond the vanilla timer-hack sleeper. */
  private void threads(ClientstepObserver observer) throws Exception {
    Set<String> names = new TreeSet<>();
    for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet())
      if (entry.getKey().getThreadGroup() != null && !entry.getKey().getThreadGroup().getName().equals("system"))
        names.add(entry.getKey().getName());
    for (String name : names)
      ClientstepScript.require(ALLOWED_THREADS.contains(name) || connect != null && NETWORK_THREADS.contains(name),
          "unexpected thread: " + name);
    observer.line("threads " + String.join(",", names).replace(' ', '_'));
  }

  private static int javaFeature() {
    String spec = System.getProperty("java.specification.version", "0");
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
