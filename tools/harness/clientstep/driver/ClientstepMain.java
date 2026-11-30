package net.minecraft.src;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Client lockstep driver: boots the vanilla Beta 1.7.3 client object graph without a window,
 * loads a singleplayer world through the vanilla changeWorld path, then for every tick advances
 * the virtual clock, queues the script's keyboard and mouse events (or applies direct setup
 * ops), increments Minecraft.ticksRan exactly as the game loop does and calls
 * Minecraft.runTick(). The same bytecode, remapped, drives the official JAR.
 *
 * <p>Usage (through ClientstepLauncher): {@code ClientstepMain SCRIPT TRACE RUN_DIR}.
 */
public final class ClientstepMain {
  private static final Set<String> ALLOWED_THREADS = Set.of("main", "Timer hack thread",
      "Reference Handler", "Finalizer", "Signal Dispatcher", "Common-Cleaner", "Notification Thread",
      "Attach Listener");
  private final ClientstepScript script;
  private final net.minecraft.client.Minecraft mc;
  private final ClientstepBoundaries.Sound sound = new ClientstepBoundaries.Sound();
  private final ClientstepBoundaries.Recorder recorder = new ClientstepBoundaries.Recorder();
  private int[] origin;
  private int pointerX, pointerY;
  private long lastFrame; // EntityRenderer.field_28133_I: end of the previous frame (0 at start)

  private ClientstepMain(ClientstepScript script) {
    this.script = script;
    mc = new ClientstepBoundaries.Client();
  }

  public static void main(String[] arguments) throws Exception {
    ClientstepScript.require(arguments.length == 3, "usage: SCRIPT TRACE RUN_DIR");
    ClientstepScript.require(Runtime.version().feature() == 21, "the client lockstep is pinned to JDK 21");
    ClientstepScript.require(java.awt.GraphicsEnvironment.isHeadless(), "AWT must be headless");
    ClientstepScript.require(!Display.isCreated(), "a display exists before boot");
    byte[] bytes = Files.readAllBytes(Path.of(arguments[0]));
    ClientstepScript script = ClientstepScript.parse(new String(bytes, StandardCharsets.UTF_8));
    ClientstepReflect.math().setSeed(script.mathSeed);
    ClientstepRandom.configure(script);
    new ClientstepMain(script).run(bytes, Path.of(arguments[1]), new File(arguments[2]).getAbsoluteFile());
  }

  private void run(byte[] bytes, Path trace, File directory) throws Exception {
    boot(directory);
    try (ClientstepObserver observer = new ClientstepObserver(mc, script, trace, sound, recorder)) {
      observer.line("client-trace 1");
      observer.line("script " + ClientstepObserver.hex(java.security.MessageDigest
          .getInstance("SHA-256").digest(bytes)));
      observer.line("seeds world=" + script.seed + " rand=" + script.randSeed + " dist="
          + script.distSeed + " math=" + script.mathSeed + " entity=" + script.entitySeed
          + " container=" + script.containerSeed + " display=" + script.displaySeed);
      observer.line("config world=" + script.world + " render=" + script.render + " difficulty=" + script.difficulty + " ticks="
          + script.ticks + " digest-every=" + script.digestEvery + " entity-radius=" + script.radius);
      load();
      EntityPlayerSP player = mc.thePlayer;
      ChunkCoordinates spawn = mc.theWorld.getSpawnPoint();
      origin = new int[] {spawn.x, spawn.y, spawn.z};
      observer.line("origin " + origin[0] + " " + origin[1] + " " + origin[2] + " player="
          + player.entityId);
      for (String[] op : script.inputs(0))
        observer.line(apply(op));
      observer.observe("setup", 0);
      for (int tick = 1; tick <= script.ticks; tick++) {
        ClientstepClock.advance();
        // Minecraft.run, start of every frame: the AABB and Vec3D pools are recycled
        AxisAlignedBB.clearBoundingBoxPool();
        Vec3D.initialize();
        List<String> applied = new ArrayList<>();
        for (String[] op : script.inputs(tick))
          applied.add(apply(op));
        // Minecraft.run recomputes isGamePaused once per frame, after that frame's ticks.
        mc.isGamePaused = !mc.isMultiplayerWorld() && mc.currentScreen != null
            && mc.currentScreen.doesGuiPauseGame();
        setTicksRan(ticksRan() + 1);
        mc.runTick();
        observer.captureRay();
        if (script.render.equals("frames"))
          frame();
        ClientstepScript.require(!Display.isCreated(), "a display was created at tick " + tick);
        observer.observe("t " + tick, tick);
        for (String line : applied)
          observer.line(line);
      }
      threads(observer);
      observer.finish();
    }
    System.out.println("CLIENTSTEP_HEADLESS=awt:" + java.awt.GraphicsEnvironment.isHeadless()
        + ",display:" + Display.isCreated() + ",lwjgl-natives:" + natives());
    System.out.println("CLIENTSTEP_CLIENT_SOURCE=" + ClientstepMain.class.getClassLoader()
        .getResource("net/minecraft/client/Minecraft.class"));
    System.exit(0); // shutdown hooks run (coverage agent); the timer-hack sleeper is a daemon
  }

