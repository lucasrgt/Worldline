package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.lwjgl.opengl.Display;

/**
 * The frame of the vanilla Minecraft.run loop in the real-window driver. ClientstepRewriter (with
 * {@code clientstep.window}) sends two call sites of Minecraft.run here: the first
 * {@code Display.update()} (the input poll) and {@code Thread.yield()} (after the achievement
 * toast). Frame F runs the vanilla Timer, {@code runTick} for tick F and the vanilla frame.
 * <ul>
 * <li>poll(F): F = 0 (the title screen's frame, 0 ticks) loads the world, applies the tick 0 ops,
 * writes the setup observation and leaves the rest of frame 0 undrawn, as the headless driver
 * draws no frame before tick 1; F &gt;= 1 captures the ray of tick F. Then the turns of tick F
 * and the key, button and GUI ops of tick F + 1 go out through XTest, and the real
 * Display.update polls them, so runTick F + 1 reads them and frame F's mouse look applies the
 * turn, as in the headless order.
 * <li>yield(F): writes the observation of tick F and its op lines in script order, applies the
 * setup ops of tick F + 1, drains the sound command thread, paces to 50 ms of wall time per frame
 * (unless {@code -Dclientstep.window.pace=0}; pacing only lines the mixed audio up with game time)
 * and advances the virtual clock by 50 ms, so the vanilla Timer gives frame F + 1 one tick.
 * </ul>
 */
public final class ClientstepWindowHooks {
  private static final Set<String> INPUT = Collections.unmodifiableSet(new HashSet<>(
      Arrays.asList("key", "mouse", "wheel", "slot", "outside", "button", "respawn")));
  private static final boolean PACE = !"0".equals(System.getProperty("clientstep.window.pace"));
  private static ClientstepWindowHooks active;
  final ClientstepBoundaries.Sound sound = new ClientstepBoundaries.Sound();
  private final ClientstepBoundaries.Recorder recorder = new ClientstepBoundaries.Recorder();
  private final ClientstepScript script;
  private final byte[] bytes;
  private final Path trace;
  private final Map<Integer, String[]> echoes = new HashMap<>();
  private final ClientstepWindowAudio audio;
  private net.minecraft.client.Minecraft mc;
  private ClientstepObserver observer;
  private ClientstepInputs inputs;
  private ClientstepWindowInput input;
  private ClientstepPerception perception;
  private String debug = "";
  private final boolean scene;
  private final ClientstepClickLatency latency;
  private boolean windowTail;
  private int frame;
  private long wallStart;

  ClientstepWindowHooks(ClientstepScript script, byte[] bytes, Path trace, String mode) {
    latency = mode.equals("click") || mode.equals("control")
        ? new ClientstepClickLatency(trace, mode.equals("click")) : null;
    this.scene = !mode.isEmpty();
    this.script = script;
    this.bytes = bytes;
    this.trace = trace;
    audio = new ClientstepWindowAudio(sound);
    sound.window = audio;
  }

  void bind(net.minecraft.client.Minecraft value) {
    mc = value;
    active = this;
  }

  /** The Minecraft.run hook for the first Display.update of each frame. */
  public static void poll() {
    try {
      active.beforePoll();
      Display.update();
      if (active.latency != null) active.latency.swapped(active.frame);
      active.input.verify();
    } catch (Throwable error) {
      fail(error);
    }
  }

  /** The Minecraft.run hook for Thread.yield, after the achievement toast of each frame. */
  public static void frameYield() {
    try {
      active.frameEnd();
    } catch (Throwable error) {
      fail(error);
    }
    Thread.yield();
  }

  static void fail(Throwable error) {
    System.out.println("CLIENTSTEP_WINDOW_FAILED " + error);
    error.printStackTrace(System.out);
    System.out.flush();
    Runtime.getRuntime().halt(1);
  }