  /**
   * The chunk-relevant part of one rendered frame, in EntityRenderer.renderWorld order, run once
   * after every tick: getMouseOver, setupCameraTransform (camera matrices in the GL stand-in),
   * the frustum, clipRenderersByFrustrum, the updateRenderers loop against the frame deadline
   * EntityRenderer.updateCameraAndRender passes (previous frame + 1/120 s at the default
   * framerate limit; with a 50 ms virtual frame it is always past, so one call), then
   * sortAndRender for both passes (renderer repositioning, distance sort, display lists).
   * Partial ticks are 0: with exactly 50 ms per frame the vanilla Timer's remainder stays 0.
   * Entity, particle, sky, cloud, weather and GUI drawing are not run; none of them loads chunks.
   */
  private void frame() {
    float partial = 0F;
    if (mc.renderViewEntity == null)
      mc.renderViewEntity = mc.thePlayer;
    mc.entityRenderer.getMouseOver(partial);
    EntityLiving view = mc.renderViewEntity;
    double x = view.lastTickPosX + (view.posX - view.lastTickPosX) * (double) partial;
    double y = view.lastTickPosY + (view.posY - view.lastTickPosY) * (double) partial;
    double z = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * (double) partial;
    invoke(EntityRenderer.class, mc.entityRenderer, "@m:net/minecraft/src/EntityRenderer:setupCameraTransform:(FI)V", partial, 0);
    ClippingHelperImpl.getInstance();
    Frustrum frustum = new Frustrum();
    frustum.setPosition(x, y, z);
    mc.renderGlobal.clipRenderersByFrustrum(frustum, partial);
    long deadline = lastFrame + 1000000000L / 120L;
    while (!mc.renderGlobal.updateRenderers(view, false)) {
      long remaining = deadline - ClientstepClock.nanos();
      if (remaining < 0L || remaining > 1000000000L)
        break;
    }
    mc.renderGlobal.sortAndRender(view, 0, (double) partial);
    mc.renderGlobal.sortAndRender(view, 1, (double) partial);
    lastFrame = ClientstepClock.nanos();
  }

  /** Calls a private (float, int) void method named by an @m marker. */
  private static void invoke(Class<?> owner, Object target, String marker, Object... arguments) {
    String name = marker.substring(marker.indexOf(':', 3) + 1, marker.lastIndexOf(':'));
    try {
      for (java.lang.reflect.Method method : owner.getDeclaredMethods())
        if (method.getName().equals(name) && java.util.Arrays.equals(method.getParameterTypes(),
            new Class<?>[] {float.class, int.class}) && method.getReturnType() == void.class) {
          method.setAccessible(true);
          method.invoke(target, arguments);
          return;
        }
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot call " + marker, error);
    }
    throw new IllegalStateException("method not found: " + marker);
  }

  /** Minecraft.startGame without the window, GL setup, audio, resource download and menus. */
  private void boot(File directory) {
    mc.session = new Session("Worldline", "-");
    ClientstepReflect.set(mc, net.minecraft.client.Minecraft.class, "@f:net/minecraft/client/Minecraft:mcDataDir", directory);
    ClientstepReflect.set(mc, net.minecraft.client.Minecraft.class, "@f:net/minecraft/client/Minecraft:saveLoader",
        new SaveConverterMcRegion(new File(directory, "saves")));
    mc.gameSettings = new GameSettings(mc, directory);
    mc.gameSettings.difficulty = script.difficulty;
    mc.texturePackList = new TexturePackList(mc, directory);
    mc.renderEngine = new ClientstepBoundaries.Textures(mc.texturePackList, mc.gameSettings);
    mc.fontRenderer = new FontRenderer(mc.gameSettings, "/font/default.png", mc.renderEngine);
    mc.entityRenderer = new EntityRenderer(mc);
    mc.statFileWriter = ClientstepBoundaries.Stats.create();
    AchievementList.openInventory.setStatStringFormatter(new StatStringFormatKeyInv(mc));
    mc.mouseHelper = new MouseHelper(new java.awt.Component() {
      private static final long serialVersionUID = 1L;
    });
    mc.sndManager = sound;
    mc.loadingScreen = new ClientstepBoundaries.Loading(mc);
    Class<?> type = net.minecraft.client.Minecraft.class;
    mc.renderEngine.registerTextureFX((TextureFX) ClientstepReflect.get(mc, type, "@f:net/minecraft/client/Minecraft:textureLavaFX"));
    mc.renderEngine.registerTextureFX((TextureFX) ClientstepReflect.get(mc, type, "@f:net/minecraft/client/Minecraft:textureWaterFX"));
    mc.renderEngine.registerTextureFX(new TexturePortalFX());
    mc.renderEngine.registerTextureFX(new TextureCompassFX(mc));
    mc.renderEngine.registerTextureFX(new TextureWatchFX(mc));
    mc.renderEngine.registerTextureFX(new TextureWaterFlowFX());
    mc.renderEngine.registerTextureFX(new TextureLavaFlowFX());
    mc.renderEngine.registerTextureFX(new TextureFlamesFX(0));
    mc.renderEngine.registerTextureFX(new TextureFlamesFX(1));
    boolean frames = script.render.equals("frames");
    if (frames) // Minecraft.startGame builds it right after the GL state; RenderGlobal reads it
      ClientstepReflect.set(mc, type, "@f:net/minecraft/client/Minecraft:glCapabilities", new OpenGlCapsChecker());
    mc.renderGlobal = ClientstepBoundaries.View.create(mc, mc.renderEngine, recorder, frames);
    mc.effectRenderer = new EffectRenderer(mc.theWorld, mc.renderEngine);
    mc.ingameGUI = new GuiIngame(mc);
    ClientstepScript.require(!Display.isCreated(), "headless boot created a display");
  }

  /** GuiSelectWorld.selectWorld: a PlayerControllerSP, Minecraft.startWorld, then in-game focus. */
  private void load() {
    mc.playerController = new PlayerControllerSP(mc);
    if (script.world.equals("generated")) {
      mc.startWorld("world", "world", script.seed);
    } else {
      mc.changeWorld1(null);
      ISaveHandler save = new ClientstepBoundaries.FlatSave(mc.getSaveLoader().getSaveLoader("world", false));
      World world = new World(save, "world", script.seed);
      mc.statFileWriter.readStat(world.isNewWorld ? StatList.createWorldStat : StatList.loadWorldStat, 1);
      mc.statFileWriter.readStat(StatList.startGameStat, 1);
      mc.changeWorld2(world, world.isNewWorld ? "Generating level" : "Loading level");
    }
    mc.displayGuiScreen(null);
    ClientstepScript.require(mc.inGameHasFocus, "the client did not take in-game focus");
  }