  /**
   * After the vanilla startGame: the resource thread has installed the local sound files, the
   * observation boundaries replace the startGame objects they record from (RenderGlobal and
   * EffectRenderer are vanilla subclasses), the flat save format and the script difficulty apply.
   */
  void started() throws IOException, InterruptedException {
    Class<?> type = net.minecraft.client.Minecraft.class;
    Thread resources = (Thread) ClientstepReflect.get(mc, type,
        "@f:net/minecraft/client/Minecraft:downloadResourcesThread");
    resources.join(120000L);
    ClientstepScript.require(!resources.isAlive(), "the resource thread did not finish");
    if (scene) {
      if (latency != null) {
        audio.bind(mc, null);
        mc.gameSettings.musicVolume = 0.0F;
      }
      return;
    }
    if (script.world.equals("flat"))
      ClientstepReflect.set(mc, type, "@f:net/minecraft/client/Minecraft:saveLoader",
          new ClientstepFlatWorld.Saves(new File((File) ClientstepReflect.get(mc, type,
              "@f:net/minecraft/client/Minecraft:mcDataDir"), "saves")));
    mc.gameSettings.difficulty = script.difficulty;
    if (script.trace >= 2)
      sound.enableFeel(mc.gameSettings);
    mc.statFileWriter = ClientstepBoundaries.Stats.create(null, mc.session);
    ClientstepBoundaries.View view = ClientstepBoundaries.View.create(mc, mc.renderEngine, recorder, true);
    mc.renderGlobal = view;
    ClientstepFeel.Effects effects = new ClientstepFeel.Effects(mc.theWorld, mc.renderEngine, script.trace >= 2);
    view.bind(effects);
    mc.effectRenderer = effects;
    ClientstepFeel feel = script.trace >= 2 ? new ClientstepFeel(mc, sound, effects) : null;
    perception = script.trace >= 4 ? new ClientstepPerception() : null;
    sound.perception = recorder.perception = effects.perception = perception;
    observer = new ClientstepObserver(mc, script, trace, sound, recorder, feel, perception, null, null);
    audio.bind(mc, observer);
    observer.line("client-trace " + script.trace);
    observer.line("script " + ClientstepObserver.hex(ClientstepObserver.digest().digest(bytes)));
    observer.line("seeds world=" + script.seed + " rand=" + script.randSeed + " dist=" + script.distSeed + " math="
        + script.mathSeed + " entity=" + script.entitySeed + " container=" + script.containerSeed + " display="
        + script.displaySeed);
    observer.line("config world=" + script.world + " render=" + script.render + " difficulty=" + script.difficulty
        + " ticks=" + script.ticks + " digest-every=" + script.digestEvery + " entity-radius=" + script.radius
        + (script.trace > 1 ? " trace=" + script.trace : ""));
    observer.line("wh gl=" + org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER).replace(' ', '_')
        + " display=" + mc.displayWidth + "x" + mc.displayHeight + " " + audio.header());
  }

  private void beforePoll() throws IOException {
    if (scene) {
      if (frame == 0)
        input = ClientstepWindowScene.start(mc);
      if (latency != null) {
        latency.poll(mc, input, sound, frame);
      } else if (frame == ClientstepWindowScene.CAPTURE)
        ClientstepWindowScene.capture(mc, trace);
      return;
    }
    if (frame == 0)
      start();
    else
      observer.captureRay();
    input.beforePoll();
    if (frame >= 1)
      apply(frame, "turn");
    if (frame + 1 <= script.ticks)
      apply(frame + 1, "input");
  }

  /** Frame 0 (0 ticks on the title screen): world load, the tick 0 ops and the setup line. */
  private void start() throws IOException {
    ClientstepScript.require(mc.currentScreen instanceof GuiMainMenu, "frame 0 is not on the title screen");
    ClientstepScript.require((Integer) ClientstepReflect.get(mc, net.minecraft.client.Minecraft.class,
        "@f:net/minecraft/client/Minecraft:ticksRan") == 0, "the title screen frame ran a tick");
    // the Math.random state after the vanilla startGame and the title frame (the nine texture
    // animations' first onTick): the headless boot leaves the same state
    observer.line("wb math=" + Long.toHexString(ClientstepReflect.state(ClientstepReflect.math())));
    input = new ClientstepWindowInput(mc);
    input.focus();
    ClientstepBoot.load(mc, script);
    ChunkCoordinates spawn = mc.theWorld.getSpawnPoint();
    int[] origin = new int[] {spawn.x, spawn.y, spawn.z};
    inputs = new ClientstepInputs(mc, origin, script, null, null);
    inputs.sink(input);
    observer.line("origin " + origin[0] + " " + origin[1] + " " + origin[2] + " player=" + mc.thePlayer.entityId);
    for (String[] op : script.inputs(0))
      observer.line(inputs.apply(op));
    observer.observe("setup", 0);
    mc.skipRenderWorld = true;
    wallStart = System.nanoTime();
  }

  private void frameEnd() throws IOException {
    if (scene) {
      if (latency != null) latency.pace();
      ClientstepClock.advance();
      frame++;
      return;
    }
    if (frame == 0) {
      mc.skipRenderWorld = false;
    } else {
      observer.observe("t " + frame, frame);
      String[] lines = echoes.remove(frame);
      if (lines != null)
        for (String line : lines)
          if (line != null)
            observer.line(line);
      audio.flush(frame);
      if (!mc.debug.equals(debug))
        observer.line("wd " + frame + " " + (debug = mc.debug).replace(' ', '_'));
    }
    if (frame == script.ticks)
      finish();
    if (perception != null)
      perception.tick(frame + 1);
    apply(frame + 1, "setup");
    audio.drain();
    long due = PACE ? wallStart + frame * 50000000L : 0L;
    while (System.nanoTime() < due)
      java.util.concurrent.locks.LockSupport.parkNanos(due - System.nanoTime());
    ClientstepClock.advance();
    frame++;
  }

  /** Applies the ops of one tick that belong to this hook, keeping their lines in script order. */
  private void apply(int tick, String kind) {
    List<String[]> ops = script.inputs(tick);
    for (int index = 0; index < ops.size(); index++) {
      String[] op = ops.get(index);
      String own = op[0].equals("turn") ? "turn" : INPUT.contains(op[0]) ? "input" : "setup";
      if (own.equals(kind)) {
        String echo = "window-tail".equals(op[0])
            ? applyWindowTail(op) : inputs.apply(op);
        echoes.computeIfAbsent(tick, key -> new String[ops.size()])[index] = echo;
      }
    }
  }

  private String applyWindowTail(String[] op) {
    windowTail = true;
    return ClientstepWindowTailOps.apply(mc, op);
  }

  private void finish() throws IOException {
    Set<String> names = new TreeSet<>();
    for (Thread thread : Thread.getAllStackTraces().keySet())
      if (thread.getThreadGroup() != null && !thread.getThreadGroup().getName().equals("system"))
        names.add(thread.getName().replace(' ', '_'));
    observer.line("threads " + String.join(",", names));
    observer.finish();
    mc.sndManager.closeMinecraft(); // SoundSystem.cleanup closes the OpenAL device: the WAV header is written
    System.out.println("CLIENTSTEP_WINDOW=display:" + System.getenv("DISPLAY") + ",created:" + Display.isCreated());
    System.out.println("CLIENTSTEP_CLIENT_SOURCE=" + ClientstepWindowHooks.class.getClassLoader()
        .getResource("net/minecraft/client/Minecraft.class"));
    System.out.flush();
    if (windowTail) {
      try {
        ClientstepWindowTailOps.finishAppletRun(mc);
      } catch (Exception error) {
        throw new IOException("window-tail failed", error);
      }
    }
    dumpJacoco();
    Runtime.getRuntime().halt(0);
  }

  private static void dumpJacoco() throws IOException {
    try {
      Class<?> rt = Class.forName("org.jacoco.agent.rt.RT", true, ClassLoader.getSystemClassLoader());
      Object agent = rt.getMethod("getAgent").invoke(null);
      agent.getClass().getMethod("dump", boolean.class).invoke(agent, Boolean.FALSE);
    } catch (ClassNotFoundException ignored) {
    } catch (ReflectiveOperationException error) {
      throw new IOException("JaCoCo dump failed", error);
    }
  }
}