  private String apply(String[] op) {
    String echo = "i " + String.join(" ", op);
    EntityPlayerSP player = mc.thePlayer;
    World world = mc.theWorld;
    switch (op[0]) {
      case "key":
        Keyboard.worldlinePush(key(op[1]), down(op[2]), (char) 0);
        return echo;
      case "mouse":
        Mouse.worldlinePush(Integer.parseInt(op[1]), down(op[2]), 0, pointerX, pointerY);
        return echo;
      case "wheel":
        Mouse.worldlinePush(-1, false, Integer.parseInt(op[1]), pointerX, pointerY);
        return echo;
      case "turn":
        player.func_346_d(Float.parseFloat(op[1]), Float.parseFloat(op[2]));
        return echo;
      case "look":
        player.rotationYaw = player.prevRotationYaw = Float.parseFloat(op[1]);
        player.rotationPitch = player.prevRotationPitch = Float.parseFloat(op[2]);
        return echo;
      case "slot":
        return echo + " " + slot(Integer.parseInt(op[1]), Integer.parseInt(op[2]));
      case "outside":
        return echo + " " + (mc.currentScreen == null ? "no-screen" : click(0, 0, Integer.parseInt(op[1])));
      case "button":
        return echo + " " + button(Integer.parseInt(op[1]));
      case "respawn": // the death screen's Respawn button, or Escape for any other open screen
        if (mc.currentScreen instanceof GuiGameOver)
          return echo + " " + button(1);
        if (mc.currentScreen != null) {
          Keyboard.worldlinePush(1, true, (char) 0);
          Keyboard.worldlinePush(1, false, (char) 0);
          return echo + " escape";
        }
        return echo + " -";
      case "kill":
        int killed = 0;
        double range = Double.parseDouble(op[1]);
        for (Object value : world.loadedEntityList) {
          Entity target = (Entity) value;
          if (target != player && target.getDistanceSqToEntity(player) <= range * range && !target.isDead) {
            target.setEntityDead();
            killed++;
          }
        }
        return echo + " " + killed;
      case "clear":
        java.util.Arrays.fill(player.inventory.mainInventory, null);
        java.util.Arrays.fill(player.inventory.armorInventory, null);
        player.inventory.setItemStack(null);
        return echo;
      case "set":
        return echo + " " + flag(world.setBlockAndMetadataWithNotify(x(op[1]), y(op[2]), z(op[3]),
            Integer.parseInt(op[4]), Integer.parseInt(op[5])));
      case "fill":
        int changed = 0;
        for (int x = x(op[1]); x <= x(op[4]); x++)
          for (int y = y(op[5]); y >= y(op[2]); y--)
            for (int z = z(op[3]); z <= z(op[6]); z++)
              if (world.setBlockAndMetadataWithNotify(x, y, z, Integer.parseInt(op[7]), Integer.parseInt(op[8])))
                changed++;
        return echo + " " + changed;
      case "give":
        int index = Integer.parseInt(op[1]);
        ItemStack stack = Integer.parseInt(op[2]) == 0 ? null
            : new ItemStack(Integer.parseInt(op[2]), Integer.parseInt(op[3]), Integer.parseInt(op[4]));
        if (index < 36)
          player.inventory.mainInventory[index] = stack;
        else
          player.inventory.armorInventory[index - 36] = stack;
        return echo;
      case "tp":
        player.setPosition(origin[0] + Double.parseDouble(op[1]),
            origin[1] + Double.parseDouble(op[2]) + player.yOffset, origin[2] + Double.parseDouble(op[3]));
        player.motionX = player.motionY = player.motionZ = 0D;
        player.fallDistance = 0F;
        return echo;
      case "time":
        world.setWorldTime(Long.parseLong(op[1]));
        return echo;
      case "health":
        player.health = Integer.parseInt(op[1]);
        return echo;
      case "spawn":
        Entity entity = EntityList.createEntityInWorld(op[1], world);
        ClientstepScript.require(entity != null, "unknown entity " + op[1]);
        entity.setLocationAndAngles(x(op[2]) + 0.5D, y(op[3]), z(op[4]) + 0.5D, 0F, 0F);
        return echo + " " + flag(world.entityJoinedWorld(entity)) + " id=" + entity.entityId;
      case "item":
        EntityItem item = new EntityItem(world, x(op[1]) + 0.5D, y(op[2]) + 0.5D, z(op[3]) + 0.5D,
            new ItemStack(Integer.parseInt(op[4]), Integer.parseInt(op[5]), Integer.parseInt(op[6])));
        item.delayBeforeCanPickup = 10;
        return echo + " " + flag(world.entityJoinedWorld(item)) + " id=" + item.entityId;
      default:
        throw new IllegalArgumentException("unknown input op: " + op[0]);
    }
  }

  /** Moves the pointer to a container slot's centre and clicks it through GuiContainer. */
  private String slot(int index, int button) {
    if (!(mc.currentScreen instanceof GuiContainer))
      return "no-screen";
    GuiContainer screen = (GuiContainer) mc.currentScreen;
    List<?> slots = screen.inventorySlots.slots;
    if (index < 0 || index >= slots.size())
      return "missing";
    Slot slot = (Slot) slots.get(index);
    int left = (screen.width - screen.xSize) / 2, top = (screen.height - screen.ySize) / 2;
    return click(left + slot.xDisplayPosition + 8, top + slot.yDisplayPosition + 8, button);
  }

  private String button(int id) {
    if (mc.currentScreen == null)
      return "no-screen";
    for (Object value : mc.currentScreen.controlList) {
      GuiButton button = (GuiButton) value;
      if (button.id == id)
        return click(button.xPosition + button.width / 2, button.yPosition + button.height / 2, 0);
    }
    return "missing";
  }

  /** GuiScreen.handleMouseInput inverted: GUI coordinates to LWJGL event coordinates. */
  private String click(int x, int y, int button) {
    ClientstepScript.require(mc.currentScreen != null, "GUI click without a screen");
    GuiScreen screen = mc.currentScreen;
    ClientstepScript.require(screen.width == mc.displayWidth && screen.height == mc.displayHeight,
        "GUI scale must be 1");
    pointerX = x;
    pointerY = screen.height - 1 - y;
    Mouse.worldlinePush(button, true, 0, pointerX, pointerY);
    Mouse.worldlinePush(button, false, 0, pointerX, pointerY);
    return x + "," + y;
  }

  private int key(String name) {
    GameSettings options = mc.gameSettings;
    switch (name) {
      case "forward":
        return options.keyBindForward.keyCode;
      case "back":
        return options.keyBindBack.keyCode;
      case "left":
        return options.keyBindLeft.keyCode;
      case "right":
        return options.keyBindRight.keyCode;
      case "jump":
        return options.keyBindJump.keyCode;
      case "sneak":
        return options.keyBindSneak.keyCode;
      case "inventory":
        return options.keyBindInventory.keyCode;
      case "drop":
        return options.keyBindDrop.keyCode;
      case "escape":
        return 1; // Keyboard.KEY_ESCAPE
      default:
        if (name.length() == 2 && name.charAt(0) == 'h' && name.charAt(1) >= '1' && name.charAt(1) <= '9')
          return 2 + name.charAt(1) - '1'; // Keyboard.KEY_1 + n
        return Integer.parseInt(name);
    }
  }

  private static boolean down(String state) {
    ClientstepScript.require(state.equals("down") || state.equals("up"), "key state is down or up");
    return state.equals("down");
  }

  private int x(String value) {
    return origin[0] + Integer.parseInt(value);
  }

  private int y(String value) {
    return origin[1] + Integer.parseInt(value);
  }

  private int z(String value) {
    return origin[2] + Integer.parseInt(value);
  }

  private static String flag(boolean value) {
    return value ? "1" : "0";
  }

  private int ticksRan() {
    return (Integer) ClientstepReflect.get(mc, net.minecraft.client.Minecraft.class, "@f:net/minecraft/client/Minecraft:ticksRan");
  }

  private void setTicksRan(int value) {
    ClientstepReflect.set(mc, net.minecraft.client.Minecraft.class, "@f:net/minecraft/client/Minecraft:ticksRan", value);
  }

  /** Fails closed when the game started any thread beyond the vanilla timer-hack sleeper. */
  private static void threads(ClientstepObserver observer) throws Exception {
    Set<String> names = new TreeSet<>();
    for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet())
      if (entry.getKey().getThreadGroup() != null && !entry.getKey().getThreadGroup().getName().equals("system"))
        names.add(entry.getKey().getName());
    for (String name : names)
      ClientstepScript.require(ALLOWED_THREADS.contains(name), "unexpected thread: " + name);
    observer.line("threads " + String.join(",", names).replace(' ', '_'));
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
